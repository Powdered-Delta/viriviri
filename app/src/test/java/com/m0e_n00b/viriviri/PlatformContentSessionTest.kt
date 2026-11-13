package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import org.junit.Assert.*
import org.junit.Test

/** Tests AppState's real coordinator, not a second test-only routing implementation. */
class PlatformContentSessionTest {
  @Test fun unsupportedOperationsAreRejectedBeforeInvokingTheProvider() {
    val provider = Probe(PlatformCapabilities(recommendations = false, playback = false))
    val session = PlatformContentSession(provider)
    PlatformFeature.values().forEach { assertFalse(session.supports(it)) }
    rejected { session.loadRecommendations() }
    rejected { session.searchVideos("query", VideoListFilterState()) }
    rejected { session.hotSearchKeywords() }
    rejected { session.loadVideoContext(MEDIA) }
    rejected { session.loadRelatedVideos(MEDIA) }
    rejected { session.beginPlayback(MEDIA) }
    rejected { session.resolvePlaybackSource(ContentPlaybackRequest(MEDIA, 1)) }
    rejected { session.danmakuSource(ContentPlaybackRequest(MEDIA, 1)) }
    rejected { session.loadCreatorProfile(CREATOR) }
    rejected { session.loadCreatorUploads(CREATOR, VideoPageRequest()) }
    assertEquals(0, provider.calls)
    assertNull(session.currentPlayback())
  }

  @Test fun unavailableDescriptorOverridesEveryAdvertisedCapability() {
    val provider = Probe(unavailable = "Configuration is unavailable")
    val session = PlatformContentSession(provider)
    PlatformFeature.values().forEach {
      assertFalse(session.supports(it))
      assertEquals("Configuration is unavailable", session.unavailableMessage(it))
    }
    assertFalse(session.accepts(MEDIA))
    assertEquals("Configuration is unavailable", rejected { session.loadRecommendations() }.message)
    rejected { session.beginPlayback(MEDIA) }
    rejected { session.loadVideoContext(MEDIA) }
    rejected { session.loadCreatorProfile(CREATOR) }
    assertEquals(emptyMap<String, String>(), session.imageRequestHeaders())
    assertEquals(0, provider.calls)
  }

