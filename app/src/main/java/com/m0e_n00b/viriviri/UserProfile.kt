package com.m0e_n00b.viriviri

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** JSONObject.NULL is not profile text; preserve genuine string values without inventing defaults. */
internal fun JSONObject.profileText(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }

/** Bilibili protocol compatibility DTOs, consumed only by that adapter. */
internal data class UserProfile(
    val uid: Long,
    val name: String? = null,
    val avatarUrl: String? = null,
    val biography: String? = null,
    val verification: String? = null,
    val level: Int? = null,
    val followers: Long? = null,
    val uploadCount: Long? = null,
    val followingCount: Long? = null,
    val receivedLikes: Long? = null,
    val membershipLabel: String? = null,
)
internal data class UserUploadPage(val number: Int, val videos: List<Recommendation>, val hasMore: Boolean)

internal data class CreatorUploadPage(
    val number: Int,
    val requestCursor: String?,
    val videos: List<Recommendation>,
    val nextCursor: String?,
)
/** Immutable identity for a specific open and its retained page window. */
internal data class UserProfileIdentity(val creator: CreatorIdentity?, val sessionId: Long, val windowRevision: Long)
internal class UserProfileView(val identity: UserProfileIdentity)

internal data class UserProfileState(
    val sessionId: Long = 0,
    val creator: CreatorIdentity? = null,
    val profile: CreatorProfile? = null,
    val loadingProfile: Boolean = false,
    val profileLoaded: Boolean = false,
    val profileError: String? = null,
    val pages: List<CreatorUploadPage> = emptyList(),
    val uploadsQuery: String = "",
    val loadingUploads: Boolean = false,
    val uploadsPaused: Boolean = false,
    val uploadsError: String? = null,
    val failedPage: Int? = null,
    val failedReset: Boolean = false,
    val scroll: ListScrollPosition = ListScrollPosition(),
    val windowRevision: Long = 0,
    // Page numbers are display positions only; the provider alone interprets these stored cursors.
    val requestCursors: Map<Int, String?> = mapOf(1 to null),
) {
  val identity get() = UserProfileIdentity(creator, sessionId, windowRevision)
  val videos get() = pages.flatMap { it.videos }.distinctBy { it.identity }
  val hasMore get() = pages.lastOrNull()?.nextCursor != null || pages.isEmpty()
  val firstPage get() = pages.firstOrNull()?.number ?: 1
  val canLoadPrevious get() = firstPage > 1 && requestCursors.containsKey(firstPage - 1)
}

private const val CREATOR_UPLOAD_PAGE_SIZE = 30
private const val CREATOR_UPLOAD_WINDOW_SIZE = 5
private const val CREATOR_CURSOR_BOOKMARK_LIMIT = 128

/** The controller's only successful page commit; cursor equality never implies a page number. */
internal fun UserProfileState.applyCreatorUploadPage(
    page: Int,
    cursor: String?,
    response: VideoPage,
    resetWindow: Boolean = false,
): UserProfileState {
  // A late result cannot publish against a cursor bookmark replaced by another request/reset.
  if (page < 1 || !requestCursors.containsKey(page) || requestCursors[page] != cursor) return this
  fun rejected(message: String) = copy(
      loadingUploads = false, uploadsPaused = false, uploadsError = message,
      failedPage = page, failedReset = resetWindow,
  )
  if (response.items.size > CREATOR_UPLOAD_PAGE_SIZE) {
    return rejected("平台返回过多投稿，请重新加载第一页")
  }
  val next = response.nextCursor
  if (next != null && (next.isBlank() || page == Int.MAX_VALUE)) {
    return rejected("投稿分页游标无效，请重新加载第一页")
  }
  val known = if (resetWindow) emptyMap() else requestCursors
  // Backward window navigation may legitimately return the already-bookmarked immediate successor.
  // A self-loop or an edge to any other known position would fabricate new display pages forever.
  if (next != null && (next == cursor || known.any { (number, value) -> value == next && number != page + 1 })) {
    return rejected("平台返回重复投稿分页游标，请重试或重新加载第一页")
  }
  val previous = page < firstPage
  val loaded = CreatorUploadPage(page, cursor, response.items, next)
  val all = if (resetWindow) listOf(loaded) else (pages.filter { it.number != page } + loaded).sortedBy { it.number }
  val retained = if (previous) all.take(CREATOR_UPLOAD_WINDOW_SIZE) else all.takeLast(CREATOR_UPLOAD_WINDOW_SIZE)
  val shifted = resetWindow || previous || all.size > CREATOR_UPLOAD_WINDOW_SIZE
  val bookmarks = if (resetWindow) mutableMapOf(1 to null as String?) else requestCursors.toMutableMap()
  bookmarks[page] = cursor
  if (next != null) bookmarks[page + 1] = next else if (page < Int.MAX_VALUE) bookmarks.remove(page + 1)
  val bounded = mapOf(1 to null) + bookmarks.entries.filter { it.key != 1 }.sortedBy { it.key }
      .takeLast(CREATOR_CURSOR_BOOKMARK_LIMIT - 1).associate { it.toPair() }
  return copy(
      pages = retained, requestCursors = bounded, loadingUploads = false, uploadsPaused = false,
      uploadsError = null, failedPage = null, failedReset = false,
      scroll = if (shifted) ListScrollPosition() else scroll,
      windowRevision = windowRevision + if (shifted) 1 else 0,
  )
}

