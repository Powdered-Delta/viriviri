package com.m0e_n00b.viriviri

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class EngagementMode { OVERVIEW, COINS, FAVORITES, COMMENTS }
internal data class EngagementIdentity(val videoId: String, val aid: Long, val uid: Long?, val revision: Long, val generation: Long)
internal data class EngagementView(val identity: EngagementIdentity, val lease: Long, val window: Long, val mode: EngagementMode)
internal data class EngagementState(
    val identity: EngagementIdentity? = null,
    val mode: EngagementMode = EngagementMode.OVERVIEW,
    val coinLimit: Int? = null,
    val relation: EngagementRelation? = null,
    val relationLoading: Boolean = false,
    val relationError: String? = null,
    val folders: List<FavoriteFolder> = emptyList(),
    val foldersLoaded: Boolean = false,
    val foldersLoading: Boolean = false,
    val foldersError: String? = null,
    val selectedFolders: Set<Long> = emptySet(),
    val comments: List<VideoComment> = emptyList(),
    val commentsLoading: Boolean = false,
    val commentsError: String? = null,
    val commentsLoaded: Boolean = false,
    val nextPage: Int = 1,
    val offset: String = "",
    val more: Boolean = true,
    val root: VideoComment? = null,
    val replyTarget: VideoComment? = null,
    val draft: String = "",
    val inputDisabled: Boolean = false,
    val inputHint: String? = null,
    val scroll: ListScrollPosition = ListScrollPosition(),
    val window: Long = 0,
    val busy: Set<String> = emptySet(),
    val unknown: Set<String> = emptySet(),
    val reconciled: Set<String> = emptySet(),
    val message: String? = null,
)

