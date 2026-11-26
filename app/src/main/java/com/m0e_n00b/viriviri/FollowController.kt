package com.m0e_n00b.viriviri

import kotlinx.coroutines.*
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class FollowKey(val target: Long, val actor: Long, val revision: Long)
internal data class FollowState(val attribute: Int? = null, val loading: Boolean = false,
    val busy: Boolean = false, val error: String? = null, val message: String? = null, val uncertain: Boolean = false) {
  val following: Boolean get() = attribute in setOf(1, 2, 6)
  val needsRead: Boolean get() = attribute == null || error != null || uncertain
}

/** Shared per-UID relation, bounded independently of video interaction and comment state. */
internal class FollowController(
    private val scope: CoroutineScope,
    private val session: () -> EngagementSession?,
    private val api: BilibiliEngagementApi = BilibiliEngagementApi(),
    private val readRelation: suspend (Long, EngagementSession) -> Int = api::userRelation,
) {
  private val mutable = MutableStateFlow<Map<FollowKey, FollowState>>(emptyMap())
  val states = mutable.asStateFlow()
  @Volatile private var actor: Long? = null
  @Volatile private var revision = -1L
  private var guestMode = false
  private val refs = java.util.concurrent.ConcurrentHashMap<FollowKey, Int>()
  private val jobs = mutableMapOf<FollowKey, Job>()
  private val tokens = mutableMapOf<FollowKey, Long>()
  // Key is original actor/target, survives session replacement; never blindly repeat uncertain writes.
  private val expected = mutableMapOf<Pair<Long, Long>, Boolean>()
  private var pending: Pair<Long, Long>? = null
  private fun ledger(key: FollowKey) = key.actor to key.target
  private fun current(key: FollowKey) = key.actor == actor && key.revision == revision
  private fun publish(key: FollowKey, value: FollowState) {
    if (!current(key)) return
    val values = (mutable.value - key) + (key to value)
    // Visible targets are bounded by the actual hosts; preserve them while evicting cold reads.
    val evict = values.keys.filter { !refs.containsKey(it) }.take((values.size - 16).coerceAtLeast(0)).toSet()
    mutable.value = values.filterKeys { it !in evict }
    evict.forEach { jobs.remove(it)?.cancel(); tokens.remove(it) }
  }
  fun bind(uid: Long?, sessionRevision: Long, guestMode: Boolean = false) {
    if (actor == uid && revision == sessionRevision && this.guestMode == guestMode) return
    actor = uid; revision = sessionRevision; this.guestMode = guestMode
    jobs.values.forEach { it.cancel() }; jobs.clear(); tokens.clear(); refs.clear(); mutable.value = emptyMap()
  }
  fun acquire(key: FollowKey, guestMode: Boolean = false): () -> Unit {
    session()?.takeIf { it.uid == key.actor && it.revision == key.revision }?.let { bind(it.uid, it.revision, guestMode) }
    if (!current(key) || key.target == key.actor || key.target <= 0) return {}
    refs[key] = (refs[key] ?: 0) + 1
    if (mutable.value[key] == null) publish(key, FollowState(
        busy = pending == ledger(key), uncertain = ledger(key) in expected,
    ))
    if (pending != ledger(key)) refresh(key)
    return {
      val count = refs[key] ?: 0
      if (count <= 1) {
        refs.remove(key); jobs.remove(key)?.cancel(); tokens.remove(key)
        mutable.value[key]?.let { publish(key, it.copy(loading = false)) }
      } else refs[key] = count - 1
    }
  }
  fun retryRead(key: FollowKey, admitted: (() -> Boolean)? = null): Boolean {
    if (!current(key) || !refs.containsKey(key)) return false
    if (mutable.value[key]?.needsRead != false) refresh(key, manualRetry = true, admitted = admitted)
    return true
  }

  private fun refresh(key: FollowKey, manualRetry: Boolean = false, admitted: (() -> Boolean)? = null,
      afterRead: (() -> Unit)? = null) {
    if (guestMode && admitted == null) return
    val readAllowed = { current(key) && refs.containsKey(key) && admitted?.invoke() != false }
    if (!current(key) || !refs.containsKey(key) || pending == ledger(key)) return
    val state = mutable.value[key] ?: FollowState()
    if (state.loading || state.busy) return
    val auth = session()?.takeIf { it.uid == key.actor && it.revision == key.revision }?.forAction(readAllowed)
    if (auth == null) {
      publish(key, state.copy(error = "关注状态暂不可用，请重试"))
      return
    }
    jobs.remove(key)?.cancel()
    val token = (tokens[key] ?: 0) + 1; tokens[key] = token
    publish(key, state.copy(loading = true, error = null))
    jobs[key] = scope.launch {
      val started = TimeSource.Monotonic.markNow()
      // Keep an immediately failing manual request single-flight across a double click.
      suspend fun finishRetryWindow() {
        if (manualRetry) delay((750L - started.elapsedNow().inWholeMilliseconds).coerceAtLeast(0L))
      }
      suspend fun read(): Int {
        auth.requireCurrent()
        return withTimeoutOrNull(8_000L) { readRelation(key.target, auth) }
            ?: throw EngagementFailure("读取关注状态超时，请重试", retryableRead = true)
      }
      try {
        val attribute = try {
          read()
        } catch (failure: EngagementFailure) {
          if (!failure.retryableRead) throw failure
          delay(400L)
          if (!readAllowed() || tokens[key] != token) return@launch
          read()
        }
        finishRetryWindow()
        if (!readAllowed() || tokens[key] != token) return@launch
        val desired = expected[ledger(key)]
        val following = attribute in setOf(1, 2, 6)
        if (desired != null && desired != following) {
          publish(key, (mutable.value[key] ?: FollowState()).copy(loading = false, uncertain = true,
              error = "关系结果尚未同步，请稍后重试读取；不会重复提交"))
        } else {
          expected.remove(ledger(key))
          publish(key, FollowState(attribute = attribute, message = mutable.value[key]?.message))
          afterRead?.invoke()
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        finishRetryWindow()
        if (readAllowed() && tokens[key] == token) publish(key, (mutable.value[key] ?: FollowState()).copy(
            loading = false, error = (e as? EngagementFailure)?.readable ?: "关注状态读取失败，请重试"))
      } finally {
        if (current(key) && tokens[key] == token && refs.containsKey(key))
          mutable.value[key]?.takeIf { it.loading }?.let { publish(key, it.copy(loading = false)) }
      }
    }
  }
  fun change(key: FollowKey, on: Boolean, admitted: () -> Boolean) {
    val before = mutable.value[key] ?: return
    if (!current(key) || !refs.containsKey(key) || !admitted() || before.attribute == 128 ||
        before.busy || before.loading || before.error != null || before.uncertain || before.following == on) return
    if (before.attribute == null) {
      if (guestMode && on) refresh(key, admitted = admitted, afterRead = { change(key, on, admitted) })
      return
    }
    if (pending != null || expected.size >= 32) {
      publish(key, before.copy(error = "另一项关注操作尚未完成，请稍后重试读取")); return
    }
    val auth = session()?.takeIf { it.uid == key.actor && it.revision == key.revision }?.forAction {
      current(key) && refs.containsKey(key) && admitted()
    } ?: return
    jobs.remove(key)?.cancel(); tokens[key] = (tokens[key] ?: 0) + 1
    pending = ledger(key); expected[ledger(key)] = on
    publish(key, before.copy(busy = true, error = null, message = null))
    // Own the terminal result even if the original host disappears after bytes were sent.
    scope.launch {
      var synchronize = false
      try {
        auth.requireCurrent()
        api.follow(key.target, on, auth)
        synchronize = true
        publish(key, before.copy(attribute = if (on) 2 else 0, message = if (on) "已关注" else "已取消关注", uncertain = true))
      } catch (e: EngagementUnknown) {
        synchronize = true
        publish(key, before.copy(uncertain = true, message = "提交结果未确认，正在读取当前关系；不会自动重发"))
      } catch (e: Exception) {
        expected.remove(ledger(key))
        publish(key, before.copy(error = (e as? EngagementFailure)?.readable ?: "关注操作未完成"))
      } finally {
        pending = null
        // A stale completion may only trigger a fresh current-session GET, never publish old UI data.
        refs.keys.filter { it.actor == key.actor && it.target == key.target }.toList().forEach { fresh ->
          mutable.value[fresh]?.let { publish(fresh, it.copy(busy = false)) }
          if (synchronize) {
            if (!guestMode) refresh(fresh)
            else if (fresh == key && admitted()) refresh(key, admitted = admitted)
          }
        }
      }
    }
  }
}
