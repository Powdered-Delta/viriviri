package com.m0e_n00b.viriviri

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises the actual startup selector, AppState's content coordinator, and danmaku runtime. */
class FakePlatformIntegrationTest {
  @Test
  fun productionSelectionReachesOfflinePagesPartsPlaybackAndSeekWithoutAnyBilibiliInitialization() {
    var bilibiliFactories = 0
    var fakeFactories = 0
    var legacySessionInitializations = 0
    val services = BuiltInPlatforms.load(
        openConfiguration = { ByteArrayInputStream(FAKE_CONFIG.toByteArray()) },
        developmentBuild = true,
        bilibiliFactory = { bilibiliFactories++; error("Bilibili must not be constructed for Fake") },
        fakeFactory = { fakeFactories++; PlatformAppServices(FakeVideoPlatform()) },
    )
    // This is the same pure admission used by PlatformAppServices.createLegacyServices. A false
    // capability must not execute even an accidentally supplied legacy/session factory.
    assertNull(createLegacyAddon(services.platform.descriptor) { legacySessionInitializations++; Unit })
    val session = PlatformContentSession(services.platform)
    assertEquals("fake", session.descriptor.id)
    val first = session.loadRecommendations()
    assertEquals(2, first.items.size)
    assertNotNull("A short page still has an opaque continuation", first.nextCursor)
    val second = session.loadRecommendations(VideoPageRequest(first.nextCursor))
    val third = session.loadRecommendations(VideoPageRequest(second.nextCursor))
    val all = first.items + second.items + third.items
    assertEquals(5, all.size)
    assertEquals(5, all.map { it.identity }.distinct().size)
    assertNull(third.nextCursor)
    assertTrue(all.all { it.platformId == "fake" && !it.videoId.startsWith("BV") && it.videoId.toLongOrNull() == null })
    assertTrue(all.all { it.contentId == null && it.authorUid == null && it.coverUrl == null })
    assertTrue(session.hotSearchKeywords().contains("warm"))

    val search = session.searchVideos("  OFFLINE  ", VideoListFilterState())
    val searchNext = session.searchVideos("offline", VideoListFilterState(), VideoPageRequest(search.nextCursor))
    assertEquals(4, (search.items + searchNext.items).map { it.identity }.distinct().size)
    assertTrue(session.searchVideos("no-such-pattern", VideoListFilterState()).items.isEmpty())
    assertTrue(session.searchVideos("offline", VideoListFilterState(duration = VideoListDurationFilter.LONG)).items.isEmpty())

    val card = first.items.first()
    val details = session.loadVideoContext(card.identity)
    assertEquals(2, details.parts.size)
    assertTrue(details.parts.all { it.partId.toLongOrNull() == null && it.contentId == null })
    assertTrue(details.parts.all { it.identity.platformId == "fake" && it.durationSeconds == 12 })
    assertTrue(details.description.orEmpty().contains("Development fixture"))
    assertEquals(4, session.loadRelatedVideos(card.identity).size)
    val warm = card.withPart(details.parts[0])
    val cool = card.withPart(details.parts[1])
    assertNotEquals(warm.identity, cool.identity)

    val warmRequest = session.beginPlayback(warm.identity)
    val warmPlayback = session.resolvePlaybackSource(warmRequest) as PlaybackSource.Progressive
    assertEquals("asset:///platforms/warm.mp4", warmPlayback.uri)
    assertEquals("video/mp4", warmPlayback.mimeType)
    assertTrue(warmPlayback.headers.isEmpty())
    val warmDanmaku = session.danmakuSource(warmRequest)
    assertSame(warmDanmaku, session.danmakuSource(warmRequest))

    val coolRequest = session.beginPlayback(cool.identity)
    assertFalse(session.isCurrent(warmRequest))
    assertTrue(rejected { session.resolvePlaybackSource(warmRequest) } is IllegalStateException)
    val coolPlayback = session.resolvePlaybackSource(coolRequest) as PlaybackSource.Progressive
    assertEquals("asset:///platforms/cool.mp4", coolPlayback.uri)
    assertTrue(coolPlayback.headers.isEmpty())
    val coolDanmaku = session.danmakuSource(coolRequest)
    assertNotSame(warmDanmaku, coolDanmaku)
    assertEquals(10_000L, coolDanmaku.windowDurationMs)
    assertNotEquals(warmDanmaku.loadWindow(0, 10_000).first().id, coolDanmaku.loadWindow(0, 10_000).first().id)

    val windows = mutableListOf<Pair<Long, Long>>()
    val recorded = object : DanmakuDataSource {
      override val windowDurationMs: Long = coolDanmaku.windowDurationMs
      override fun loadWindow(startMs: Long, endExclusiveMs: Long) =
          coolDanmaku.loadWindow(startMs, endExclusiveMs).also { windows.add(startMs to endExclusiveMs) }
    }
    val stream = DanmakuStreamSource(
        source = recorded,
        executor = Executor { it.run() },
        measure = { _, scale -> DanmakuRenderMetrics(100f, scale, 0xFFFFFFFF.toInt(), 4f) },
    )
    try {
      val firstCanvas = DanmakuCanvasRuntime(stream)
      val secondCanvas = DanmakuCanvasRuntime(stream)
      firstCanvas.advance(0L, flightTimeMs = 0L)
      assertEquals(listOf(0L), firstCanvas.active.map { it.event.startMs })
      firstCanvas.advance(9_000L, flightTimeMs = 9_000L)
      assertTrue(firstCanvas.active.any { it.event.startMs == 9_000L })
      assertTrue("Actual runtime prefetches the next 10s window", windows.contains(10_000L to 20_000L))
      firstCanvas.advance(10_000L, flightTimeMs = 10_000L)
      assertEquals(1, firstCanvas.active.count { it.event.startMs == 10_000L })
      secondCanvas.advance(10_000L, flightTimeMs = 0L)
      val retainedSecondCanvas = secondCanvas.active.map { it.event.id }
      assertTrue(secondCanvas.active.any { it.event.startMs == 10_000L })
      firstCanvas.advance(0L, flightTimeMs = 10_000L)
      assertEquals(listOf(0L), firstCanvas.active.map { it.event.startMs })
      assertEquals("Seeking one canvas does not reset its peer", retainedSecondCanvas, secondCanvas.active.map { it.event.id })
      assertEquals(1, windows.count { it.first == 0L })
      assertEquals(1, windows.count { it.first == 10_000L })
      assertTrue(stream.eventsInBucket(90L).all { it.startMs < 10_000L })
      assertEquals(listOf(10_000L), stream.eventsInBucket(100L).map { it.startMs })
    } finally {
      stream.close()
    }
    assertEquals(1, fakeFactories)
    assertEquals(0, bilibiliFactories)
    assertEquals(0, legacySessionInitializations)
  }

