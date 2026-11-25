package com.m0e_n00b.viriviri

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

/** Exercises the transition actually used by UserProfileController and its real request/view owners. */
class UserProfileControllerTest {
  @Test
  fun repeatedNextCursorCannotAppendFakeDisplayPagesOrEvictTheWindow() {
    val original = UserProfileState(creator = CREATOR, scroll = ListScrollPosition(4, 17), windowRevision = 9)
        .applyCreatorUploadPage(1, null, VideoPage(listOf(card("first")), "opaque:c"))
    val rejected = original.applyCreatorUploadPage(2, "opaque:c", VideoPage(listOf(card("fake")), "opaque:c"))
    assertSame(original.pages, rejected.pages)
    assertEquals(original.requestCursors, rejected.requestCursors)
    assertEquals(original.scroll, rejected.scroll)
    assertEquals(9L, rejected.windowRevision)
    assertEquals(2, rejected.failedPage)
    assertTrue(rejected.uploadsError!!.contains("重复"))
    assertFalse(rejected.loadingUploads)
    assertFalse(rejected.uploadsPaused)
    var latest = rejected
    repeat(20) { latest = latest.applyCreatorUploadPage(2, "opaque:c", VideoPage(emptyList(), "opaque:c")) }
    assertEquals(listOf(1), latest.pages.map { it.number })
    assertEquals(listOf(card("first")), latest.videos)
  }

  @Test
  fun nonAdjacentCursorCycleIsRejectedBeforeCommittingItsResponse() {
    val first = UserProfileState(creator = CREATOR)
        .applyCreatorUploadPage(1, null, VideoPage(listOf(card("first")), "opaque:c"))
    val second = first.applyCreatorUploadPage(2, "opaque:c", VideoPage(listOf(card("second")), "opaque:d"))
    val cycle = second.applyCreatorUploadPage(3, "opaque:d", VideoPage(listOf(card("fake")), "opaque:c"))
    assertSame(second.pages, cycle.pages)
    assertEquals(second.requestCursors, cycle.requestCursors)
    assertEquals(listOf(1, 2), cycle.pages.map { it.number })
    assertEquals(3, cycle.failedPage)
    assertNotNull(cycle.uploadsError)
  }

  @Test
  fun shortEmptyAndDuplicateContentPagesStillAdvanceWithFreshOpaqueCursors() {
    val first = UserProfileState(creator = CREATOR)
        .applyCreatorUploadPage(1, null, VideoPage(emptyList(), "after:α/not-a-number"))
    assertTrue(first.hasMore)
    assertNull(first.uploadsError)
    val second = first.applyCreatorUploadPage(2, "after:α/not-a-number", VideoPage(listOf(card("same")), "after:β"))
    val third = second.applyCreatorUploadPage(3, "after:β", VideoPage(listOf(card("same")), "after:γ"))
    assertTrue(third.hasMore)
    assertNull(third.uploadsError)
    assertEquals(listOf(card("same")), third.videos)
    val terminal = third.applyCreatorUploadPage(4, "after:γ", VideoPage(emptyList()))
    assertFalse(terminal.hasMore)
    assertNull(terminal.uploadsError)
    assertEquals(listOf(1, 2, 3, 4), terminal.pages.map { it.number })
  }

  @Test
  fun deduplicationUsesTheCompleteMediaIdentityNotRawVideoIds() {
    val warm = card("same").copy(partId = "warm")
    val cool = card("same").copy(partId = "cool")
    val otherPlatform = warm.copy(platformId = "another")
    val state = UserProfileState(creator = CREATOR)
        .applyCreatorUploadPage(1, null, VideoPage(listOf(warm, warm, cool, otherPlatform)))
    assertEquals(listOf(warm, cool, otherPlatform), state.videos)
  }

