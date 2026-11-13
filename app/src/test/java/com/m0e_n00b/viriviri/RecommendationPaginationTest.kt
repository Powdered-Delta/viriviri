package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import com.m0e_n00b.spatialworkbench.core.ContentAccess
import com.m0e_n00b.spatialworkbench.core.badgeText

class RecommendationPaginationTest {
  @Test
  fun chargingExclusiveAccessRequiresTheDedicatedSeasonFlag() {
    assertEquals(
        ContentAccess.CHARGING_EXCLUSIVE,
        recommendationAccess(isChargeableSeason = true),
    )
    assertEquals(
        ContentAccess.STANDARD,
        recommendationAccess(isChargeableSeason = false),
    )
  }

  @Test
  fun recommendationFeedMappingUsesOnlyExplicitChargingExclusiveField() {
    val charging =
        BilibiliPlaybackProvider.mapRecommendationVideo(
            BilibiliRecommendationVideo(
                bvid = "BV1charge",
                title = "Charge",
                authorName = "Creator",
                coverUrl = "",
                durationSeconds = 60,
                viewCount = 1,
                displayLabel = null,
                isChargeableSeason = true,
            )
        )
    val ordinary =
        BilibiliPlaybackProvider.mapRecommendationVideo(
            BilibiliRecommendationVideo(
                bvid = "BV1ordinary",
                title = "Ordinary",
                authorName = "Creator",
                coverUrl = "",
                durationSeconds = 60,
                viewCount = 1,
                displayLabel = null,
            )
        )

    assertEquals(ContentAccess.CHARGING_EXCLUSIVE, charging?.access)
    assertEquals(ContentAccess.STANDARD, ordinary?.access)
  }

  @Test
  fun recommendationFeedMappingCarriesLikeCount() {
    val mapped =
        BilibiliPlaybackProvider.mapRecommendationVideo(
            BilibiliRecommendationVideo(
                bvid = "BV1likes",
                title = "Likes",
                authorName = "Creator",
                coverUrl = "",
                durationSeconds = 60,
                viewCount = 100,
                likeCount = 42,
                displayLabel = null,
            )
        )

    assertEquals(42L, mapped?.likeCount)
  }

  @Test
  fun searchMappingCarriesChargingBadgeOnlyForExplicitFlag() {
    val mapped =
        BilibiliPlaybackProvider.mapVideoSearchResults(
            listOf(
                BilibiliSearchVideo("BV1charge", "Charge", "Creator", "", "1:00", "1", null, true),
                BilibiliSearchVideo("BV1ordinary", "Ordinary", "Creator", "", "1:00", "1", null),
            )
        )

    assertEquals(ContentAccess.CHARGING_EXCLUSIVE, mapped[0].access)
    assertEquals(ContentAccess.STANDARD, mapped[1].access)
  }

  @Test
  fun contentAccessBadgeTextUsesSharedContract() {
    assertEquals("充电", ContentAccess.CHARGING_EXCLUSIVE.badgeText())
    assertNull(ContentAccess.STANDARD.badgeText())
  }

  @Test
  fun mergeAppendsOnlyNewVideoIdsAndKeepsFirstOccurrence() {
    val first = recommendation("BV1first")
    val duplicate = recommendation("BV1first", title = "Duplicate")
    val second = recommendation("BV1second")

    val result = mergeRecommendationPage(listOf(first), listOf(duplicate, second), pageSize = 2)

    assertEquals(listOf(first, second), result.recommendations)
    assertEquals(1, result.addedCount)
    assertTrue(result.canLoadMore)
  }

  @Test
  fun shortOrFullyDuplicatePageStopsPagination() {
    val first = recommendation("BV1first")

    assertFalse(mergeRecommendationPage(listOf(first), emptyList()).canLoadMore)
    assertFalse(mergeRecommendationPage(listOf(first), listOf(first), pageSize = 1).canLoadMore)
  }

  @Test
  fun thumbnailUrlsUseHttpsAndRejectMissingOrUnsupportedValues() {
    assertEquals("https://i0.hdslb.com/cover.jpg", normalizedThumbnailUrl("//i0.hdslb.com/cover.jpg"))
    assertEquals("https://i0.hdslb.com/cover.jpg", normalizedThumbnailUrl("http://i0.hdslb.com/cover.jpg"))
    assertEquals("https://i0.hdslb.com/cover.jpg", normalizedThumbnailUrl("https://i0.hdslb.com/cover.jpg"))
    assertNull(normalizedThumbnailUrl("file:///tmp/cover.jpg"))
    assertNull(normalizedThumbnailUrl("  "))
  }