  @Test
  fun unsupportedCapabilitiesAndForeignOrUnknownIdentitiesAreExplicitlyRejected() {
    val session = PlatformContentSession(FakeVideoPlatform())
    listOf(PlatformFeature.CREATOR_PROFILES, PlatformFeature.LEGACY_ACCOUNT, PlatformFeature.LEGACY_INTERACTIONS)
        .forEach { feature ->
          assertFalse(session.supports(feature))
          assertEquals(session.unavailableMessage(feature), rejected { session.requireCapability(feature) }.message)
        }
    assertTrue(rejected { session.loadCreatorProfile(CreatorIdentity("fake", "artist:local")) } is IllegalStateException)
    assertTrue(rejected { session.beginPlayback(MediaIdentity("bilibili", "study:color-pair")) } is IllegalArgumentException)
    val provider = FakeVideoPlatform()
    assertTrue(rejected { provider.resolvePlaybackSource(MediaIdentity("fake", "absent")) } is PlaybackProviderException)
    assertTrue(rejected { provider.danmakuSource(MediaIdentity("fake", "study:color-pair", "123")) } is PlaybackProviderException)
    assertTrue(provider.imageRequestHeaders().isEmpty())
  }

  @Test
  fun cursorsAreBoundToTheIssuingOfflineQueryAndFilter() {
    val provider = FakeVideoPlatform()
    val recommendations = provider.loadRecommendations()
    val search = provider.searchVideos("offline")
    assertTrue(rejected { provider.searchVideos("offline", request = VideoPageRequest(recommendations.nextCursor)) } is PlaybackProviderException)
    assertTrue(rejected { provider.searchVideos("warm", request = VideoPageRequest(search.nextCursor)) } is PlaybackProviderException)
    assertTrue(rejected {
      provider.searchVideos("offline", VideoListFilterState(sort = VideoListSort.LATEST), VideoPageRequest(search.nextCursor))
    } is PlaybackProviderException)
  }