  @Test
  fun fivePageWindowMovesForwardAndBackwardWithoutRejectingTheKnownSuccessor() {
    var state = UserProfileState(creator = CREATOR, scroll = ListScrollPosition(7, 23))
    for (page in 1..5) state = append(state, page, fullPage(page))
    assertEquals(ListScrollPosition(7, 23), state.scroll)
    assertEquals(0L, state.windowRevision)
    state = append(state, 6, fullPage(6))
    assertEquals((2..6).toList(), state.pages.map { it.number })
    assertEquals(ListScrollPosition(), state.scroll)
    assertEquals(1L, state.windowRevision)
    state = append(state, 7, fullPage(7))
    assertEquals((3..7).toList(), state.pages.map { it.number })
    assertEquals(150, state.videos.size)
    val backward = state.applyCreatorUploadPage(2, cursor(2), fullPage(2))
    assertNull(backward.uploadsError)
    assertEquals((2..6).toList(), backward.pages.map { it.number })
    assertEquals(3L, backward.windowRevision)
    val earlier = backward.applyCreatorUploadPage(1, null, fullPage(1))
    assertEquals((1..5).toList(), earlier.pages.map { it.number })
    assertNull(earlier.uploadsError)
    val forwardAgain = earlier.applyCreatorUploadPage(6, cursor(6), fullPage(6))
    assertEquals((2..6).toList(), forwardAgain.pages.map { it.number })
    assertNull(forwardAgain.uploadsError)
  }

  @Test
  fun bookmarksStayOpaqueAndBoundedWhileReleasedHistoryNeedsAnExplicitReset() {
    var state = UserProfileState(creator = CREATOR)
    for (page in 1..140) {
      state = append(state, page, VideoPage(listOf(card("$page")), cursor(page + 1)))
      assertTrue(state.requestCursors.size <= 128)
      assertTrue(state.pages.size <= 5)
      assertTrue(state.pages.all { it.videos.size <= 30 })
      assertTrue(state.requestCursors.containsKey(1))
      assertNull(state.requestCursors[1])
    }
    assertEquals(128, state.requestCursors.size)
    assertFalse(state.requestCursors.containsKey(2))
    assertEquals(cursor(141), state.requestCursors[141])
    for (page in 135 downTo 15) state = state.applyCreatorUploadPage(page, cursor(page), VideoPage(listOf(card("$page")), cursor(page + 1)))
    assertEquals(15, state.firstPage)
    assertFalse(state.canLoadPrevious)
    assertNull(state.uploadsError)
    assertSame(state, state.applyCreatorUploadPage(14, cursor(14), VideoPage(emptyList())))
    val reset = state.applyCreatorUploadPage(1, null, VideoPage(listOf(card("refreshed")), "fresh:start"), resetWindow = true)
    assertEquals(mapOf(1 to null, 2 to "fresh:start"), reset.requestCursors)
    assertEquals(listOf(1), reset.pages.map { it.number })
  }

  @Test
  fun resetOnlyReplacesTheWindowAndFailureStateAfterAnAcceptedResponse() {
    var state = UserProfileState(creator = CREATOR, scroll = ListScrollPosition(6, 12), windowRevision = 4)
    for (page in 1..3) state = append(state, page, fullPage(page))
    val failed = state.copy(uploadsError = "expired cursor", failedPage = 4, uploadsPaused = true)
    val pending = failed.copy(loadingUploads = true, failedPage = 1, failedReset = true)
    val badReset = pending.applyCreatorUploadPage(1, null, VideoPage(emptyList(), " "), resetWindow = true)
    assertSame(failed.pages, badReset.pages)
    assertEquals(failed.requestCursors, badReset.requestCursors)
    assertEquals(failed.scroll, badReset.scroll)
    assertEquals(failed.windowRevision, badReset.windowRevision)
    assertEquals(1, badReset.failedPage)
    assertTrue(badReset.failedReset)
    assertNotNull(badReset.uploadsError)
    // A newly started query is allowed to reuse a cursor from the old query's bookmarks.
    val success = badReset.applyCreatorUploadPage(1, null, VideoPage(listOf(card("new")), cursor(2)), resetWindow = true)
    assertEquals(listOf(card("new")), success.videos)
    assertEquals(mapOf(1 to null, 2 to cursor(2)), success.requestCursors)
    assertNull(success.uploadsError)
    assertNull(success.failedPage)
    assertFalse(success.failedReset)
    assertFalse(success.uploadsPaused)
    assertEquals(5L, success.windowRevision)
    assertEquals(ListScrollPosition(), success.scroll)
  }

  @Test
  fun staleCursorResponsesAndOverlongPagesCannotMutateTheAcceptedWindow() {
    val state = UserProfileState(creator = CREATOR).applyCreatorUploadPage(1, null, fullPage(1))
    assertSame(state, state.applyCreatorUploadPage(2, "not-the-bookmark", fullPage(2)))
    val rejected = state.applyCreatorUploadPage(2, cursor(2), VideoPage((1..31).map { card("overflow:$it") }, "new"))
    assertSame(state.pages, rejected.pages)
    assertEquals(state.requestCursors, rejected.requestCursors)
    assertNotNull(rejected.uploadsError)
  }

