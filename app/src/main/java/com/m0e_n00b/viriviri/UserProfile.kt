package com.m0e_n00b.viriviri

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/** JSONObject.NULL is not profile text; preserve genuine string values without inventing defaults. */
internal fun JSONObject.profileText(key: String): String? =
    (opt(key) as? String)?.takeIf { it.isNotBlank() }

internal data class UserProfile(
    val uid: Long,
    val name: String? = null,
    val avatarUrl: String? = null,
    val biography: String? = null,
    val verification: String? = null,
    val level: Int? = null,
    val followers: Long? = null,
    val uploadCount: Long? = null,
)
internal data class UserUploadPage(val number: Int, val videos: List<Recommendation>, val hasMore: Boolean)
internal data class UserProfileState(
    val uid: Long = 0,
    val profile: UserProfile? = null,
    val loadingProfile: Boolean = false,
    val profileLoaded: Boolean = false,
    val profileError: String? = null,
    val pages: List<UserUploadPage> = emptyList(),
    val loadingUploads: Boolean = false,
    val uploadsError: String? = null,
    val failedPage: Int? = null,
    val scroll: ListScrollPosition = ListScrollPosition(),
    val windowRevision: Long = 0,
) {
  val videos get() = pages.flatMap { it.videos }.distinctBy { it.videoId }
  val hasMore get() = pages.lastOrNull()?.hasMore ?: true
  val firstPage get() = pages.firstOrNull()?.number ?: 1
}

/** App-lifetime read state, independent of both panel hosts and of PlayerSession. */
internal class UserProfileController(
    private val scope: CoroutineScope,
    private val provider: BilibiliPlaybackProvider,
) {
  private val mutableState = MutableStateFlow(UserProfileState())
  val state = mutableState.asStateFlow()
  // Three users, each with at most five 30-item pages. Older windows remain navigable by request.
  private val cache = LinkedHashMap<Long, UserProfileState>()
  private var generation = 0L
  private var detailsJob: Job? = null
  private var uploadsJob: Job? = null

  private fun publish(next: UserProfileState) {
    mutableState.value = next
    if (next.uid > 0) {
      cache.remove(next.uid)
      cache[next.uid] = next.copy(loadingProfile = false, loadingUploads = false)
      while (cache.size > 3) cache.remove(cache.keys.first())
    }
  }

  fun open(uid: Long, seed: UserProfile? = null) {
    if (uid <= 0) return
    generation++
    detailsJob?.cancel()
    uploadsJob?.cancel()
    val retained = cache.remove(uid)
    publish(retained ?: UserProfileState(uid = uid, profile = seed))
    if (retained == null || !retained.profileLoaded || retained.profileError != null) retryProfile()
    if (state.value.pages.isEmpty()) loadPage(1)
  }

  fun saveScroll(uid: Long, position: ListScrollPosition) {
    if (state.value.uid == uid) publish(state.value.copy(scroll = position))
  }

  fun retryProfile() {
    val uid = state.value.uid
    if (uid <= 0 || state.value.loadingProfile) return
    val request = generation
    publish(state.value.copy(loadingProfile = true, profileError = null))
    detailsJob = scope.launch {
      try {
        val profile = withTimeout(45_000) { withContext(Dispatchers.IO) { provider.loadUserProfile(uid) } }
        if (request == generation) publish(state.value.copy(profile = profile, loadingProfile = false, profileLoaded = true))
      } catch (error: Exception) {
        if (request != generation) return@launch
        if (error is CancellationException && !kotlin.coroutines.coroutineContext[Job]!!.isActive) return@launch
        publish(state.value.copy(loadingProfile = false, profileError = error.message ?: "用户资料加载失败，请重试"))
      }
    }
  }

  fun loadMore() {
    if (state.value.hasMore) loadPage((state.value.pages.lastOrNull()?.number ?: 0) + 1)
  }
  fun loadPrevious() {
    if (state.value.firstPage > 1) loadPage(state.value.firstPage - 1)
  }
  fun retryUploads() = loadPage(state.value.failedPage ?: ((state.value.pages.lastOrNull()?.number ?: 0) + 1))

  private fun loadPage(page: Int) {
    val current = state.value
    if (current.uid <= 0 || current.loadingUploads) return
    val request = generation
    val uid = current.uid
    publish(current.copy(loadingUploads = true, uploadsError = null, failedPage = page))
    uploadsJob = scope.launch {
      try {
        val result = withTimeout(45_000) { withContext(Dispatchers.IO) { provider.loadUserUploads(uid, page) } }
        if (request != generation) return@launch
        val latest = state.value
        val previous = page < latest.firstPage
        val all = (latest.pages.filter { it.number != page } + result).sortedBy { it.number }
        val pages = if (previous) all.take(5) else all.takeLast(5)
        val dropped = all.size > 5
        // A window shift has an explicit new top; ordinary appends retain the exact list position.
        publish(latest.copy(pages = pages, loadingUploads = false, uploadsError = null, failedPage = null,
            scroll = if (dropped || previous) ListScrollPosition() else latest.scroll,
            windowRevision = latest.windowRevision + if (dropped || previous) 1 else 0))
      } catch (error: Exception) {
        if (request != generation) return@launch
        if (error is CancellationException && !kotlin.coroutines.coroutineContext[Job]!!.isActive) return@launch
        publish(state.value.copy(loadingUploads = false, uploadsError = error.message ?: "投稿加载失败，请重试"))
      }
    }
  }
}