/** One bounded current-video workspace. All callbacks carry the displayed identity and resumed-host lease. */
internal class EngagementController(private val scope: CoroutineScope,
    private val session: () -> EngagementSession?, private val login: () -> Unit,
    private val api: BilibiliEngagementApi = BilibiliEngagementApi()) {
  private val mutable = MutableStateFlow(EngagementState())
  val state = mutable.asStateFlow()
  private var generation = 0L
  @Volatile private var visible = false
  private var leaseId = 0L
  @Volatile private var view: EngagementView? = null
  private var parentComments: EngagementState? = null
  private var reads = SupervisorJob()
  private var relationJob: Job? = null
  private var relationRequest = 0L
  private var commentRequest = 0L
  private var folderJob: Job? = null
  private var commentsJob: Job? = null
  // Do not cancel POSTs on route/account changes: bytes may already have reached the server.
  private val pending = mutableSetOf<String>()
  private val unknown = mutableSetOf<String>()
  private fun key(id: EngagementIdentity, action: String) = "${id.uid}:${id.aid}:$action"
  fun bind(videoId: String?, details: VideoContextDetails, account: AccountUiState) {
    val aid = details.aid
    val old = state.value.identity
    if (videoId == old?.videoId && aid == old?.aid && account.account?.uid == old?.uid && account.sessionRevision == old?.revision) {
      if (state.value.coinLimit != details.coinLimit) mutable.value = state.value.copy(coinLimit = details.coinLimit)
      return
    }
    reads.cancel(); reads = SupervisorJob(); view = null; parentComments = null; ++generation
    val identity = if (videoId != null && aid != null) EngagementIdentity(videoId, aid, account.account?.uid, account.sessionRevision, generation) else null
    mutable.value = EngagementState(identity = identity, coinLimit = details.coinLimit)
    if (identity != null) syncLocks(identity)
  }
  private fun current(id: EngagementIdentity) = state.value.identity == id
  fun claim(id: EngagementIdentity): EngagementView? = if (visible && current(id)) EngagementView(id, ++leaseId, state.value.window, state.value.mode).also { view = it } else null
  fun release(value: EngagementView) { if (view == value) view = null }
  fun valid(value: EngagementView) = visible && view == value && current(value.identity) && state.value.window == value.window && state.value.mode == value.mode
  fun saveScroll(value: EngagementView, window: Long, position: ListScrollPosition) {
    if (valid(value) && state.value.window == window) mutable.value = state.value.copy(scroll = position)
  }
  fun open(id: EngagementIdentity, mode: EngagementMode): Boolean {
    if (!current(id)) return false
    visible = true
    if (mode != state.value.mode) { ++commentRequest; commentsJob?.cancel() }
    mutable.value = state.value.copy(mode = mode, message = null, commentsLoading = if (mode != state.value.mode) false else state.value.commentsLoading,
        window = state.value.window + if (mode != state.value.mode) 1 else 0,
        scroll = if (mode != state.value.mode) ListScrollPosition() else state.value.scroll)
    if (id.uid != null && state.value.relation == null && !state.value.relationLoading) refreshRelation(id)
    if (mode == EngagementMode.FAVORITES && !state.value.foldersLoaded) loadFolders(id)
    if (mode == EngagementMode.COMMENTS && !state.value.commentsLoaded) loadComments(id)
    return true
  }
  fun closeView() {
    visible = false; view = null
    ++commentRequest; commentsJob?.cancel()
    mutable.value = state.value.copy(commentsLoading = false)
  }
  private fun capture(id: EngagementIdentity): EngagementSession? = session()?.takeIf { it.uid == id.uid && it.revision == id.revision }
  private fun launchRead(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(reads, block = block)
  private fun readable(e: Exception) = (e as? EngagementFailure)?.readable ?: "数据加载未完成，请重试"
  fun refresh(value: EngagementView) {
    if (!valid(value) || pending.isNotEmpty()) return
    val id = value.identity
    if (id.uid != null) refreshRelation(id)
    if (state.value.mode == EngagementMode.FAVORITES) loadFolders(id)
    if (state.value.mode == EngagementMode.COMMENTS) loadComments(id, reset = true)
  }
  private fun refreshRelation(id: EngagementIdentity) {
    val auth = capture(id) ?: return
    val request = ++relationRequest
    val canReconcile = pending.isEmpty()
    relationJob?.cancel()
    mutable.value = state.value.copy(relationLoading = true, relationError = null)
    relationJob = launchRead {
      try {
        val result = api.relation(id.aid, id.videoId, auth)
        if (current(id) && request == relationRequest) {
          if (canReconcile && pending.isEmpty()) unknown.remove(key(id, "like"))
          mutable.value = state.value.copy(relation = result, relationError = null,
              reconciled = state.value.reconciled + if (canReconcile && pending.isEmpty() && key(id,"coin") in unknown) setOf("coin") else emptySet())
          syncLocks(id)
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { if (current(id) && request == relationRequest) mutable.value = state.value.copy(relationError = readable(e)) }
      finally { if (current(id) && request == relationRequest) mutable.value = state.value.copy(relationLoading = false) }
    }
  }
  private fun loadFolders(id: EngagementIdentity) {
    if (state.value.foldersLoading) return
    val auth = capture(id) ?: return
    val canReconcile = pending.isEmpty()
    mutable.value = state.value.copy(foldersLoading = true, foldersError = null)
    folderJob = launchRead {
      try {
        val result = api.folders(id.aid, auth)
        if (current(id)) {
          if (canReconcile && pending.isEmpty()) unknown.remove(key(id, "favorite"))
          mutable.value = state.value.copy(folders = result, selectedFolders = result.filter { it.contains }.map { it.id }.toSet(), foldersLoaded = true)
          syncLocks(id)
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { if (current(id)) mutable.value = state.value.copy(foldersError = readable(e)) }
      finally { if (current(id)) mutable.value = state.value.copy(foldersLoading = false) }
    }
  }
  fun selectFolder(value: EngagementView, folder: FavoriteFolder) {
    if (!valid(value) || state.value.folders.none { it == folder } || state.value.busy.isNotEmpty() || state.value.unknown.contains("favorite")) return
    val set = state.value.selectedFolders
    mutable.value = state.value.copy(selectedFolders = if (folder.id in set) set - folder.id else set + folder.id)
  }
  fun page(value: EngagementView) {
    if (valid(value)) loadComments(value.identity)
  }
  private fun loadComments(id: EngagementIdentity, reset: Boolean = false) {
    if (!current(id)) return
    if (reset) {
      ++commentRequest; commentsJob?.cancel()
      mutable.value = state.value.copy(comments = emptyList(), nextPage = 1, offset = "", more = true,
          commentsLoading = false, commentsLoaded = false, scroll = ListScrollPosition(), window = state.value.window + 1)
    }
    val before = state.value
    if (before.commentsLoading || (!before.more && before.commentsLoaded)) return
    val auth = capture(id)
    if (id.uid != null && auth == null) return
    val request = ++commentRequest
    val canReconcile = pending.isEmpty()
    mutable.value = before.copy(commentsLoading = true, commentsError = null)
    commentsJob = launchRead {
      try {
        val result = api.comments(id.aid, before.nextPage, before.offset, before.root?.id, auth)
        if (current(id) && request == commentRequest && state.value.window == before.window) {
          val all = (state.value.comments + result.comments).distinctBy { it.id }
          val shifted = all.size > 100
          val rows = all.takeLast(100)
          mutable.value = state.value.copy(comments = rows, commentsLoaded = true, commentsLoading = false, inputDisabled = result.inputDisabled, inputHint = result.inputHint, nextPage = before.nextPage + 1,
              offset = result.offset, more = result.more, window = before.window + if (shifted) 1 else 0,
              scroll = if (shifted) ListScrollPosition() else state.value.scroll,
              message = if (shifted) "已向后移动评论窗口，仅保留最近 100 条；可刷新从头查看。" else state.value.message,
              reconciled = state.value.reconciled + listOf("comment","delete").filter { canReconcile && pending.isEmpty() && key(id,it) in unknown })
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) { if (current(id) && request == commentRequest && state.value.window == before.window) mutable.value = state.value.copy(commentsError = readable(e), inputDisabled = state.value.inputDisabled || (e as? EngagementFailure)?.commentsClosed == true) }
      finally { if (current(id) && request == commentRequest && state.value.window == before.window) mutable.value = state.value.copy(commentsLoading = false) }
    }
  }
  fun thread(value: EngagementView, comment: VideoComment?) {
    if (!valid(value) || (comment != null && state.value.comments.none { it == comment })) return
    if (comment == null && parentComments != null) {
      ++commentRequest; commentsJob?.cancel()
      val previous = parentComments!!; parentComments = null
      // Restore only the parent comment window; account interaction metadata may have changed in the thread.
      mutable.value = state.value.copy(comments = previous.comments, commentsLoaded = previous.commentsLoaded,
          commentsError = previous.commentsError, nextPage = previous.nextPage, offset = previous.offset,
          more = previous.more, root = previous.root, replyTarget = previous.replyTarget, draft = previous.draft,
          inputDisabled = previous.inputDisabled, inputHint = previous.inputHint, scroll = previous.scroll,
          window = state.value.window + 1, commentsLoading = false)
      return
    }
    if (comment != null) {
      if (state.value.root != null) return
      parentComments = state.value.copy(commentsLoading = false)
    }
    mutable.value = state.value.copy(root = comment, replyTarget = comment, draft = "")
    loadComments(value.identity, reset = true)
  }
  fun reply(value: EngagementView, comment: VideoComment?) {
    if (!valid(value) || (comment != null && state.value.comments.none { it == comment } && state.value.root != comment)) return
    mutable.value = state.value.copy(replyTarget = comment ?: state.value.root)
  }
  fun draft(value: EngagementView, text: String) {
    if (valid(value) && "comment" !in state.value.busy) mutable.value = state.value.copy(draft = text.take(if (text.length > 1000 && text[999].isHighSurrogate()) 999 else 1000))
  }
  private fun syncLocks(id: EngagementIdentity) {
    val actions = listOf("like", "coin", "favorite", "comment", "delete")
    if (current(id)) mutable.value = state.value.copy(busy = actions.filter { action -> pending.any { it.endsWith(":$action") } }.toSet(),
        unknown = actions.filter { key(id,it) in unknown }.toSet())
  }
  private fun write(value: EngagementView, action: String, block: suspend (EngagementIdentity, EngagementSession) -> Unit) {
    if (!valid(value)) return
    val id = value.identity
    if (id.uid == null) { login(); return }
    val auth = capture(id)?.forAction { valid(value) } ?: return
    val key = key(id, action)
    if (pending.isNotEmpty() || key in unknown || pending.size + unknown.size >= 32) {
      mutable.value = state.value.copy(message = when {
        pending.isNotEmpty() -> "另一项操作仍在提交，请等待结果后继续"
        key in unknown -> "此次操作结果未确认，请先刷新并核对"
        else -> "待核对操作已达上限，请返回之前的视频核对并结束未确认操作"
      })
      return
    }
    pending += key; syncLocks(id)
    mutable.value = state.value.copy(message = null)
    scope.launch {
      try {
        if (!valid(value) || capture(id)?.revision != auth.revision) return@launch
        // Reads begun before this write cannot reconcile its eventual result.
        if (action in setOf("like", "coin", "favorite")) {
          ++relationRequest; relationJob?.cancel()
          mutable.value = state.value.copy(relationLoading = false)
        }
        if (action in setOf("comment", "delete")) {
          ++commentRequest; commentsJob?.cancel()
          mutable.value = state.value.copy(commentsLoading = false)
        }
        block(id, auth)
        if (current(id)) {
          mutable.value = state.value.copy(message = if (action == "comment") "接口已接受评论；公开可见性需另行核对，不会重复提交。" else "操作已由接口确认")
          if (action == "comment") mutable.value = state.value.copy(draft = "")
          if (action == "favorite") loadFolders(id)
          if (action == "like" || action == "coin" || action == "favorite") refreshRelation(id)
          if (action == "comment" || action == "delete") loadComments(id, reset = true)
        }
      } catch (e: EngagementUnknown) {
        unknown += key
        if (current(id)) mutable.value = state.value.copy(message = "结果未确认，请先刷新核对；不会自动重复提交。", reconciled = state.value.reconciled - action)
      } catch (e: Exception) {
        if (current(id)) mutable.value = state.value.copy(message = readable(e))
      } finally { pending -= key; state.value.identity?.let(::syncLocks) }
    }
  }
  fun like(value: EngagementView) {
    val relation = state.value.relation
    if (value.identity.uid != null && (relation == null || state.value.relationLoading || state.value.relationError != null)) return
    write(value, "like") { id, auth -> api.like(id.aid, !relation!!.liked, auth) }
  }
  fun coin(value: EngagementView, amount: Int) {
    val s = state.value
    if (s.relation == null || s.relationLoading || s.relationError != null || s.coinLimit == null || amount !in 1..(s.coinLimit - s.relation.coins)) return
    write(value, "coin") { id, auth -> api.coin(id.aid, amount, auth) }
  }
  fun favorite(value: EngagementView) {
    val s = state.value
    if (!s.foldersLoaded || s.foldersLoading || s.foldersError != null) return
    val before = s.folders.filter { it.contains }.map { it.id }.toSet()
    val add = s.selectedFolders - before; val remove = before - s.selectedFolders
    if (add.isEmpty() && remove.isEmpty()) return
    write(value, "favorite") { id, auth -> api.saveFolders(id.aid, add, remove, auth) }
  }
  fun post(value: EngagementView) {
    val s = state.value; val text = s.draft.trim(); val target = s.replyTarget ?: s.root
    if (text.isEmpty() || text.length > 1000 || s.inputDisabled || !s.commentsLoaded || s.commentsLoading || s.commentsError != null) return
    write(value, "comment") { id, auth -> api.post(id.aid, text, target, auth) }
  }
  fun delete(value: EngagementView, comment: VideoComment) {
    if (!valid(value) || comment.uid != value.identity.uid || state.value.comments.none { it == comment }) return
    write(value, "delete") { id, auth -> api.delete(id.aid, comment, auth) }
  }
  fun acknowledgeCoin(value: EngagementView) {
    if (!valid(value) || "coin" !in state.value.reconciled || state.value.relationLoading || state.value.relationError != null || state.value.relation == null) return
    unknown.remove(key(value.identity,"coin")); syncLocks(value.identity)
    mutable.value = state.value.copy(message = "已结束此次未确认投币；请仅在核对后发起新操作")
  }
  fun acknowledgeComment(value: EngagementView) {
    if (!valid(value) || state.value.unknown.any { it in setOf("comment", "delete") && it !in state.value.reconciled } || state.value.commentsLoading || state.value.commentsError != null || !state.value.commentsLoaded) return
    unknown.remove(key(value.identity,"comment")); unknown.remove(key(value.identity,"delete")); syncLocks(value.identity)
    mutable.value = state.value.copy(draft = "", message = "已结束此次未确认操作；请仅在核对后发起新的操作")
  }
}