  @Test
  fun realControllerConsumesCycleDetectionAndDoesNotRequestMoreWhileFailed() = runBlocking {
    Harness().use { h ->
      h.provider.uploads = { _, request ->
        when (request.cursor) {
          null -> VideoPage(listOf(card("first")), "c")
          "c" -> VideoPage(listOf(card("second")), "d")
          "d" -> VideoPage(listOf(card("fake")), "c")
          else -> error("Unexpected cursor")
        }
      }
      h.open(CREATOR)
      val view = h.view()
      h.onOwner { loadMore(view) }
      h.settled()
      h.onOwner { loadMore(view) }
      val failed = h.settled()
      assertEquals(listOf(1, 2), failed.pages.map { it.number })
      assertEquals(3, failed.failedPage)
      assertNotNull(failed.uploadsError)
      h.onOwner { loadMore(view); loadPrevious(view) }
      assertEquals(3, h.provider.uploadCalls.size)
      h.onOwner { retryUploads(view) }
      assertNotNull(h.settled().uploadsError)
      assertEquals(listOf(1, 2), h.controller.state.value.pages.map { it.number })
    }
  }

  @Test
  fun expiredCursorErrorSurvivesCacheReopenButResetFailureAndRetryRecoverFromFirst() = runBlocking {
    Harness().use { h ->
      h.provider.uploads = { creator, request ->
        if (request.cursor != null) error("expired cursor")
        VideoPage(listOf(card(creator.creatorId)), "expired")
      }
      h.open(CREATOR)
      val oldView = h.view()
      h.onOwner { loadMore(oldView) }
      val failed = h.settled()
      assertEquals("expired cursor", failed.uploadsError)
      h.open(CREATOR.copy(creatorId = "other"))
      val beforeReopen = h.provider.uploadCalls.size
      h.open(CREATOR)
      assertEquals(beforeReopen, h.provider.uploadCalls.size)
      assertEquals(failed.pages, h.controller.state.value.pages)
      assertEquals("expired cursor", h.controller.state.value.uploadsError)
      val currentView = h.view()
      h.onOwner { loadFirstPage(oldView) }
      assertEquals(beforeReopen, h.provider.uploadCalls.size)
      h.provider.uploads = { _, request ->
        assertNull(request.cursor)
        error("first page temporarily unavailable")
      }
      h.onOwner { loadFirstPage(currentView) }
      val resetFailure = h.settled()
      assertEquals(failed.pages, resetFailure.pages)
      assertEquals(failed.requestCursors, resetFailure.requestCursors)
      assertEquals(1, resetFailure.failedPage)
      assertTrue(resetFailure.failedReset)
      h.provider.uploads = { _, request ->
        assertNull(request.cursor)
        VideoPage(listOf(card("recovered")), "fresh")
      }
      h.onOwner { retryUploads(currentView) }
      val restored = h.settled()
      assertEquals(listOf(card("recovered")), restored.videos)
      assertEquals(mapOf(1 to null, 2 to "fresh"), restored.requestCursors)
      assertNull(restored.failedPage)
      assertNull(restored.uploadsError)
      assertFalse(restored.failedReset)
      h.onOwner { assertFalse(isCurrentView(currentView)) }
    }
  }

  @Test
  fun windowChangesSameCreatorReopensAndLeaseHandoffsRejectOldCallbacks() = runBlocking {
    Harness().use { h ->
      h.provider.uploads = { _, request ->
        val page = if (request.cursor == null) 1 else (2..8).first { cursor(it) == request.cursor }
        fullPage(page)
      }
      h.open(CREATOR)
      val first = h.view()
      val replacement = h.view()
      h.onOwner {
        releaseView(first)
        assertTrue(isCurrentView(replacement))
        saveScroll(first, ListScrollPosition(99, 99))
        assertEquals(ListScrollPosition(), state.value.scroll)
      }
      repeat(5) {
        h.onOwner { loadMore(replacement) }
        h.settled()
      }
      h.onOwner {
        assertFalse(isCurrentView(replacement))
        saveScroll(replacement, ListScrollPosition(99, 99))
      }
      assertEquals((2..6).toList(), h.controller.state.value.pages.map { it.number })
      assertEquals(ListScrollPosition(), h.controller.state.value.scroll)
      val shifted = h.view()
      h.onOwner { saveScroll(shifted, ListScrollPosition(4, 12)) }
      val requests = h.provider.uploadCalls.size
      h.open(CREATOR)
      assertEquals(requests, h.provider.uploadCalls.size)
      assertEquals(ListScrollPosition(4, 12), h.controller.state.value.scroll)
      val reopened = h.view()
      h.onOwner {
        releaseView(shifted)
        assertTrue(isCurrentView(reopened))
        loadFirstPage(shifted)
        clearView()
        assertFalse(isCurrentView(reopened))
      }
      assertEquals(requests, h.provider.uploadCalls.size)
    }
  }