  @Test
  fun actualStateContinuesShortPagesWithoutTreatingTheirLengthAsProtocol() {
    val first = ViriViriUiState().applyVideoPage(VideoPage(listOf(recommendation("one")), "next:c"), reset = true)
    assertTrue(first.canRequestNextVideoPage())
    val second = first.applyVideoPage(VideoPage(listOf(recommendation("two")), "next:d"), "next:c")
    assertEquals(listOf("one", "two"), second.recommendations.map { it.videoId })
    assertEquals(setOf("next:c"), second.loadedPageCursors)
    assertTrue(second.canRequestNextVideoPage())
    assertEquals("next:d", second.nextCursor)
  }

  @Test
  fun actualStatePausesDuplicateOrEmptyFreshCursorPagesButOffersExplicitContinuation() {
    val first = recommendation("one")
    val state = ViriViriUiState(recommendations = listOf(first), canLoadMore = true, nextCursor = "next:c")
    for (items in listOf(emptyList(), listOf(first))) {
      val next = state.applyVideoPage(VideoPage(items, "next:d"), "next:c")
      assertTrue(next.paginationPaused)
      assertTrue(next.canLoadMore)
      assertFalse(next.canRequestNextVideoPage())
      assertTrue(next.canRequestNextVideoPage(retryFailed = true))
      val continued = next.applyVideoPage(VideoPage(listOf(recommendation("two")), null), "next:d")
      assertFalse(continued.canLoadMore)
      assertFalse(continued.paginationPaused)
      assertEquals(2, continued.recommendations.size)
    }
    val emptyFirst = ViriViriUiState().applyVideoPage(VideoPage(emptyList(), "first:c"), reset = true)
    assertTrue(emptyFirst.canRequestNextVideoPage(retryFailed = true))
    assertFalse(emptyFirst.canRequestNextVideoPage())
  }

  @Test
  fun actualStateStopsRepeatedAndNonAdjacentCursorCyclesEvenWithNewItems() {
    val first = ViriViriUiState().applyVideoPage(VideoPage(listOf(recommendation("one")), "c"), reset = true)
    val repeat = first.applyVideoPage(VideoPage(listOf(recommendation("two")), "c"), "c")
    assertFalse(repeat.canRequestNextVideoPage(retryFailed = true))
    assertNull(repeat.nextCursor)
    assertTrue(repeat.paginationError != null)
    val forward = first.applyVideoPage(VideoPage(listOf(recommendation("two")), "d"), "c")
    val cycle = forward.applyVideoPage(VideoPage(listOf(recommendation("three")), "c"), "d")
    assertFalse(cycle.canLoadMore)
    assertEquals(setOf("c", "d"), cycle.loadedPageCursors)
    val refreshed = cycle.applyVideoPage(VideoPage(listOf(recommendation("fresh")), "c"), reset = true)
    assertTrue(refreshed.canRequestNextVideoPage())
    assertTrue(refreshed.loadedPageCursors.isEmpty())
    assertNull(refreshed.paginationError)
  }

  @Test
  fun actualStateDistinguishesFailedContinuationFromTerminalAndBusyState() {
    val failed = ViriViriUiState(canLoadMore = true, nextCursor = "c", paginationError = "offline")
    assertFalse(failed.canRequestNextVideoPage())
    assertTrue(failed.canRequestNextVideoPage(retryFailed = true))
    assertFalse(failed.copy(isLoadingNextPage = true).canRequestNextVideoPage(retryFailed = true))
    assertFalse(failed.copy(isLoading = true).canRequestNextVideoPage(retryFailed = true))
    assertFalse(failed.copy(canLoadMore = false).canRequestNextVideoPage(retryFailed = true))
    val ended = failed.applyVideoPage(VideoPage(emptyList()), "c")
    assertFalse(ended.canRequestNextVideoPage(retryFailed = true))
    assertNull(ended.paginationError)
  }

  @Test
  fun actualStateDeduplicatesFullPlatformAndPartIdentityNotRawVideoId() {
    val base = recommendation("same")
    val parts = listOf(base.copy(platformId = "fake", partId = "warm"),
        base.copy(platformId = "fake", partId = "cool"), base.copy(platformId = "other", partId = "warm"))
    val state = ViriViriUiState().applyVideoPage(VideoPage(listOf(parts[0]), "c"), reset = true)
    val next = state.applyVideoPage(VideoPage(parts, "d"), "c")
    assertEquals(parts.map { it.identity }, next.recommendations.map { it.identity })
    assertFalse(next.paginationPaused)
    assertTrue(next.canRequestNextVideoPage())
  }

  private fun recommendation(videoId: String, title: String = videoId) =
      Recommendation(
          videoId = videoId,
          title = title,
          authorName = "author",
          coverUrl = null,
          durationSeconds = null,
          viewCount = null,
          displayLabel = null,
          videoUrl = "https://www.bilibili.com/video/$videoId",
      )
}