  @Test
  fun releaseFakeUnknownSchemaAndCorruptSelectionNeverInitializeAnyProviderOrSession() {
    var providers = 0
    var sessions = 0
    listOf(
        FAKE_CONFIG to false,
        "{\"schemaVersion\":1,\"platform\":\"missing\"}" to true,
        "{\"schemaVersion\":2,\"platform\":\"bilibili\"}" to true,
        "{\"schemaVersion\":1,\"platform\":\"fake\",\"platform\":\"bilibili\"}" to true,
        "not json" to true,
    ).forEach { (json, debug) ->
      val services = BuiltInPlatforms.load(
          openConfiguration = { ByteArrayInputStream(json.toByteArray()) },
          developmentBuild = debug,
          bilibiliFactory = { providers++; error("Unexpected Bilibili construction") },
          fakeFactory = { providers++; error("Unexpected Fake construction") },
      )
      val descriptor = services.platform.descriptor
      assertNotNull(descriptor.unavailableReason)
      assertFalse(descriptor.capabilities.recommendations)
      assertFalse(descriptor.capabilities.playback)
      assertNull(createLegacyAddon(descriptor) { sessions++; Unit })
      assertEquals(descriptor.unavailableReason, rejected { PlatformContentSession(services.platform).loadRecommendations() }.message)
    }
    assertEquals(0, providers)
    assertEquals(0, sessions)
  }

  @Test
  fun shippedFixturesContainRealBaselineAvcVideoFramesAcrossTheWindowBoundary() {
    listOf("warm.mp4", "cool.mp4").forEach { name ->
      val bytes = projectFile("src/debug/assets/platforms/$name").readBytes()
      assertTrue(bytes.size in 1_024..102_400)
      val container = bytes.toString(Charsets.ISO_8859_1)
      assertEquals("ftyp", container.substring(4, 8))
      val stsd = container.indexOf("stsd")
      val avc1 = container.indexOf("avc1", stsd)
      val avcc = container.indexOf("avcC", avc1)
      val mdhd = container.indexOf("mdhd")
      val stsz = container.indexOf("stsz")
      assertTrue(listOf(stsd, avc1, avcc, mdhd, stsz).all { it > 0 })
      assertTrue(container.contains("vide"))
      assertTrue(container.indexOf("moov") < container.indexOf("mdat"))
      assertEquals(320, ByteBuffer.wrap(bytes, avc1 + 28, 2).short.toInt() and 0xffff)
      assertEquals(180, ByteBuffer.wrap(bytes, avc1 + 30, 2).short.toInt() and 0xffff)
      assertEquals(66, bytes[avcc + 5].toInt() and 0xff) // AVC Baseline profile, not an audio placeholder.
      assertEquals(0, bytes[mdhd + 4].toInt()) // Version 0 mdhd, so the offsets below are fixed.
      val timescale = unsignedInt(bytes, mdhd + 16)
      assertTrue(timescale > 0)
      assertEquals(12L * timescale, unsignedInt(bytes, mdhd + 20))
      assertEquals(144L, unsignedInt(bytes, stsz + 12)) // 12 seconds * 12 actual video samples/second.
    }
  }

  @Test
  fun applicationUsesTheSameStartupLoaderRatherThanTheOldHardcodedConstructor() {
    val application = projectFile("src/main/java/com/m0e_n00b/viriviri/ViriViriApplication.kt").readText()
    assertTrue(application.contains("BuiltInPlatforms.load("))
    assertTrue(application.contains("assets.open(PlatformConfigurationLoader.ASSET_PATH)"))
    assertTrue(application.contains("ViriViriAppState(applicationContext, services = services)"))
    assertFalse(application.contains("ViriViriAppState(applicationContext)"))
  }

  private fun projectFile(path: String): File = listOf(File(path), File("app/$path")).first { it.isFile }

  private fun unsignedInt(bytes: ByteArray, offset: Int): Long =
      ByteBuffer.wrap(bytes, offset, 4).int.toLong() and 0xffff_ffffL

  private fun rejected(block: () -> Any?): Exception {
    try {
      block()
    } catch (error: Exception) {
      return error
    }
    throw AssertionError("Expected explicit rejection")
  }

  companion object {
    private const val FAKE_CONFIG = "{\"schemaVersion\":1,\"platform\":\"fake\"}"
  }
}