  @Test
  fun threeCreatorLruRetainsRecentStateAndRefetchesOnlyEvictedCreators() = runBlocking {
    Harness().use { h ->
      val a = CREATOR.copy(creatorId = "a")
      val b = CREATOR.copy(creatorId = "b")
      val c = CREATOR.copy(creatorId = "c")
      val d = CREATOR.copy(creatorId = "d")
      h.open(a)
      val aView = h.view()
      h.onOwner { saveScroll(aView, ListScrollPosition(2, 9)) }
      h.open(b)
      h.open(c)
      h.open(a)
      assertEquals(ListScrollPosition(2, 9), h.controller.state.value.scroll)
      assertEquals(3, h.provider.uploadCalls.size)
      h.open(d)
      h.open(c)
      assertEquals(4, h.provider.uploadCalls.size)
      h.open(b)
      assertEquals(5, h.provider.uploadCalls.size)
      assertEquals(2, h.provider.uploadCalls.count { it.first == b })
      assertEquals(2, h.provider.profileCalls.count { it == b })
      h.onOwner { open(CREATOR.copy(platformId = "foreign")) }
      assertEquals(b, h.controller.state.value.creator)
      assertEquals(5, h.provider.uploadCalls.size)
    }
  }

  @Test
  fun playbackPauseKeepsItsExactPendingPageAndResetCanIgnoreItsLateSuccessOrFailure() = runBlocking {
    for (lateFailure in listOf(false, true)) {
      Harness().use { h ->
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val exited = CountDownLatch(1)
        h.provider.uploads = { _, request ->
          if (request.cursor == null) VideoPage(listOf(card("first")), "pending")
          else {
            started.countDown()
            try {
              awaitIgnoringInterrupts(release)
              if (lateFailure) error("old failure")
              VideoPage(listOf(card("old success")), "old next")
            } finally { exited.countDown() }
          }
        }
        try {
          h.open(CREATOR)
          val view = h.view()
          h.onOwner { saveScroll(view, ListScrollPosition(3, 8)); loadMore(view) }
          assertTrue(started.await(2, TimeUnit.SECONDS))
          h.onOwner { suspendUploadsForPlayback(view) }
          val paused = h.controller.state.value
          assertTrue(paused.uploadsPaused)
          assertFalse(paused.loadingUploads)
          assertEquals(2, paused.failedPage)
          assertEquals(ListScrollPosition(3, 8), paused.scroll)
          h.open(CREATOR)
          assertTrue(h.controller.state.value.uploadsPaused)
          assertEquals(2, h.provider.uploadCalls.size)
          val reopened = h.view()
          h.provider.uploads = { _, request ->
            assertNull(request.cursor)
            VideoPage(listOf(card("reset")), "reset next")
          }
          h.onOwner { loadFirstPage(reopened) }
          val reset = h.settled()
          assertEquals(listOf(card("reset")), reset.videos)
          assertFalse(reset.uploadsPaused)
          release.countDown()
          assertTrue(exited.await(2, TimeUnit.SECONDS))
          h.onOwner {
            assertEquals(reset, state.value)
            assertNull(state.value.uploadsError)
          }
        } finally {
          release.countDown()
          assertTrue(exited.await(2, TimeUnit.SECONDS))
        }
      }
    }
  }