  @Test fun crossPlatformInputsCannotInvokeProviderOrInvalidateCurrentPlayback() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val current = session.beginPlayback(MEDIA)
    val foreign = MEDIA.copy(platformId = "other")
    assertFalse(session.accepts(foreign))
    rejected { session.beginPlayback(foreign) }
    rejected { session.loadVideoContext(foreign) }
    rejected { session.loadRelatedVideos(foreign) }
    rejected { session.resolvePlaybackSource(ContentPlaybackRequest(foreign, current.generation)) }
    rejected { session.danmakuSource(ContentPlaybackRequest(foreign, current.generation)) }
    rejected { session.loadCreatorProfile(CREATOR.copy(platformId = "other")) }
    rejected { session.loadCreatorUploads(CREATOR.copy(platformId = "other"), VideoPageRequest()) }
    assertEquals(0, provider.calls)
    assertSame(current, session.currentPlayback())
    assertTrue(session.isCurrent(current))
  }

  @Test fun foreignAndAccidentallyDefaultBilibiliCardsAreRejectedOnEveryPageRoute() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    // Deliberately omit platformId as an incorrectly ported legacy card constructor would.
    val omitted = Recommendation("video:opaque", "Title", "Author", null, null, null, null, "asset:///sample.mp4")
    assertEquals("bilibili", omitted.platformId)
    provider.page = VideoPage(listOf(omitted))
    assertTrue(rejected { session.loadRecommendations() } is IllegalArgumentException)
    rejected { session.searchVideos("query", VideoListFilterState()) }
    rejected { session.loadCreatorUploads(CREATOR, VideoPageRequest()) }
    provider.related = listOf(card(platformId = "other"))
    rejected { session.loadRelatedVideos(MEDIA) }
    assertEquals(4, provider.calls)
  }

  @Test fun opaqueCursorsAndSemanticFiltersAreForwardedWithoutHostDecoding() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val request = VideoPageRequest("after:opaque|not-a-page/blue", 17)
    val filter = VideoListFilterState(VideoListSort.FAVORITES, VideoListDateFilter.THIS_WEEK, VideoListDurationFilter.MEDIUM)
    provider.page = VideoPage(listOf(card()), "continue:next/opaque")
    assertSame(provider.page, session.loadRecommendations(request))
    assertSame(request, provider.lastRequest)
    assertSame(provider.page, session.searchVideos(" Query with spaces ", filter, request))
    assertEquals(" Query with spaces ", provider.lastQuery)
    assertSame(filter, provider.lastFilter)
    assertSame(request, provider.lastRequest)
    assertEquals(1, provider.page.items.size)
    assertEquals("continue:next/opaque", provider.page.nextCursor)
  }

  @Test fun successfulEmptyContentIsNotReportedAsUnsupported() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    assertTrue(session.loadRecommendations().items.isEmpty())
    assertTrue(session.searchVideos("nothing", VideoListFilterState()).items.isEmpty())
    assertEquals(VideoContextDetails(), session.loadVideoContext(MEDIA))
    assertTrue(session.loadRelatedVideos(MEDIA).isEmpty())
    assertEquals(4, provider.calls)
  }

  @Test fun detailsRejectForeignCreatorPartsCollectionsAndSamePlatformWrongVideoParts() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val part = VideoPart(MEDIA, 1, "A", 12, "asset:///a.mp4")
    listOf(
        VideoContextDetails(creator = CreatorProfile(CREATOR.copy(platformId = "other"))),
        VideoContextDetails(parts = listOf(part.copy(identity = MEDIA.copy(platformId = "other")))),
        VideoContextDetails(parts = listOf(part.copy(identity = MEDIA.copy(videoId = "another-video")))),
        VideoContextDetails(sections = listOf(VideoCollectionSection("Collection", listOf(card("other"))))),
    ).forEach { invalid ->
      provider.details = invalid
      assertTrue(rejected { session.loadVideoContext(MEDIA) } is IllegalArgumentException)
    }
    provider.details = VideoContextDetails(parts = listOf(part), creator = CreatorProfile(CREATOR))
    assertSame(provider.details, session.loadVideoContext(MEDIA))
  }

  @Test fun sameMediaNewGenerationInvalidatesOldTokensAndRecreatesDanmakuSource() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val first = session.beginPlayback(MEDIA)
    val source = session.danmakuSource(first)
    assertSame(source, session.danmakuSource(first))
    assertEquals(1, provider.danmakuCreations)
    val retry = session.beginPlayback(MEDIA)
    assertNotEquals(first.generation, retry.generation)
    assertFalse(session.isCurrent(first))
    rejected { session.danmakuSource(first) }
    rejected { session.resolvePlaybackSource(first) }
    assertEquals(1, provider.calls)
    val replacement = session.danmakuSource(retry)
    assertNotSame(source, replacement)
    assertSame(replacement, session.danmakuSource(retry))
    assertEquals(2, provider.danmakuCreations)
  }

  @Test fun changingPartInvalidatesOldRequestsWithoutParsingPartIds() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val first = session.beginPlayback(MEDIA)
    val secondPart = MEDIA.copy(partId = "panel:cool/non-numeric")
    val second = session.beginPlayback(secondPart)
    rejected { session.resolvePlaybackSource(first) }
    assertSame(provider.source, session.resolvePlaybackSource(second, PlaybackQuality.P720))
    assertEquals(secondPart, provider.lastMedia)
    assertEquals(PlaybackQuality.P720, provider.lastQuality)
    assertEquals(1, provider.calls)
  }

  @Test fun selectionChangedDuringResolutionRejectsTheLateResult() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    val original = session.beginPlayback(MEDIA)
    val nextMedia = MEDIA.copy(videoId = "next:video")
    provider.onResolve = { session.beginPlayback(nextMedia) }
    assertTrue(rejected { session.resolvePlaybackSource(original) } is IllegalStateException)
    assertEquals(nextMedia, session.currentPlayback()?.identity)
    assertEquals(1, provider.calls)
    provider.onResolve = {}
    assertSame(provider.source, session.resolvePlaybackSource(requireNotNull(session.currentPlayback())))
  }

  @Test fun creatorsUseOpaqueIdentityAndRejectMismatchedProfileResponses() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    assertEquals(CREATOR, session.loadCreatorProfile(CREATOR).identity)
    provider.profileResult = CreatorProfile(CREATOR.copy(creatorId = "different:creator"))
    rejected { session.loadCreatorProfile(CREATOR) }
    provider.profileResult = CreatorProfile(CREATOR.copy(platformId = "other"))
    rejected { session.loadCreatorProfile(CREATOR) }
    val request = VideoPageRequest("author-page/opaque", 30)
    provider.page = VideoPage(listOf(card()))
    assertSame(provider.page, session.loadCreatorUploads(CREATOR, request))
    assertSame(request, provider.lastRequest)
  }

  @Test fun advertisedCreatorCapabilityRequiresAnActualImplementation() {
    val provider = Probe().apply { creatorProfiles = null }
    val session = PlatformContentSession(provider)
    assertFalse(session.supports(PlatformFeature.CREATOR_PROFILES))
    rejected { session.loadCreatorProfile(CREATOR) }
    rejected { session.loadCreatorUploads(CREATOR, VideoPageRequest()) }
    assertEquals(0, provider.calls)
  }

  @Test fun stableUiKeysIncludeEveryOpaqueComponentWithoutDelimiterCollisions() {
    val values = listOf("a", "b", "a|b", "1:a", "-1:", "part:two", "内容/分集")
    val identities = values.flatMap { platform -> values.flatMap { video ->
      (listOf<String?>(null) + values).map { part -> MediaIdentity(platform, video, part) }
    } }
    assertEquals(identities.size, identities.map { it.stableKey }.distinct().size)
    assertNotEquals(MEDIA.stableKey, MEDIA.copy(partId = null).stableKey)
    assertNotEquals(MEDIA.stableKey, MEDIA.copy(platformId = "other").stableKey)
  }

  @Test fun imageHeadersRejectCredentialNamesCaseInsensitivelyAndReturnSnapshots() {
    val provider = Probe()
    val session = PlatformContentSession(provider)
    listOf("Cookie", "cOoKiE2", "AUTHORIZATION", "Proxy-Authorization").forEach { key ->
      provider.headers = mapOf(key to "test-only-not-a-real-credential")
      assertTrue(rejected { session.imageRequestHeaders() } is IllegalArgumentException)
    }
    val headers = mutableMapOf("Referer" to "https://public.invalid/", "User-Agent" to "Test")
    provider.headers = headers
    val snapshot = session.imageRequestHeaders()
    headers["Referer"] = "https://changed.invalid/"
    assertEquals("https://public.invalid/", snapshot["Referer"])
    assertFalse(snapshot.keys.any { it.equals("Cookie", true) })
  }

  private fun card(platformId: String = ID) = Recommendation(
      MEDIA.videoId, "Title", "Author", null, 12, null, null, "asset:///sample.mp4",
      platformId = platformId, partId = MEDIA.partId, creatorId = CREATOR.creatorId,
  )

  private fun rejected(block: () -> Any?): Exception {
    try { block() } catch (error: Exception) { return error }
    throw AssertionError("Expected explicit rejection")
  }

  private class Probe(capabilities: PlatformCapabilities = ALL_CAPABILITIES, unavailable: String? = null) : VideoPlatform {
    override val descriptor = PlatformDescriptor(ID, "Probe", capabilities, unavailable)
    var calls = 0
    var danmakuCreations = 0
    var page = VideoPage(emptyList())
    var related = emptyList<Recommendation>()
    var details = VideoContextDetails()
    var profileResult: CreatorProfile? = null
    var headers: Map<String, String> = emptyMap()
    val source = PlaybackSource.Progressive("asset:///sample.mp4", "video/mp4")
    var onResolve: () -> Unit = {}
    var lastRequest: VideoPageRequest? = null
    var lastQuery: String? = null
    var lastFilter: VideoListFilterState? = null
    var lastMedia: MediaIdentity? = null
    var lastQuality: PlaybackQuality? = null
    override var creatorProfiles: CreatorProfileProvider? = object : CreatorProfileProvider {
      override fun loadProfile(identity: CreatorIdentity): CreatorProfile { calls++; return profileResult ?: CreatorProfile(identity) }
      override fun loadUploads(identity: CreatorIdentity, request: VideoPageRequest): VideoPage {
        calls++; lastRequest = request; return page
      }
    }
    override fun loadRecommendations(request: VideoPageRequest): VideoPage { calls++; lastRequest = request; return page }
    override fun searchVideos(query: String, filter: VideoListFilterState, request: VideoPageRequest): VideoPage {
      calls++; lastQuery = query; lastFilter = filter; lastRequest = request; return page
    }
    override fun hotSearchKeywords(limit: Int): List<String> { calls++; return listOf("test").take(limit) }
    override fun loadVideoContext(identity: MediaIdentity): VideoContextDetails { calls++; return details }
    override fun loadRelatedVideos(identity: MediaIdentity): List<Recommendation> { calls++; return related }
    override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource {
      calls++; lastMedia = identity; lastQuality = quality; onResolve(); return source
    }
    override fun danmakuSource(identity: MediaIdentity): DanmakuDataSource {
      calls++; danmakuCreations++
      return object : DanmakuDataSource {
        override val windowDurationMs = 10_000L
        override fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent> = emptyList()
      }
    }
    override fun imageRequestHeaders(): Map<String, String> { calls++; return headers }
  }

  companion object {
    private const val ID = "probe"
    private val MEDIA = MediaIdentity(ID, "video:opaque", "panel:warm")
    private val CREATOR = CreatorIdentity(ID, "creator:opaque")
    private val ALL_CAPABILITIES = PlatformCapabilities(
        recommendations = true, search = true, hotSearch = true, details = true, related = true,
        playback = true, danmaku = true, creatorProfiles = true, legacyAccount = true, legacyInteractions = true,
    )
  }
}