/** App-lifetime read state, independent of both panel hosts and of PlayerSession. */
internal class UserProfileController(
    private val scope: CoroutineScope,
    private val session: PlatformContentSession,
) {
  private val mutableState = MutableStateFlow(UserProfileState())
  val state = mutableState.asStateFlow()
  // Three creators, each with five 30-item pages and at most 128 opaque cursor bookmarks.
  private val cache = LinkedHashMap<CreatorIdentity, UserProfileState>()
  private val unfilteredWindows = mutableMapOf<CreatorIdentity, UserProfileState>()
  val supportsUploadSearch get() = session.supportsCreatorUploadSearch
  private var generation = 0L
  private var activeView: UserProfileView? = null
  private var detailsJob: Job? = null
  private var uploadsJob: Job? = null
  private var uploadsRequestId = 0L

  private fun publish(next: UserProfileState) {
    mutableState.value = next
    next.creator?.let { creator ->
      cache.remove(creator)
      cache[creator] = next.copy(loadingProfile = false, loadingUploads = false)
      while (cache.size > 3) {
        val evicted = cache.keys.first()
        cache.remove(evicted)
        unfilteredWindows.remove(evicted)
      }
    }
  }

  fun open(identity: CreatorIdentity, seed: CreatorProfile? = null) {
    if (!session.supports(PlatformFeature.CREATOR_PROFILES) || identity.platformId != session.descriptor.id) return
    generation++
    activeView = null
    detailsJob?.cancel()
    uploadsJob?.cancel()
    val retained = cache.remove(identity)
    publish((retained ?: UserProfileState(creator = identity, profile = seed?.takeIf { it.identity == identity })).copy(sessionId = generation))
    if (retained == null || !retained.profileLoaded || retained.profileError != null) requestProfile()
    val pendingPage = state.value.failedPage
    if (!state.value.uploadsPaused && state.value.uploadsError == null) {
      if (pendingPage != null) loadPage(pendingPage, state.value.failedReset)
      else if (state.value.pages.isEmpty()) loadPage(1)
    }
  }

  fun claimView(identity: UserProfileIdentity): UserProfileView? {
    if (identity.creator == null || state.value.identity != identity || !session.supports(PlatformFeature.CREATOR_PROFILES)) return null
    return UserProfileView(identity).also { activeView = it }
  }

  fun releaseView(view: UserProfileView) {
    if (activeView === view) activeView = null
  }

  fun clearView() { activeView = null }

  fun isCurrentView(view: UserProfileView): Boolean =
      activeView === view && state.value.identity == view.identity

  fun scrollFor(view: UserProfileView): ListScrollPosition? =
      state.value.scroll.takeIf { isCurrentView(view) }

  fun saveScroll(view: UserProfileView, position: ListScrollPosition) {
    if (isCurrentView(view)) publish(state.value.copy(scroll = position))
  }

  fun suspendUploadsForPlayback(view: UserProfileView) {
    if (!isCurrentView(view) || !state.value.loadingUploads) return
    uploadsRequestId++
    uploadsJob?.cancel()
    uploadsJob = null
    publish(state.value.copy(loadingUploads = false, uploadsPaused = true))
  }

  fun searchUploads(view: UserProfileView, query: String, position: ListScrollPosition) {
    if (!supportsUploadSearch || !isCurrentView(view)) return
    val current = state.value
    val creator = current.creator ?: return
    val keyword = normalizeSearchQuery(query)
    if (keyword == current.uploadsQuery) return

    uploadsRequestId++
    uploadsJob?.cancel()
    uploadsJob = null
    if (current.uploadsQuery.isEmpty()) {
      unfilteredWindows[creator] = current.copy(scroll = position, loadingUploads = false)
    }
    val window = if (keyword.isEmpty()) unfilteredWindows.remove(creator) else null
    val next = current.copy(
        uploadsQuery = keyword,
        pages = window?.pages.orEmpty(),
        loadingUploads = false,
        uploadsPaused = window?.uploadsPaused ?: false,
        uploadsError = window?.uploadsError,
        failedPage = window?.failedPage,
        failedReset = window?.failedReset ?: false,
        scroll = window?.scroll ?: ListScrollPosition(),
        windowRevision = current.windowRevision + 1,
        requestCursors = window?.requestCursors ?: mapOf(1 to null),
    )
    publish(next)
    if (!next.uploadsPaused && next.uploadsError == null) {
      val pending = next.failedPage
      if (pending != null) loadPage(pending, next.failedReset)
      else if (next.pages.isEmpty()) loadPage(1)
    }
  }

  fun retryProfile(view: UserProfileView) {
    if (isCurrentView(view)) requestProfile()
  }

  private fun requestProfile() {
    val creator = state.value.creator ?: return
    if (state.value.loadingProfile) return
    val request = generation
    publish(state.value.copy(loadingProfile = true, profileError = null))
    detailsJob = scope.launch {
      try {
        val profile = awaitPlatformOperation(scope) { session.loadCreatorProfile(creator) }
        if (request == generation && state.value.creator == creator) publish(state.value.copy(profile = profile, loadingProfile = false, profileLoaded = true))
      } catch (error: Exception) {
        if (request != generation) return@launch
        if (error is CancellationException && !kotlin.coroutines.coroutineContext[Job]!!.isActive) return@launch
        publish(state.value.copy(loadingProfile = false, profileError = error.message ?: "用户资料加载失败，请重试"))
      }
    }
  }

  fun loadMore(view: UserProfileView) {
    if (isCurrentView(view) && !state.value.uploadsPaused && state.value.uploadsError == null && state.value.hasMore) {
      loadPage((state.value.pages.lastOrNull()?.number ?: 0) + 1)
    }
  }
  fun loadPrevious(view: UserProfileView) {
    if (isCurrentView(view) && !state.value.uploadsPaused && state.value.uploadsError == null && state.value.canLoadPrevious) {
      loadPage(state.value.firstPage - 1)
    }
  }
  fun loadFirstPage(view: UserProfileView) {
    if (isCurrentView(view)) loadPage(1, resetWindow = true)
  }
  fun retryUploads(view: UserProfileView) {
    if (isCurrentView(view)) state.value.failedPage?.let { loadPage(it, state.value.failedReset) }
  }

  private fun loadPage(page: Int, resetWindow: Boolean = false) {
    val current = state.value
    val creator = current.creator ?: return
    if (current.loadingUploads || !current.requestCursors.containsKey(page)) return
    val cursor = current.requestCursors[page]
    val request = generation
    val uploadRequest = ++uploadsRequestId
    publish(current.copy(loadingUploads = true, uploadsPaused = false, uploadsError = null, failedPage = page, failedReset = resetWindow))
    uploadsJob = scope.launch {
      try {
        val result = awaitPlatformOperation(scope) {
          session.loadCreatorUploads(creator, VideoPageRequest(cursor, pageSize = CREATOR_UPLOAD_PAGE_SIZE), current.uploadsQuery)
        }
        if (request != generation || uploadRequest != uploadsRequestId || state.value.creator != creator) return@launch
        publish(state.value.applyCreatorUploadPage(page, cursor, result, resetWindow))
      } catch (error: Exception) {
        if (request != generation || uploadRequest != uploadsRequestId) return@launch
        if (error is CancellationException && !kotlin.coroutines.coroutineContext[Job]!!.isActive) return@launch
        publish(state.value.copy(loadingUploads = false, uploadsError = error.message ?: "投稿加载失败，请重试"))
      }
    }
  }
}