  @Test
  fun searchUsesItsOwnWindowAndClearingRestoresTheOriginalScroll() = runBlocking {
    Harness().use { h ->
      h.open(CREATOR)
      val original = h.controller.state.value.videos
      val originalView = h.view()
      h.onOwner { searchUploads(originalView, "  示例   投稿  ", ListScrollPosition(1, 17)) }
      val searched = h.settled()
      assertEquals("示例 投稿", searched.uploadsQuery)
      assertEquals(listOf(card("示例 投稿")), searched.videos)
      assertEquals(CREATOR to "示例 投稿", h.provider.searchCalls.single())
      assertEquals(ListScrollPosition(), searched.scroll)
      h.onOwner { searchUploads(originalView, "", ListScrollPosition()) }
      assertEquals(searched, h.controller.state.value)

      h.open(CREATOR)
      val returned = h.view()
      assertEquals(searched.videos, h.controller.state.value.videos)
      h.onOwner { searchUploads(returned, "", ListScrollPosition()) }
      val cleared = h.settled()
      assertEquals("", cleared.uploadsQuery)
      assertEquals(original, cleared.videos)
      assertEquals(ListScrollPosition(1, 17), cleared.scroll)
      assertEquals(1, h.provider.uploadCalls.size)
    }
  }

  private fun append(state: UserProfileState, page: Int, response: VideoPage): UserProfileState =
      state.applyCreatorUploadPage(page, if (page == 1) null else cursor(page), response)

  private fun fullPage(page: Int) = VideoPage((1..30).map { card("page:$page/item:$it") }, cursor(page + 1))

  private class Probe : VideoPlatform {
    override val descriptor = PlatformDescriptor("probe", "Offline creator probe",
        PlatformCapabilities(recommendations = false, playback = false, creatorProfiles = true))
    val uploadCalls = CopyOnWriteArrayList<Pair<CreatorIdentity, VideoPageRequest>>()
    val searchCalls = CopyOnWriteArrayList<Pair<CreatorIdentity, String>>()
    val profileCalls = CopyOnWriteArrayList<CreatorIdentity>()
    @Volatile var uploads: (CreatorIdentity, VideoPageRequest) -> VideoPage = { creator, _ ->
      VideoPage(listOf(card(creator.creatorId)))
    }
    override val creatorProfiles = object : CreatorProfileProvider {
      override val supportsUploadSearch = true
      override fun searchUploads(identity: CreatorIdentity, query: String, request: VideoPageRequest): VideoPage {
        searchCalls.add(identity to query)
        return VideoPage(listOf(card(query)))
      }

      override fun loadProfile(identity: CreatorIdentity): CreatorProfile {
        profileCalls.add(identity)
        return CreatorProfile(identity, name = identity.creatorId)
      }
      override fun loadUploads(identity: CreatorIdentity, request: VideoPageRequest): VideoPage {
        uploadCalls.add(identity to request)
        assertEquals(30, request.pageSize)
        return uploads(identity, request)
      }
    }
    override fun loadRecommendations(request: VideoPageRequest): VideoPage = error("Not a creator operation")
    override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource =
        error("Profile requests never create a player source")
  }

  /** A serial owner dispatcher, like the app; the production helper owns its independent IO worker. */
  private class Harness(val provider: Probe = Probe()) : AutoCloseable {
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    val controller = UserProfileController(scope, PlatformContentSession(provider))
    suspend fun onOwner(block: UserProfileController.() -> Unit) = withContext(dispatcher) { controller.block() }
    suspend fun open(creator: CreatorIdentity) {
      onOwner { open(creator) }
      settled()
    }
    suspend fun view(): UserProfileView = withContext(dispatcher) {
      requireNotNull(controller.claimView(controller.state.value.identity))
    }
    suspend fun settled(): UserProfileState = withTimeout(5_000L) {
      controller.state.first { !it.loadingUploads && !it.loadingProfile }
    }
    override fun close() {
      scope.cancel()
      dispatcher.close()
    }
  }

  companion object {
    private val CREATOR = CreatorIdentity("probe", "creator:opaque")
    private fun cursor(page: Int) = "after:opaque/$page|not-a-protocol-page"
    private fun card(id: String) = Recommendation(id, id, "Creator", null, 12, 0, null,
        "asset:///fixture.mp4", platformId = "probe", partId = "part:opaque")
    private fun awaitIgnoringInterrupts(latch: CountDownLatch) {
      while (latch.count > 0L) {
        try { latch.await() } catch (_: InterruptedException) { /* Deliberate non-cooperative provider. */ }
      }
    }
  }
}
