package com.m0e_n00b.viriviri

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class EngagementMode { OVERVIEW, COINS, FAVORITES, COMMENTS }
internal data class EngagementIdentity(val videoId: String, val aid: Long, val uid: Long?, val revision: Long, val generation: Long)
internal data class EngagementView(val identity: EngagementIdentity, val lease: Long, val window: Long, val mode: EngagementMode)
internal data class EngagementState(
    val identity: EngagementIdentity? = null,
    val guestMode: Boolean = false,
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
    val commentVotes: Map<Long, CommentVote> = emptyMap(),
    val commentsLoading: Boolean = false,
    val commentsError: String? = null,
    val commentSignInRequired: Boolean = false,
    val commentAccountPages: Boolean = false,
    val readingCommentVote: Long? = null,
    val unavailableCommentVote: Long? = null,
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
    val commentMessage: String? = null,
    val completed: Long = 0,
    val completedAction: String? = null,
)

/** One bounded current-video workspace. All callbacks carry the displayed identity and resumed-host lease. */
internal class EngagementController(private val scope: CoroutineScope,
    private val session: () -> EngagementSession?, private val login: () -> Unit,
    private val api: BilibiliEngagementApi = BilibiliEngagementApi(),
    private val onAccepted: (EngagementIdentity, EngagementRelation, EngagementRelation) -> Unit = { _, _, _ -> }) {
  private val mutable = MutableStateFlow(EngagementState())
  val state = mutable.asStateFlow()
  private var generation = 0L
  @Volatile private var visible = false
  private var leaseId = 0L
  @Volatile private var view: EngagementView? = null
  @Volatile private var viewAdmission: () -> Boolean = { false }
  @Volatile private var entryView: EngagementView? = null
  @Volatile private var entryAdmission: () -> Boolean = { false }
  private var folderRequest = 0L
  private var parentComments: EngagementState? = null
  private val commentVotes = CommentVotes()
  private var voteReadJob: Job? = null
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
  private fun videoKey(id: EngagementIdentity) = "${id.uid}:${id.aid}"
  private data class Receipt(val liked: Boolean? = null, val coins: Int? = null, val likedAt: Long = 0)
  // Accepted writes survive view/host changes. A lagging GET must not undo code=0.
  // Only touched fields are retained; unrelated favorite/like fields still follow fresh reads.
  private val accepted = linkedMapOf<String, Receipt>()
  private val unknownCoinTargets = mutableMapOf<String, Int>()
  private fun rememberAccepted(id: EngagementIdentity, action: String, before: EngagementRelation, after: EngagementRelation) {
    if (action !in setOf("like", "coin")) return
    val k = videoKey(id)
    val old = accepted.remove(k) ?: Receipt()
    accepted[k] = when (action) {
      "like" -> old.copy(liked = after.liked, likedAt = System.nanoTime())
      else -> old.copy(coins = after.coins,
          liked = if (after.liked != before.liked) after.liked else old.liked,
          likedAt = if (after.liked != before.liked) System.nanoTime() else old.likedAt)
    }
    while (accepted.size > 16) accepted.remove(accepted.keys.first())
  }
  private fun mergeAccepted(id: EngagementIdentity, actual: EngagementRelation): EngagementRelation {
    val k = videoKey(id)
    val receipt = accepted[k] ?: return actual
    // Short grace for reversible likes; later fresh reads can reflect changes in other clients.
    // Coins cannot be undone: never lower a confirmed donated count with an older read.
    val remaining = receipt.copy(
        liked = receipt.liked?.takeIf { it != actual.liked && System.nanoTime() - receipt.likedAt < 30_000_000_000L },
        coins = receipt.coins?.takeIf { it > actual.coins })
    if (remaining.liked == null && remaining.coins == null) accepted.remove(k) else accepted[k] = remaining
    return actual.copy(liked = remaining.liked ?: actual.liked, coins = remaining.coins ?: actual.coins)
  }
  private fun patchRelation(current: EngagementRelation?, target: EngagementRelation?, action: String): EngagementRelation? {
    if (target == null) return current
    if (current == null) return target
    return when (action) {
      "like" -> current.copy(liked = target.liked)
      "coin" -> current.copy(coins = target.coins, liked = current.liked || target.liked)
      "favorite" -> current.copy(favorite = target.favorite)
      else -> current
    }
  }
  fun bind(videoId: String?, details: VideoContextDetails, account: AccountUiState) {
    val aid = details.aid
    val old = state.value.identity
    if (videoId == old?.videoId && aid == old?.aid && account.interactionUid == old?.uid &&
        account.sessionRevision == old?.revision && account.guestMode == state.value.guestMode) {
      if (state.value.coinLimit != details.coinLimit) mutable.value = state.value.copy(coinLimit = details.coinLimit)
      return
    }
    reads.cancel(); reads = SupervisorJob(); view = null; entryView = null; entryAdmission = { false }; parentComments = null; ++generation
    val identity = if (videoId != null && aid != null) EngagementIdentity(videoId, aid, account.interactionUid, account.sessionRevision, generation) else null
    commentVotes.bind(identity)
    mutable.value = EngagementState(identity = identity, guestMode = account.guestMode, coinLimit = details.coinLimit,
        mode = if (visible) EngagementMode.COMMENTS else EngagementMode.OVERVIEW)
    if (identity != null) {
      syncLocks(identity)
      if (identity.uid != null) refreshRelation(identity)
      if (visible) loadComments(identity)
    }
  }
  private fun current(id: EngagementIdentity) = state.value.identity == id
  fun claim(id: EngagementIdentity, admitted: () -> Boolean): EngagementView? =
      if (visible && current(id) && admitted()) EngagementView(id, ++leaseId, state.value.window, state.value.mode).also {
        viewAdmission = admitted; view = it
      } else null
  fun claimEntry(id: EngagementIdentity, besideComments: Boolean = false, admitted: () -> Boolean): EngagementView? =
      if ((!visible || besideComments) && current(id) && admitted()) EngagementView(id, ++leaseId, state.value.window, EngagementMode.OVERVIEW).also {
        entryAdmission = admitted; entryView = it
        if (id.uid != null && !state.value.relationLoading) refreshRelation(id)
      } else null
  fun release(value: EngagementView) {
    if (view == value) { view = null; viewAdmission = { false } }
    if (entryView == value) { entryView = null; entryAdmission = { false } }
  }
  fun valid(value: EngagementView) = current(value.identity) &&
      ((entryView == value && entryAdmission()) || (visible && view == value && viewAdmission() && state.value.window == value.window && state.value.mode == value.mode))
  fun prepareEntry(value: EngagementView, mode: EngagementMode) {
    if (!valid(value) || pending.isNotEmpty()) return
    if (value.identity.uid == null) { login(); return }
    val admitted = { valid(value) }
    if (state.value.relation == null || state.value.relationError != null || state.value.unknown.isNotEmpty())
      refreshRelation(value.identity, admitted)
    if (mode == EngagementMode.FAVORITES) loadFolders(value.identity, admitted)
  }
  fun refreshEntry(value: EngagementView) {
    if (!valid(value) || pending.isNotEmpty()) return
    val admitted = { valid(value) }
    refreshRelation(value.identity, admitted)
    if (state.value.foldersError != null || "favorite" in state.value.unknown) loadFolders(value.identity, admitted)
  }
  fun saveScroll(value: EngagementView, window: Long, position: ListScrollPosition) {
    if (valid(value) && state.value.window == window) mutable.value = state.value.copy(scroll = position)
  }
  fun open(id: EngagementIdentity, mode: EngagementMode): Boolean {
    if (!current(id)) return false
    visible = true; entryView = null; entryAdmission = { false }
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
    val before = state.value
    val discardAccountPages = before.commentAccountPages || parentComments?.commentAccountPages == true
    mutable.value = if (discardAccountPages) {
      parentComments = null
      before.copy(comments = emptyList(), commentVotes = emptyMap(), commentsLoaded = false, commentsLoading = false,
          commentAccountPages = false, commentSignInRequired = false, commentsError = null, root = null,
          replyTarget = null, draft = "", nextPage = 1, offset = "", more = true, inputDisabled = false,
          inputHint = null, scroll = ListScrollPosition(), window = before.window + 1)
    } else before.copy(commentsLoading = false)
  }
  private fun capture(id: EngagementIdentity): EngagementSession? = session()?.takeIf { it.uid == id.uid && it.revision == id.revision }
  private fun readSession(id: EngagementIdentity, admitted: (() -> Boolean)? = null): EngagementSession? {
    if (!current(id) || (admitted == null && state.value.guestMode) || admitted?.invoke() == false) return null
    return capture(id)?.let { if (admitted == null) it else it.forAction(admitted) }
  }
  private fun launchRead(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(reads, block = block)
  private fun readable(e: Exception) = (e as? EngagementFailure)?.readable ?: "数据加载未完成，请重试"
  fun refresh(value: EngagementView) {
    if (!valid(value) || pending.isNotEmpty()) return
    val id = value.identity
    if (state.value.mode == EngagementMode.COMMENTS) loadComments(id, reset = true)
  }
  private fun refreshRelation(id: EngagementIdentity, admitted: (() -> Boolean)? = null,
      afterRead: (() -> Unit)? = null) {
    // A re-entered host may claim while a sent POST still owns this video's result.
    if (listOf("like", "coin", "favorite").any { key(id, it) in pending } ||
        (state.value.guestMode && state.value.relationLoading)) return
    val auth = readSession(id, admitted) ?: return
    val request = ++relationRequest
    val canReconcile = pending.isEmpty()
    relationJob?.cancel()
    mutable.value = state.value.copy(relationLoading = true, relationError = null)
    relationJob = launchRead {
      var acceptedRead = false
      try {
        val result = api.relation(id.aid, id.videoId, auth)
        if (current(id) && request == relationRequest && admitted?.invoke() != false) {
          val reconciledLike = canReconcile && pending.isEmpty() && unknown.remove(key(id, "like"))
          val coinKey = key(id, "coin")
          val coinTarget = unknownCoinTargets[coinKey]
          val reconciledCoin = canReconcile && pending.isEmpty() && coinKey in unknown &&
              coinTarget != null && result.coins >= coinTarget
          if (reconciledCoin) { unknown.remove(coinKey); unknownCoinTargets.remove(coinKey) }
          val uncertainCoin = coinKey in unknown
          mutable.value = state.value.copy(relation = mergeAccepted(id, result), relationError = null,
              message = when { uncertainCoin -> "投币结果仍待确认，已读取当前记录；不会重复提交。"; reconciledCoin -> "已同步投币记录"; reconciledLike -> "已同步当前点赞状态"; else -> state.value.message },
              reconciled = if (!uncertainCoin) state.value.reconciled - "coin" else
                state.value.reconciled + if (canReconcile && pending.isEmpty()) setOf("coin") else emptySet())
          syncLocks(id)
          acceptedRead = true
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        if (current(id) && request == relationRequest && admitted?.invoke() != false)
          mutable.value = state.value.copy(relationError = readable(e))
      }
      finally { if (current(id) && request == relationRequest) mutable.value = state.value.copy(relationLoading = false) }
      if (acceptedRead && current(id) && admitted?.invoke() != false) afterRead?.invoke()
    }
  }
  private fun loadFolders(id: EngagementIdentity, admitted: (() -> Boolean)? = null) {
    if (state.value.foldersLoading) return
    val auth = readSession(id, admitted) ?: return
    val canReconcile = pending.isEmpty()
    val request = ++folderRequest
    mutable.value = state.value.copy(foldersLoading = true, foldersError = null)
    folderJob = launchRead {
      try {
        val result = api.folders(id.aid, auth)
        if (current(id) && request == folderRequest && admitted?.invoke() != false) {
          val reconciledFavorite = canReconcile && pending.isEmpty() && unknown.remove(key(id, "favorite"))
          mutable.value = state.value.copy(
              relation = state.value.relation?.copy(favorite = result.any { it.contains }),
              message = if (reconciledFavorite) "已同步当前收藏夹状态" else state.value.message,
              folders = result, selectedFolders = result.filter { it.contains }.map { it.id }.toSet(), foldersLoaded = true)
          syncLocks(id)
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        if (current(id) && request == folderRequest && admitted?.invoke() != false)
          mutable.value = state.value.copy(foldersError = readable(e))
      }
      finally { if (current(id) && request == folderRequest) mutable.value = state.value.copy(foldersLoading = false) }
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
  fun pageWithAccount(value: EngagementView) {
    val before = state.value
    if (!valid(value) || !before.guestMode || pending.isNotEmpty() ||
        (!before.commentSignInRequired && !before.commentAccountPages)) return
    if (value.identity.uid == null) { login(); return }
    loadComments(value.identity, accountPage = value)
  }
  private fun loadComments(id: EngagementIdentity, reset: Boolean = false, accountPage: EngagementView? = null) {
    if (!current(id)) return
    if (reset) {
      ++commentRequest; commentsJob?.cancel()
      mutable.value = state.value.copy(comments = emptyList(), nextPage = 1, offset = "", more = true,
          commentAccountPages = false, commentSignInRequired = false,
          commentsLoading = false, commentsLoaded = false, scroll = ListScrollPosition(), window = state.value.window + 1)
    }
    val before = state.value
    val signed = accountPage != null
    if (before.commentsLoading || (!signed && (before.commentSignInRequired || before.commentAccountPages)) ||
        (!before.more && before.commentsLoaded && !before.commentSignInRequired)) return
    val auth = when {
      accountPage != null -> readSession(id) { valid(accountPage) } ?: return
      !before.guestMode && id.uid != null -> readSession(id) ?: return
      else -> null
    }
    // The explicit retry uses the same endpoint and cursor as the anonymous request.
    val restart = signed && !before.more && before.root == null && before.offset.isBlank()
    val page = if (restart) 1 else before.nextPage
    val request = ++commentRequest
    fun currentPage() = current(id) && request == commentRequest && state.value.window == before.window
    fun admitted() = accountPage?.let(::valid) != false
    val canReconcile = pending.isEmpty()
    val voteStamp = commentVotes.stamp()
    mutable.value = before.copy(commentsLoading = true, commentsError = null)
    commentsJob = launchRead {
      try {
        val result = api.comments(id.aid, page, before.offset, before.root?.id, auth, cursorPaging = before.guestMode || auth == null)
        if (currentPage() && admitted()) {
          if (auth != null) commentVotes.observe(id, listOfNotNull(result.root) + result.comments, voteStamp)
              .forEach { unknown.remove(commentVoteKey(id, it)) }
          val all = (state.value.comments + result.comments).distinctBy { it.id }
          val shifted = all.size > 100
          val rows = all.takeLast(100)
          mutable.value = state.value.copy(comments = rows, commentsLoaded = true, commentsLoading = false,
              inputDisabled = result.inputDisabled, inputHint = result.inputHint.takeUnless { before.guestMode && auth == null && id.uid != null },
              nextPage = page + 1, commentSignInRequired = before.guestMode && result.signInRequired, commentAccountPages = signed,
              offset = result.offset, more = result.more, window = before.window + if (shifted) 1 else 0,
              scroll = if (shifted) ListScrollPosition() else state.value.scroll,
              commentMessage = if (shifted) "已向后移动评论窗口，仅保留最近 100 条；可刷新从头查看。" else state.value.commentMessage,
              reconciled = state.value.reconciled + listOf("comment","delete").filter { canReconcile && pending.isEmpty() && key(id,it) in unknown })
          publishCommentVotes(id)
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        if (currentPage() && admitted()) {
          val failure = e as? EngagementFailure
          val requiresAccount = before.guestMode && !signed && failure?.commentSignInRequired == true
          mutable.value = state.value.copy(commentsError = if (requiresAccount) null else readable(e),
              commentSignInRequired = before.commentSignInRequired || requiresAccount,
              inputDisabled = state.value.inputDisabled || failure?.commentsClosed == true)
        }
      }
      finally { if (currentPage()) mutable.value = state.value.copy(commentsLoading = false) }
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
          commentSignInRequired = previous.commentSignInRequired, commentAccountPages = previous.commentAccountPages,
          more = previous.more, root = previous.root, replyTarget = previous.replyTarget, draft = previous.draft,
          inputDisabled = previous.inputDisabled, inputHint = previous.inputHint, scroll = previous.scroll,
          window = state.value.window + 1, commentsLoading = false)
      publishCommentVotes(value.identity)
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
    if (current(id)) mutable.value = state.value.copy(busy = actions.filter { action -> pending.any { it.endsWith(":$action") } }.toSet() +
        if (pending.any { ":comment-like:" in it }) setOf("commentLike") else emptySet(),
        unknown = actions.filter { key(id,it) in unknown }.toSet())
  }
  private fun write(value: EngagementView, action: String,
      optimisticRelation: EngagementRelation? = null, coinTarget: Int? = null, likeTarget: Boolean? = null,
      block: suspend (EngagementIdentity, EngagementSession) -> EngagementRelation?) {
    if (!valid(value)) return
    val id = value.identity
    if (id.uid == null) { login(); return }
    val auth = capture(id)?.forAction { valid(value) } ?: return
    val key = key(id, action)
    if (pending.isNotEmpty() || key in unknown || pending.size + unknown.size >= 32) {
      val explanation = when {
        pending.isNotEmpty() -> "另一项操作仍在提交，请稍候"
        key in unknown -> "上次操作结果仍待确认，不会重复提交"
        else -> "待确认操作过多，请先处理之前的异常操作"
      }
      mutable.value = state.value.copy(message = explanation,
          commentMessage = if (action in setOf("comment", "delete")) explanation else state.value.commentMessage)
      return
    }
    val before = state.value
    pending += key; syncLocks(id)
    mutable.value = state.value.copy(message = null, relation = optimisticRelation ?: before.relation)
    scope.launch {
      var synchronize = false
      try {
        if (!valid(value) || capture(id)?.revision != auth.revision) throw EngagementFailure("页面或账号已变化，操作未发送")
        // Invalidate reads before bytes are sent, so old reads cannot overwrite feedback or reconcile this write.
        if (action in setOf("like", "coin", "favorite")) {
          ++relationRequest; relationJob?.cancel()
          ++folderRequest; folderJob?.cancel()
          mutable.value = state.value.copy(relationLoading = false, foldersLoading = false)
        }
        if (action in setOf("comment", "delete")) {
          ++commentRequest; commentsJob?.cancel()
          mutable.value = state.value.copy(commentsLoading = false)
        }
        val result = block(id, auth)
        if (before.relation != null && result != null) rememberAccepted(id, action, before.relation, result)
        // Like/coin code=0 owns local state, as in PiliPlus; do not immediately undo it
        // with an eventually-consistent archive/relation read. Favorites/comments still reread.
        synchronize = action !in setOf("like", "coin")
        if (current(id)) {
          val relation = patchRelation(state.value.relation, result, action)
          if (before.relation != null && relation != null && action in setOf("like", "coin")) onAccepted(id, before.relation, relation)
          mutable.value = state.value.copy(
              relation = relation,
              message = when (action) { "like" -> if (relation?.liked == true) "已点赞" else "已取消点赞"; "coin" -> if (likeTarget == true && relation?.liked != true) "投币成功，同时点赞未生效" else "投币成功"; "favorite" -> "收藏夹已保存"; "comment" -> "评论已提交，正在读取列表"; else -> "操作已完成" },
              commentMessage = if (action == "comment") "评论已提交，正在读取列表" else if (action == "delete") "评论已删除" else state.value.commentMessage,
              completed = state.value.completed + 1, completedAction = action,
              draft = if (action == "comment") "" else state.value.draft)
        }
      } catch (e: EngagementUnknown) {
        unknown += key; synchronize = true
        if (action == "coin" && coinTarget != null) unknownCoinTargets[key] = coinTarget
        // The fresh read must be allowed to settle an uncertain new like/unlike,
        // rather than being masked by the previous accepted like receipt.
        if (likeTarget != null) accepted[videoKey(id)]?.let { receipt ->
          if (receipt.coins == null) accepted.remove(videoKey(id))
          else accepted[videoKey(id)] = receipt.copy(liked = null)
        }
        if (current(id)) mutable.value = state.value.copy(
            relation = if (optimisticRelation != null) before.relation else state.value.relation,
            message = "网络未返回明确结果，正在自动同步；不会重复提交。",
            commentMessage = if (action in setOf("comment", "delete")) "网络未返回明确结果，正在读取评论；不会重复提交。" else state.value.commentMessage,
            reconciled = state.value.reconciled - action)
      } catch (e: Exception) {
        if (current(id)) mutable.value = state.value.copy(
            relation = if (optimisticRelation != null) before.relation else state.value.relation,
            selectedFolders = if (action == "favorite") before.folders.filter { it.contains }.map { it.id }.toSet() else state.value.selectedFolders,
            commentMessage = if (action in setOf("comment", "delete")) readable(e) else state.value.commentMessage,
            message = readable(e))
      } finally {
        pending -= key
        state.value.identity?.let(::syncLocks)
        // Start fresh reads only after the write settles and the global pending lock is released.
        if (synchronize && current(id)) {
          val admission: (() -> Boolean)? = if (state.value.guestMode) ({ valid(value) }) else null
          if (action in setOf("like", "coin", "favorite")) refreshRelation(id, admission)
          if (action == "favorite") loadFolders(id, admission)
          if (action in setOf("comment", "delete")) loadComments(id, reset = true)
        } else if (!current(id)) {
          // Also recover a re-entered identity whose read was deferred while this POST ran.
          // An old completion only triggers fresh reads for the active identity; never publish its payload.
          state.value.identity?.takeIf { it.uid == id.uid && it.aid == id.aid }?.let { active ->
            refreshRelation(active)
            if (action == "favorite") loadFolders(active)
          }
        }
      }
    }
  }
  private fun commentVoteKey(id: EngagementIdentity, rpid: Long) = key(id, "comment-like:$rpid")
  private fun displayed(comment: VideoComment) = state.value.root == comment || state.value.comments.any { it == comment }
  private fun publishCommentVotes(id: EngagementIdentity) {
    if (!current(id)) return
    val rows = listOfNotNull(state.value.root) + state.value.comments + (parentComments?.comments ?: emptyList())
    mutable.value = state.value.copy(commentVotes = commentVotes.snapshot(id, rows))
  }
  fun likeComment(value: EngagementView, comment: VideoComment) {
    if (!valid(value) || !displayed(comment)) return
    val id = value.identity
    if (id.uid == null) { login(); return }
    val key = commentVoteKey(id, comment.id)
    if (pending.isNotEmpty() || key in unknown || pending.size + unknown.size >= 32) {
      mutable.value = state.value.copy(commentMessage = when {
        pending.isNotEmpty() -> "另一项操作仍在提交，请稍候"
        key in unknown -> "这条评论的点赞结果仍待确认，不会重复提交"
        else -> "待确认操作过多，请先处理之前的异常操作"
      })
      return
    }
    val auth = capture(id)?.forAction { valid(value) && displayed(comment) } ?: return
    if (state.value.guestMode && commentVotes.value(id, comment).liked == null) {
      readCommentVote(id, comment, admitted = { valid(value) && displayed(comment) }) { likeComment(value, comment) }
      return
    }
    if (!commentVotes.begin(id, comment)) return
    val desired = commentVotes.desired(id, comment)
    pending += key
    val resumePage = state.value.commentsLoading
    // Keep loaded pages and scroll; invalidate reads begun before this mutation.
    ++commentRequest; commentsJob?.cancel()
    mutable.value = state.value.copy(commentsLoading = false)
    syncLocks(id); publishCommentVotes(id)
    scope.launch {
      var uncertain = false
      try {
        if (!valid(value) || !displayed(comment)) throw EngagementFailure("页面或账号已变化，操作未发送")
        api.likeComment(id.aid, comment.id, desired, auth)
        commentVotes.finish(id, comment)
      } catch (_: EngagementUnknown) {
        uncertain = true; unknown += key
        commentVotes.finish(id, comment, unknown = true)
      } catch (e: Exception) {
        commentVotes.finish(id, comment, error = readable(e))
      } finally {
        pending -= key
        state.value.identity?.let { active -> syncLocks(active); publishCommentVotes(active) }
        if (current(id) && visible && state.value.window == value.window && resumePage) loadComments(id)
        if (uncertain && current(id) && displayed(comment)) {
          val admission: (() -> Boolean)? = if (state.value.guestMode) ({ valid(value) && displayed(comment) }) else null
          readCommentVote(id, comment, admission)
        }
      }
    }
  }
  fun retryCommentVote(value: EngagementView, comment: VideoComment) {
    if (valid(value) && displayed(comment))
      readCommentVote(value.identity, comment, admitted = { valid(value) && displayed(comment) })
  }
  private fun readCommentVote(id: EngagementIdentity, comment: VideoComment, admitted: (() -> Boolean)?,
      onUnliked: (() -> Unit)? = null) {
    if (pending.isNotEmpty() || voteReadJob?.isActive == true) return
    val recovering = commentVoteKey(id, comment.id) in unknown
    if (!recovering && onUnliked == null) return
    val auth = readSession(id, admitted) ?: return
    val stamp = commentVotes.stamp()
    if (recovering) {
      commentVotes.reading(id, comment, true)
      publishCommentVotes(id)
    } else mutable.value = state.value.copy(readingCommentVote = comment.id, unavailableCommentVote = null, commentMessage = null)
    voteReadJob = launchRead {
      var unliked = false
      try {
        // Only the known thread endpoint is used. A root is in data.root; a child may
        // be absent from its former page. Absence is never treated as a failed write.
        val page = api.comments(id.aid, if (comment.id == comment.root) 1 else comment.sourcePage,
            "", comment.root, auth)
        if (current(id) && admitted?.invoke() != false) {
          val row = (listOfNotNull(page.root) + page.comments).firstOrNull { it.id == comment.id }
          val resolved = commentVotes.observe(id, listOfNotNull(row), stamp)
          resolved.forEach { unknown.remove(commentVoteKey(id, it)) }
          if (recovering && comment.id !in resolved) commentVotes.reading(id, comment, false,
              "暂未确认目标点赞状态；可重试读取，不会重发点赞")
          if (!recovering) {
            unliked = row?.liked == false
            if (row?.liked == null) mutable.value = state.value.copy(unavailableCommentVote = comment.id)
          }
        }
      } catch (e: CancellationException) { throw e }
      catch (e: Exception) {
        if (current(id) && admitted?.invoke() != false) {
          if (recovering) commentVotes.reading(id, comment, false, readable(e))
          else mutable.value = state.value.copy(commentMessage = readable(e))
        }
      }
      finally {
        commentVotes.reading(id, comment, false)
        if (current(id) && state.value.readingCommentVote == comment.id)
          mutable.value = state.value.copy(readingCommentVote = null)
        publishCommentVotes(id)
      }
      if (unliked && current(id) && admitted?.invoke() != false) onUnliked?.invoke()
    }
  }
  fun like(value: EngagementView) {
    if (!valid(value)) return
    val before = state.value
    val relation = before.relation
    if (value.identity.uid != null) {
      if (before.relationLoading || before.relationError != null || "like" in before.unknown || pending.isNotEmpty()) return
      if (relation == null) {
        if (before.guestMode) refreshRelation(value.identity, admitted = { valid(value) }) {
          // The initial action is "Like", not "toggle" an unobserved account state.
          if (state.value.relation?.liked == false) like(value)
        }
        return
      }
    }
    val target = relation?.copy(liked = !relation.liked)
    write(value, "like", optimisticRelation = target, likeTarget = target?.liked) { id, auth ->
      api.like(id.aid, !relation!!.liked, auth)
      target
    }
  }
  fun coin(value: EngagementView, amount: Int, withLike: Boolean = false) {
    val s = state.value
    if (s.relation == null || s.relationLoading || s.relationError != null || s.coinLimit == null || amount !in 1..(s.coinLimit - s.relation.coins)) return
    val target = s.relation.coins + amount
    write(value, "coin", coinTarget = target, likeTarget = true.takeIf { withLike }) { id, auth ->
      val liked = api.coin(id.aid, amount, withLike, auth)
      s.relation.copy(coins = target, liked = s.relation.liked || liked)
    }
  }
  fun favorite(value: EngagementView) {
    val s = state.value
    if (!s.foldersLoaded || s.foldersLoading || s.foldersError != null) return
    val before = s.folders.filter { it.contains }.map { it.id }.toSet()
    val add = s.selectedFolders - before; val remove = before - s.selectedFolders
    if (add.isEmpty() && remove.isEmpty()) return
    write(value, "favorite") { id, auth ->
      api.saveFolders(id.aid, add, remove, auth)
      s.relation?.copy(favorite = s.selectedFolders.isNotEmpty())
    }
  }
  fun post(value: EngagementView) {
    val s = state.value; val text = s.draft.trim(); val target = s.replyTarget ?: s.root
    if (text.isEmpty() || text.length > 1000 || s.inputDisabled || !s.commentsLoaded || s.commentsLoading || s.commentsError != null) return
    write(value, "comment") { id, auth -> api.post(id.aid, text, target, auth); null }
  }
  fun delete(value: EngagementView, comment: VideoComment) {
    if (!valid(value) || comment.uid != value.identity.uid || state.value.comments.none { it == comment }) return
    write(value, "delete") { id, auth -> api.delete(id.aid, comment, auth); null }
  }
  fun acknowledgeCoin(value: EngagementView) {
    if (!valid(value) || "coin" !in state.value.reconciled || state.value.relationLoading || state.value.relationError != null || state.value.relation == null) return
    unknown.remove(key(value.identity,"coin")); unknownCoinTargets.remove(key(value.identity,"coin")); syncLocks(value.identity)
    mutable.value = state.value.copy(message = "已结束此次未确认投币；请仅在核对后发起新操作")
  }
  fun acknowledgeComment(value: EngagementView) {
    if (!valid(value) || state.value.unknown.any { it in setOf("comment", "delete") && it !in state.value.reconciled } || state.value.commentsLoading || state.value.commentsError != null || !state.value.commentsLoaded) return
    unknown.remove(key(value.identity,"comment")); unknown.remove(key(value.identity,"delete")); syncLocks(value.identity)
    mutable.value = state.value.copy(draft = "", commentMessage = "已结束此次未确认评论操作；请仅在核对后发起新的操作")
  }
}
