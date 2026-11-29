package com.m0e_n00b.viriviri

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** All Bilibili calls use injected transports; these tests never open a socket or create a player. */
class PlatformContractTest {
  @Test fun opaqueIdentitiesKeepPlatformsVideosAndPartsDistinct() {
    val identity = MediaIdentity("fixture", "film:river/intro", "chapter:opening")
    assertEquals("chapter:opening", identity.partId)
    assertEquals(MediaIdentity("fixture", "film:river/intro"), identity.videoIdentity())
    assertNotEquals(identity, identity.copy(platformId = "other"))
    assertNotEquals(identity, identity.copy(partId = "chapter:ending"))
    assertNotEquals(CreatorIdentity("fixture", "artist:river"), CreatorIdentity("other", "artist:river"))
    assertThrows(IllegalArgumentException::class.java) { MediaIdentity("", "film") }
    assertThrows(IllegalArgumentException::class.java) { MediaIdentity("fixture", "film", " ") }
  }

  @Test fun legacyNumbersNeverBecomeNeutralPartOrCreatorKeys() {
    val video = card("fixture", "film:river").copy(contentId = 123L, authorUid = 456L)
    assertEquals(MediaIdentity("fixture", "film:river"), video.identity)
    assertNull(video.creatorIdentity)
    val explicit = video.copy(partId = "chapter:two", creatorId = "artist:river")
    assertEquals(MediaIdentity("fixture", "film:river", "chapter:two"), explicit.identity)
    assertEquals(CreatorIdentity("fixture", "artist:river"), explicit.creatorIdentity)
    assertEquals(explicit.identity, explicit.copy(contentId = null, authorUid = null).identity)
  }

  @Test fun neutralPageMergeDeduplicatesCompleteIdentityRatherThanRawVideoKey() {
    val first = card("fixture", "shared", "one")
    val anotherPlatform = card("other", "shared", "one")
    val anotherPart = card("fixture", "shared", "two")
    val result = mergeRecommendationPage(listOf(first),
        listOf(first.copy(title = "duplicate"), anotherPlatform, anotherPart), pageSize = 3)
    assertEquals(listOf(first, anotherPlatform, anotherPart), result.recommendations)
    assertEquals(2, result.addedCount)
    assertTrue(result.canLoadMore)
  }

  @Test fun pageRequestBoundsAndOpaqueCursorAreExplicit() {
    assertEquals("not/a/page-number", VideoPageRequest("not/a/page-number", 1).cursor)
    assertEquals(100, VideoPageRequest(pageSize = 100).pageSize)
    assertThrows(IllegalArgumentException::class.java) { VideoPageRequest(cursor = " ") }
    assertThrows(IllegalArgumentException::class.java) { VideoPageRequest(pageSize = 0) }
    assertThrows(IllegalArgumentException::class.java) { VideoPageRequest(pageSize = 101) }
    assertNull(VideoPage(emptyList()).nextCursor)
  }

  @Test fun playbackDescriptionsSupportLocalUrisAndIndependentTrackHeaders() {
    for (uri in listOf("asset:///platform_fixtures/sample.mp4", "file:///tmp/sample.mp4", "content://media/42")) {
      assertEquals(uri, PlaybackSource.Progressive(uri, "video/mp4").uri)
    }
    val video = PlaybackSource.Progressive("https://video.invalid/track", "video/mp4", mapOf("Referer" to "public-video"))
    val audio = PlaybackSource.Progressive("https://audio.invalid/track", "audio/mp4", mapOf("Referer" to "public-audio"))
    assertEquals(video, PlaybackSource.Merged(video, audio).video)
    assertEquals("public-audio", PlaybackSource.Merged(video, audio).audio.headers["Referer"])
    assertThrows(IllegalArgumentException::class.java) { PlaybackSource.Progressive(" ") }
  }

  @Test fun unsupportedDefaultOperationsDoNotFallBackToBilibili() {
    val platform = object : VideoPlatform {
      override val descriptor = PlatformDescriptor("offline", "Unavailable",
          PlatformCapabilities(recommendations = false, playback = false), "Unknown configured platform")
      override fun loadRecommendations(request: VideoPageRequest): VideoPage =
          throw UnsupportedPlatformCapabilityException(descriptor.id, "recommendations")
      override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource =
          throw UnsupportedPlatformCapabilityException(descriptor.id, "playback")
    }
    assertThrows(UnsupportedPlatformCapabilityException::class.java) { platform.searchVideos("query") }
    assertThrows(UnsupportedPlatformCapabilityException::class.java) { platform.loadVideoContext(MediaIdentity("offline", "x")) }
    assertNull(platform.creatorProfiles)
    assertSame(EmptyDanmakuDataSource, platform.danmakuSource(MediaIdentity("offline", "x")))
    assertTrue(platform.imageRequestHeaders().isEmpty())
    assertEquals("Unknown configured platform", platform.descriptor.unavailableReason)
  }

  @Test fun bilibiliRecommendationCursorPreservesFreshIndexBrushAndWebFeedParameters() {
    val protocol = Protocol(json = { url ->
      assertEquals(BilibiliPlaybackProvider.RECOMMENDATION_ENDPOINT_PATH, URI(url).path)
      val fresh = params(url).getValue("fresh_idx").toInt()
      val count = when (fresh) {
        0 -> 20
        1 -> 2
        2 -> 0
        else -> error("Unexpected feed page")
      }
      feed(count, fresh * 20)
    })
    val first = protocol.platform.loadRecommendations()
    val next = protocol.platform.loadRecommendations(VideoPageRequest(requireNotNull(first.nextCursor)))
    assertEquals(20, first.items.size)
    assertEquals(2, next.items.size)
    val end = protocol.platform.loadRecommendations(VideoPageRequest(requireNotNull(next.nextCursor)))
    assertTrue(end.items.isEmpty())
    assertNull(end.nextCursor)
    assertTrue(first.items.all { it.identity.platformId == "bilibili" })
    assertEquals(CreatorIdentity("bilibili", "45"), first.items.first().creatorIdentity)
    assertEquals(mapOf("version" to "1", "feed_version" to "V8", "homepage_ver" to "1", "ps" to "20",
        "fresh_idx" to "0", "brush" to "0", "fresh_type" to "4"), params(protocol.jsonRequests[0].url))
    assertEquals("1", params(protocol.jsonRequests[1].url)["fresh_idx"])
    assertEquals("1", params(protocol.jsonRequests[1].url)["brush"])
    assertTrue(protocol.jsonRequests.all { "Cookie" !in it.headers })
  }

  @Test fun bilibiliSearchMapsNeutralFiltersSignsWbiAndAdvancesOnlyItsCursor() {
    val protocol = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else searchResults(if (params(url)["page"] == "1") 2 else 1)
    })
    val filter = VideoListFilterState(VideoListSort.FAVORITES, VideoListDateFilter.THIS_WEEK, VideoListDurationFilter.MEDIUM)
    val first = protocol.platform.searchVideos("  virtual   reality\tvideo  ", filter, VideoPageRequest(pageSize = 2))
    val next = protocol.platform.searchVideos("virtual reality video", filter, VideoPageRequest(first.nextCursor, 2))
    assertNull(next.nextCursor)
    val searches = protocol.jsonRequests.filter { URI(it.url).path == BilibiliPlaybackProvider.VIDEO_SEARCH_ENDPOINT_PATH }
    assertEquals(2, searches.size)
    assertTrue(searches.first().url.contains("keyword=virtual%20reality%20video"))
    assertWbi(searches.first().url, mapOf("search_type" to "video", "keyword" to "virtual reality video",
        "page" to "1", "page_size" to "2", "order" to "stow", "platform" to "pc",
        "web_location" to "1430654", "pubdate" to "2", "duration" to "2"))
    assertEquals("2", params(searches[1].url)["page"])
    assertEquals(CreatorIdentity("bilibili", "45"), first.items.first().creatorIdentity)
  }

  @Test fun bilibiliDefaultSearchStillUsesTotalRankAndOmitsOptionalRanges() {
    val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else searchResults(0) })
    assertNull(protocol.platform.searchVideos("video").nextCursor)
    val query = params(protocol.jsonRequests.last().url)
    assertEquals("totalrank", query["order"])
    assertFalse("pubdate" in query)
    assertFalse("duration" in query)
  }

  @Test fun bilibiliHotSearchRetainsItsPublicEndpointDefaultLimitAndEmptyFailureFallback() {
    val protocol = Protocol(json = {
      JSONObject().put("data", JSONObject().put("list", JSONArray().also { list ->
        repeat(20) { list.put(JSONObject().put("keyword", " keyword-$it ")) }
      }))
    })
    assertEquals((0 until 14).map { "keyword-$it" }, protocol.platform.hotSearchKeywords())
    assertEquals(listOf("keyword-0", "keyword-1"), protocol.platform.hotSearchKeywords(2))
    assertEquals("https://s.search.bilibili.com/main/hotword", protocol.jsonRequests.first().url)
    assertEquals("https://www.bilibili.com", protocol.jsonRequests.first().headers["Referer"])
    val failure = Protocol(json = { throw PlaybackProviderException("fixture hot-search failure") })
    assertTrue(failure.platform.hotSearchKeywords().isEmpty())
  }

  @Test fun blankSearchAndInvalidCursorsCannotStartRequests() {
    val untouched = Protocol()
    assertTrue(untouched.platform.searchVideos(" \t ").items.isEmpty())
    assertThrows(IllegalArgumentException::class.java) {
      untouched.platform.loadRecommendations(VideoPageRequest("fixture:page-two"))
    }
    assertTrue(untouched.jsonRequests.isEmpty())

    val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else searchResults(1) })
    val first = protocol.platform.searchVideos("river", request = VideoPageRequest(pageSize = 1))
    val count = protocol.jsonRequests.size
    val cursor = requireNotNull(first.nextCursor)
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.searchVideos("different", request = VideoPageRequest(cursor, 1))
    }
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.searchVideos("river", VideoListFilterState(sort = VideoListSort.LATEST), VideoPageRequest(cursor, 1))
    }
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.searchVideos("river", request = VideoPageRequest(cursor, 2))
    }
    assertThrows(IllegalArgumentException::class.java) { protocol.platform.loadRecommendations(VideoPageRequest(cursor, 1)) }
    assertEquals(count, protocol.jsonRequests.size)
  }

  @Test fun bilibiliRejectsCrossPlatformAndInvalidProtocolKeysBeforeTransport() {
    val protocol = Protocol()
    val foreign = MediaIdentity("fixture", "BVsample", "202")
    assertThrows(IllegalArgumentException::class.java) { protocol.platform.loadVideoContext(foreign) }
    assertThrows(IllegalArgumentException::class.java) { protocol.platform.loadRelatedVideos(foreign) }
    assertThrows(IllegalArgumentException::class.java) { protocol.platform.resolvePlaybackSource(foreign) }
    assertThrows(IllegalArgumentException::class.java) { protocol.platform.danmakuSource(foreign) }
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample", "chapter:two"))
    }
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.creatorProfiles.loadProfile(CreatorIdentity("fixture", "45"))
    }
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.creatorProfiles.loadUploads(CreatorIdentity("bilibili", "artist:river"))
    }
    assertTrue(protocol.jsonRequests.isEmpty())
    assertTrue(protocol.binaryRequests.isEmpty())
  }

  @Test fun bilibiliPlaybackPreservesEveryQualityAndReturnsOnlyAvcAacDescriptions() {
    val expectedQn = listOf(80, 16, 32, 64, 80)
    for ((index, quality) in PlaybackQuality.entries.withIndex()) {
      val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else dash() })
      protocol.provider.sessionCookieHeader = { "fixture-cookie" }
      val source = protocol.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample", "202"), quality)
          as PlaybackSource.Merged
      val height = quality.maximumHeight ?: 1080
      assertEquals("https://cdn.invalid/video-$height", source.video.uri)
      assertEquals("https://cdn.invalid/audio", source.audio.uri)
      assertEquals("video/mp4", source.video.mimeType)
      assertEquals("audio/mp4", source.audio.mimeType)
      assertEquals("https://www.bilibili.com/video/BVsample", source.video.headers["Referer"])
      assertTrue(source.video.headers.getValue("User-Agent").isNotBlank())
      assertEquals(source.video.headers, source.audio.headers)
      assertFalse(source.video.headers.keys.any { it.equals("Cookie", ignoreCase = true) })
      assertFalse(protocol.platform.imageRequestHeaders().keys.any { it.equals("Cookie", ignoreCase = true) })
      assertEquals(listOf("/x/web-interface/nav", "/x/player/wbi/playurl"), protocol.jsonRequests.map { URI(it.url).path })
      assertTrue(protocol.jsonRequests.all { it.headers["Cookie"] == "fixture-cookie" })
      assertWbi(protocol.jsonRequests.last().url, mapOf("bvid" to "BVsample", "cid" to "202",
          "fnval" to "16", "fourk" to "1", "qn" to expectedQn[index].toString()))
    }
  }

  @Test fun bilibiliAnonymousPlaybackHonorsGuest1080pPreferenceAndUsesAvailableStreams() {
    val protocol = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else dash().also { it.getJSONObject("data").getJSONObject("dash").getJSONArray("video").remove(1) }
    })
    // The account controller returns null for browsing in incognito, even with a saved session.
    protocol.provider.sessionCookieHeader = { null }
    val identity = MediaIdentity("bilibili", "BVsample", "202")
    val expectedTrial = mapOf(
        (PlaybackQuality.AUTO to true) to "1",
        (PlaybackQuality.P1080 to true) to "1",
        (PlaybackQuality.P1080 to false) to null,
        (PlaybackQuality.P720 to true) to null,
    )
    for ((selection, expected) in expectedTrial) {
      val (quality, enabled) = selection
      val source = protocol.platform.resolvePlaybackSource(identity, quality, tryGuest1080p = enabled)
          as PlaybackSource.Merged
      val request = protocol.jsonRequests.last()
      assertEquals("/x/player/wbi/playurl", URI(request.url).path)
      assertEquals(selection.toString(), expected, params(request.url)["try_look"])
      assertEquals("https://cdn.invalid/video-720", source.video.uri)
    }
    assertTrue(protocol.jsonRequests.none { "Cookie" in it.headers })
  }

  @Test fun bilibiliDefaultPlaybackResolvesFirstPartAndRejectsMismatchedViewIdentity() {
    val protocol = Protocol(json = { url -> when (URI(url).path) {
      "/x/web-interface/view" -> view("BVsample", 101)
      "/x/web-interface/nav" -> nav()
      else -> dash()
    } })
    protocol.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample"))
    assertEquals("101", params(protocol.jsonRequests.last().url)["cid"])
    assertEquals("/x/web-interface/view", URI(protocol.jsonRequests.first().url).path)
    val mismatch = Protocol(json = { view("BVother", 101) })
    assertThrows(PlaybackProviderException::class.java) {
      mismatch.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample"))
    }
    assertEquals(1, mismatch.jsonRequests.size)
  }

  @Test fun missingDashOrCompatibleTracksNeverTriggersSpeculativeFallback() {
    val responses = listOf(
        JSONObject("""{"code":0,"data":{}}"""),
        JSONObject("""{"code":0,"data":{"dash":{"video":[{"codecs":"hev1","height":1080}],"audio":[]}}}"""),
        JSONObject("""{"code":0,"data":{"dash":{"video":[{"codecs":"avc1","height":1080}],"audio":[{"codecs":"opus"}]}}}"""),
    )
    for (response in responses) {
      val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else response })
      assertThrows(PlaybackProviderException::class.java) {
        protocol.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample", "202"))
      }
      assertEquals(2, protocol.jsonRequests.size)
    }
  }

  @Test fun bilibiliDetailsRelatedAndPublicCreatorProfileUseNeutralResults() {
    val protocol = Protocol(json = { url -> when (URI(url).path) {
      "/x/web-interface/view" -> JSONObject("""{"code":0,"data":{"bvid":"BVsample","aid":99,
        "owner":{"mid":45,"name":"River","face":"https://image.invalid/a"},"desc":"Description",
        "pages":[{"cid":101,"page":1,"part":"First"},{"cid":202,"page":2,"part":"Second"}]}}""")
      "/x/web-interface/archive/related" -> JSONObject().put("code", 0).put("data", JSONArray()
          .put(videoItem("BVsample")).put(videoItem("BVrelated")).put(videoItem("BVrelated")))
      "/x/web-interface/card" -> JSONObject("""{"code":0,"data":{"card":{"mid":"45","name":"River",
        "face":"https://image.invalid/a","sign":"Biography","vip":{"vipStatus":1,"label":{"text":"年度大会员"}},"friend":0},"follower":0,"archive_count":2,"like_num":9876}}""")
      else -> error("Unexpected fixture request")
    } })
    val details = protocol.platform.loadVideoContext(MediaIdentity("bilibili", "BVsample"))
    assertEquals(listOf("101", "202"), details.parts.map { it.partId })
    assertEquals("https://www.bilibili.com/video/BVsample?p=2", details.parts[1].videoUrl)
    assertEquals(CreatorIdentity("bilibili", "45"), details.creator?.identity)
    assertEquals("Description", details.description)
    assertEquals(99L, details.aid)
    assertEquals(listOf(MediaIdentity("bilibili", "BVrelated")),
        protocol.platform.loadRelatedVideos(MediaIdentity("bilibili", "BVsample")).map { it.identity })
    val profile = protocol.platform.creatorProfiles.loadProfile(CreatorIdentity("bilibili", "45"))
    assertEquals("Biography", profile.biography)
    assertEquals(0L, profile.followers)
    assertEquals(0L, profile.followingCount)
    assertEquals(9876L, profile.receivedLikes)
    assertEquals("年度大会员", profile.membershipLabel)
    assertEquals(mapOf("mid" to "45", "photo" to "false"), params(protocol.jsonRequests.last().url))
  }

  @Test fun creatorUploadCursorStaysBoundToCreatorAndUsesBilibiliSignedParameters() {
    val protocol = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else JSONObject().put("code", 0).put("data", JSONObject()
          .put("page", JSONObject().put("count", 4))
          .put("list", JSONObject().put("vlist", JSONArray()
              .put(videoItem("BVupload-${params(url)["pn"]}").put("mid", 45)))))
    })
    val creator = CreatorIdentity("bilibili", "45")
    val first = protocol.platform.creatorProfiles.loadUploads(creator, VideoPageRequest(pageSize = 2))
    val next = protocol.platform.creatorProfiles.loadUploads(creator, VideoPageRequest(first.nextCursor, 2))
    assertEquals(creator, first.items.single().creatorIdentity)
    assertNull(next.nextCursor)
    val requests = protocol.jsonRequests.filter { URI(it.url).path == "/x/space/wbi/arc/search" }
    assertWbi(requests.first().url, mapOf("mid" to "45", "pn" to "1", "ps" to "2", "tid" to "0",
        "order" to "pubdate", "platform" to "web", "web_location" to "333.1387"))
    assertEquals("https://space.bilibili.com/45", requests.first().headers["Referer"])
    assertEquals("2", params(requests.last().url)["pn"])
    val count = protocol.jsonRequests.size
    assertThrows(IllegalArgumentException::class.java) {
      protocol.platform.creatorProfiles.loadUploads(CreatorIdentity("bilibili", "46"), VideoPageRequest(first.nextCursor, 2))
    }
    assertEquals(count, protocol.jsonRequests.size)
  }

  @Test fun creatorUploadSearchSignsKeywordAndScopesItsCursor() {
    val protocol = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else JSONObject().put("code", 0).put("data", JSONObject()
          .put("page", JSONObject().put("count", 4))
          .put("list", JSONObject().put("vlist", JSONArray()
              .put(videoItem("BVkeyword").put("mid", 45))
              .put(videoItem("BVwrongCreator").put("mid", 46)))))
    })
    val creator = CreatorIdentity("bilibili", "45")
    val provider = protocol.platform.creatorProfiles
    val first = provider.searchUploads(creator, "  VR   投稿 ", VideoPageRequest(pageSize = 2))
    val request = protocol.jsonRequests.last()
    assertEquals("45", params(request.url)["mid"])
    assertEquals("VR 投稿", params(request.url)["keyword"])
    assertWbi(request.url, mapOf("mid" to "45", "pn" to "1", "ps" to "2", "tid" to "0",
        "order" to "pubdate", "platform" to "web", "web_location" to "333.1387", "keyword" to "VR 投稿"))
    assertEquals(listOf("BVkeyword"), first.items.map { it.identity.videoId })
    val next = VideoPageRequest(requireNotNull(first.nextCursor), 2)
    assertThrows(IllegalArgumentException::class.java) { provider.searchUploads(creator, "其他", next) }
    assertThrows(IllegalArgumentException::class.java) { provider.loadUploads(creator, next) }
    assertThrows(IllegalArgumentException::class.java) {
      provider.searchUploads(CreatorIdentity("bilibili", "46"), "VR 投稿", next)
    }
    provider.searchUploads(creator, "VR 投稿", next)
    assertEquals("2", params(protocol.jsonRequests.last().url)["pn"])
  }

  @Test fun danmakuSourceIsLazyAndMapsHalfOpenWindowsToOneBasedBilibiliSegments() {
    val protocol = Protocol(json = { view("BVsample", 101) }, binary = { url ->
      if (params(url)["segment_index"] == "1") event(1, 0) + event(2, 359_999) + event(3, 360_000)
      else event(4, 360_000) + event(5, 720_000)
    })
    val source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample"))
    assertEquals(360_000L, source.windowDurationMs)
    assertTrue(protocol.jsonRequests.isEmpty())
    assertTrue(protocol.binaryRequests.isEmpty())
    assertEquals(listOf(0L, 359_999L), source.loadWindow(0, 360_000).map { it.startMs })
    assertEquals(listOf(360_000L), source.loadWindow(360_000, 720_000).map { it.startMs })
    assertEquals(1, protocol.jsonRequests.size)
    assertEquals(listOf("1", "2"), protocol.binaryRequests.map { params(it.url)["segment_index"] })
    assertTrue(protocol.binaryRequests.all {
      URI(it.url).path == "/x/v2/dm/web/seg.so" && params(it.url)["oid"] == "101" && params(it.url)["type"] == "1"
    })
    assertEquals("https://www.bilibili.com/", protocol.binaryRequests.first().headers["Referer"])
  }

  @Test fun danmakuExplicitPartBypassesViewAndTransportFailureIsNotSuccessfulEmptyData() {
    val failure = PlaybackProviderException("offline fixture failure")
    val protocol = Protocol(binary = { throw failure })
    val source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample", "202"))
    assertSame(failure, assertThrows(PlaybackProviderException::class.java) { source.loadWindow(0, 360_000) })
    assertTrue(protocol.jsonRequests.isEmpty())
    assertEquals("202", params(protocol.binaryRequests.single().url)["oid"])
    val empty = Protocol(binary = { byteArrayOf() })
    assertTrue(empty.platform.danmakuSource(MediaIdentity("bilibili", "BVsample", "202")).loadWindow(0, 360_000).isEmpty())
  }

  @Test fun invalidDanmakuWindowIsRejectedBeforeLazyCidResolution() {
    val protocol = Protocol()
    val source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample"))
    assertThrows(IllegalArgumentException::class.java) { source.loadWindow(-1, 359_999) }
    assertThrows(IllegalArgumentException::class.java) { source.loadWindow(1, 360_001) }
    assertThrows(IllegalArgumentException::class.java) { source.loadWindow(0, 720_000) }
    val tooLate = Int.MAX_VALUE.toLong() * 360_000L
    assertThrows(IllegalArgumentException::class.java) { source.loadWindow(tooLate, tooLate + 360_000) }
    assertTrue(protocol.jsonRequests.isEmpty())
    assertTrue(protocol.binaryRequests.isEmpty())
  }

  @Test fun concurrentWindowLoadsResolveCidOnlyOnce() {
    val protocol = Protocol(json = { view("BVsample", 101) }, binary = { byteArrayOf() })
    val source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample"))
    val start = CountDownLatch(1)
    val executor = Executors.newFixedThreadPool(2)
    try {
      val loads = (0..1).map { window -> executor.submit<List<*>> {
        assertTrue(start.await(2, TimeUnit.SECONDS))
        source.loadWindow(window * 360_000L, (window + 1) * 360_000L)
      } }
      start.countDown()
      loads.forEach { assertTrue(it.get(2, TimeUnit.SECONDS).isEmpty()) }
      assertEquals(1, protocol.jsonRequests.size)
      assertEquals(2, protocol.binaryRequests.size)
    } finally {
      start.countDown()
      executor.shutdownNow()
    }
  }

  @Test fun malformedDanmakuPayloadIsRejectedByTheProductionWindowButLegacyRemainsBestEffort() {
    val malformed = listOf(
        "{\"code\":-352}".toByteArray(), "<html>blocked</html>".toByteArray(),
        byteArrayOf(0x0a, 0x01), event(1, 0) + byteArrayOf(0x0a, 0x01),
    )
    for (payload in malformed) {
      val protocol = Protocol(binary = { payload })
      val source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample", "202"))
      assertThrows(PlaybackProviderException::class.java) { source.loadWindow(0, 360_000) }
      assertTrue(protocol.jsonRequests.isEmpty())
      assertEquals(1, protocol.binaryRequests.size)
    }
    val legacy = Protocol(binary = { event(1, 0) + byteArrayOf(0x0a, 0x01) })
    assertEquals(1, legacy.provider.loadDanmakuSegment(202, 1).size)
    assertEquals(1, legacy.binaryRequests.size)
  }

  @Test fun missingWrongTypeFractionalAndOverflowStatusCannotBecomeAnEmptySearchSuccess() {
    val invalidCodes = listOf<Any>(JSONObject.NULL, "0", true, JSONObject(), JSONArray(), 0.5, 4_294_967_296L)
    val missing = searchResults(0).also { it.remove("code") }
    val responses = listOf(missing) + invalidCodes.map { searchResults(0).put("code", it) }
    for (response in responses) {
      val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else response })
      val failure = assertThrows(PlaybackProviderException::class.java) { protocol.platform.searchVideos("video") }
      assertEquals("Bilibili returned an invalid response status", failure.message)
      assertEquals(2, protocol.jsonRequests.size)
    }
    for (zero in listOf<Number>(0, 0L, 0.0)) {
      val protocol = Protocol(json = { url ->
        if (URI(url).path == "/x/web-interface/nav") nav() else searchResults(0).put("code", zero)
      })
      assertTrue(protocol.platform.searchVideos("video").items.isEmpty())
    }
    val error = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else searchResults(0).put("code", -352).put("message", "Request rejected")
    })
    assertEquals("Request rejected", assertThrows(PlaybackProviderException::class.java) {
      error.platform.searchVideos("video")
    }.message)
  }

  @Test fun searchRequiresAResultArrayButALegalEmptyArrayIsTerminal() {
    val invalid = listOf(
        JSONObject("""{"code":0}"""), JSONObject("""{"code":0,"data":{}}"""),
        JSONObject("""{"code":0,"data":{"result":null}}"""),
        JSONObject("""{"code":0,"data":{"result":{}}}"""),
    )
    for (response in invalid) {
      val protocol = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else response })
      assertThrows(PlaybackProviderException::class.java) { protocol.platform.searchVideos("video") }
    }
    val empty = Protocol(json = { url -> if (URI(url).path == "/x/web-interface/nav") nav() else searchResults(0) })
    assertEquals(VideoPage(emptyList()), empty.platform.searchVideos("video"))
  }

  @Test fun relatedRequiresSuccessfulStatusAndAnArrayButALegalEmptyArrayIsValid() {
    val invalid = listOf(
        JSONObject(), JSONObject("""{"code":0}"""), JSONObject("""{"code":0,"data":{}}"""),
        JSONObject("""{"code":"0","data":[]}"""), JSONObject("""{"code":0.5,"data":[]}"""),
    )
    for (response in invalid) {
      val protocol = Protocol(json = { response })
      assertThrows(PlaybackProviderException::class.java) {
        protocol.platform.loadRelatedVideos(MediaIdentity("bilibili", "BVsample"))
      }
      assertEquals(1, protocol.jsonRequests.size)
    }
    val empty = Protocol(json = { JSONObject().put("code", 0).put("data", JSONArray()) })
    assertTrue(empty.platform.loadRelatedVideos(MediaIdentity("bilibili", "BVsample")).isEmpty())
  }

  @Test fun invalidNavStatusStopsEveryWbiConsumerBeforeItsDownstreamRequest() {
    val invalidCodes = listOf<Any>(JSONObject.NULL, "0", "-101", true, JSONObject(), JSONArray(),
        0.5, -101.5, 4_294_967_296L)
    val missing = nav().also { it.remove("code") }
    val malformed = listOf(missing) + invalidCodes.map { nav().put("code", it) }
    val rejected = listOf(-352, 1, -400).map { nav().put("code", it).put("message", "untrusted fixture text") }
    for (response in malformed + rejected) {
      for (consumer in wbiConsumers) {
        val protocol = Protocol(json = { url ->
          assertEquals("/x/web-interface/nav", URI(url).path)
          response
        })
        val failure = assertThrows(PlaybackProviderException::class.java) { consumer(protocol) }
        assertEquals(if (response in malformed) "Bilibili returned an invalid response status"
            else "Bilibili returned an unsuccessful navigation status", failure.message)
        assertEquals(listOf("/x/web-interface/nav"), protocol.jsonRequests.map { URI(it.url).path })
      }
    }
  }

  @Test fun everyWbiConsumerAcceptsOnlySuccessfulOrAnonymousNavStatus() {
    for (code in listOf<Number>(0, 0L, 0.0, -101, -101L, -101.0)) {
      for (consumer in wbiConsumers) {
        val protocol = Protocol(json = { url -> when (URI(url).path) {
          "/x/web-interface/nav" -> nav().put("code", code)
          BilibiliPlaybackProvider.VIDEO_SEARCH_ENDPOINT_PATH -> searchResults(0)
          "/x/space/wbi/arc/search" -> JSONObject().put("code", 0).put("data", JSONObject()
              .put("list", JSONObject().put("vlist", JSONArray())))
          "/x/player/wbi/playurl" -> dash()
          else -> error("Unexpected fixture request")
        } })
        consumer(protocol)
        assertEquals(2, protocol.jsonRequests.size)
        assertEquals("/x/web-interface/nav", URI(protocol.jsonRequests.first().url).path)
      }
    }
  }

  @Test fun searchAndRelatedRejectNonObjectRowsEvenAfterAValidPrefix() {
    for (row in listOf<Any>(JSONObject.NULL, false, 7, "blocked", JSONArray())) {
      for (validPrefix in listOf(false, true)) {
        val rows = JSONArray().also { if (validPrefix) it.put(videoItem("BVrelated")) }.put(row)
        val search = Protocol(json = { url ->
          if (URI(url).path == "/x/web-interface/nav") nav()
          else JSONObject().put("code", 0).put("data", JSONObject().put("result", rows))
        })
        val searchFailure = assertThrows(PlaybackProviderException::class.java) {
          search.platform.searchVideos("video")
        }
        assertEquals("Bilibili returned invalid search results", searchFailure.message)
        assertEquals(2, search.jsonRequests.size)
        val related = Protocol(json = { JSONObject().put("code", 0).put("data", rows) })
        val relatedFailure = assertThrows(PlaybackProviderException::class.java) {
          related.platform.loadRelatedVideos(MediaIdentity("bilibili", "BVsample"))
        }
        assertEquals("Bilibili returned invalid related videos", relatedFailure.message)
        assertEquals(1, related.jsonRequests.size)
      }
    }
  }

  @Test fun objectRowsStillAllowExistingSemanticFilteringAndCurrentVideoOnlyRelatedResults() {
    val search = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else JSONObject().put("code", 0).put("data", JSONObject().put("result", JSONArray()
          .put(JSONObject().put("type", "unsupported"))))
    })
    assertEquals(VideoPage(emptyList()), search.platform.searchVideos("video"))
    val related = Protocol(json = { JSONObject().put("code", 0).put("data", JSONArray()
        .put(videoItem("BVsample")).put(JSONObject().put("type", "unsupported"))) })
    assertTrue(related.platform.loadRelatedVideos(MediaIdentity("bilibili", "BVsample")).isEmpty())
    val uploads = Protocol(json = { url ->
      if (URI(url).path == "/x/web-interface/nav") nav()
      else JSONObject().put("code", 0).put("data", JSONObject().put("list", JSONObject().put("vlist",
          JSONArray().put(videoItem("BVlesson").put("is_lesson_video", 1))
              .put(videoItem("BVredirect").put("jump_url", "https://example.invalid/media")))))
    })
    assertEquals(VideoPage(emptyList()),
        uploads.platform.creatorProfiles.loadUploads(CreatorIdentity("bilibili", "45")))
  }

  @Test fun strictDanmakuFailureRemainsFailedUntilBackoffThenPublishesAValidWindow() {
    var nowMs = 0L
    var calls = 0
    val protocol = Protocol(binary = {
      if (++calls == 1) event(1, 0) + byteArrayOf(0x0a, 0x01) else event(2, 0)
    })
    val stream = DanmakuStreamSource(
        source = protocol.platform.danmakuSource(MediaIdentity("bilibili", "BVsample", "202")),
        executor = java.util.concurrent.Executor { it.run() },
        monotonicTimeMs = { nowMs },
        measure = { _, _ -> error("Loading does not require Android measurement") },
    )
    try {
      stream.ensureWindowLoaded(0)
      assertEquals(1, calls)
      assertTrue(stream.debugSummary().contains("windows 0"))
      assertTrue(stream.debugSummary().contains("failed 1"))
      assertTrue(stream.debugSummary().contains("retryable 1"))
      assertTrue(stream.eventsInBucket(0).isEmpty())
      assertEquals(0L, stream.publicationRevision)
      nowMs = 999L
      repeat(20) { stream.ensureWindowLoaded(0) }
      assertEquals(1, calls)
      nowMs = 1_000L
      stream.ensureWindowLoaded(0)
      assertEquals(2, calls)
      assertEquals(listOf("2"), stream.eventsInBucket(0).map { it.id })
      assertEquals(1L, stream.publicationRevision)
      assertTrue(stream.debugSummary().contains("windows 1"))
      assertTrue(stream.debugSummary().contains("failed 0"))
      assertTrue(stream.debugSummary().contains("retryable 0"))
      repeat(20) { stream.ensureWindowLoaded(0) }
      assertEquals(2, calls)
      assertTrue(protocol.jsonRequests.isEmpty())
      assertEquals(listOf("1", "1"), protocol.binaryRequests.map { params(it.url)["segment_index"] })
    } finally {
      stream.close()
    }
  }

  private val wbiConsumers: List<(Protocol) -> Unit> = listOf(
      { it.platform.searchVideos("video"); Unit },
      { it.platform.creatorProfiles.loadUploads(CreatorIdentity("bilibili", "45")); Unit },
      { it.platform.resolvePlaybackSource(MediaIdentity("bilibili", "BVsample", "202")); Unit },
  )

  private data class Request(val url: String, val headers: Map<String, String>)

  private class Protocol(
      json: (String) -> JSONObject = { error("Unexpected JSON fixture request: $it") },
      binary: (String) -> ByteArray = { error("Unexpected binary fixture request: $it") },
  ) {
    val jsonRequests = CopyOnWriteArrayList<Request>()
    val binaryRequests = CopyOnWriteArrayList<Request>()
    val provider = BilibiliPlaybackProvider(
        clockSeconds = { 100L },
        jsonTransport = { url, headers -> jsonRequests.add(Request(url, headers)); json(url) },
        binaryTransport = { url, headers -> binaryRequests.add(Request(url, headers)); binary(url) },
    )
    val platform = BilibiliVideoPlatform(provider)
  }

  private fun card(platform: String, video: String, part: String? = null) =
      Recommendation(video, video, "Creator", null, null, null, null, "asset:///sample.mp4",
          platformId = platform, partId = part)

  private fun videoItem(id: String) = JSONObject().put("bvid", id).put("title", id)
      .put("owner", JSONObject().put("mid", 45).put("name", "River"))

  private fun feed(count: Int, offset: Int) = JSONObject().put("code", 0).put("data", JSONObject().put("item",
      JSONArray().also { list -> repeat(count) { list.put(videoItem("BV${offset + it}")) } }))

  private fun searchResults(count: Int) = JSONObject().put("code", 0).put("data", JSONObject().put("result",
      JSONArray().also { list -> repeat(count) { list.put(videoItem("BVsearch$it").put("mid", 45)) } }))

  private fun view(videoId: String, cid: Long) = JSONObject().put("code", 0).put("data",
      JSONObject().put("bvid", videoId).put("cid", cid))

  private fun nav() = JSONObject("""{"code":-101,"data":{"wbi_img":{
    "img_url":"https://i0.hdslb.com/bfs/wbi/abcdefghijklmnopqrstuvwxyz012345.jpg",
    "sub_url":"https://i0.hdslb.com/bfs/wbi/ABCDEFGHIJKLMNOPQRSTUVWXYZ678901.png"}}}""")

  private fun dash() = JSONObject("""{"code":0,"data":{"dash":{"video":[
    {"codecs":"hev1","id":80,"height":2160,"base_url":"https://cdn.invalid/hevc"},
    {"codecs":"avc1.64001F","id":80,"height":1080,"base_url":"https://cdn.invalid/video-1080"},
    {"codecs":"avc1.64001F","id":64,"height":720,"base_url":"https://cdn.invalid/video-720"},
    {"codecs":"avc1.64001F","id":32,"height":480,"base_url":"https://cdn.invalid/video-480"},
    {"codecs":"avc1.64001F","id":16,"height":360,"base_url":"https://cdn.invalid/video-360"}],
    "audio":[{"codecs":"opus","base_url":"https://cdn.invalid/opus"},
      {"codecs":"mp4a.40.2","baseUrl":"https://cdn.invalid/audio"}]}}}""")

  private fun event(id: Long, timeMs: Long): ByteArray = protoBytes(1,
      protoVarint(1, id) + protoVarint(2, timeMs) + protoVarint(3, 1) + protoVarint(4, 25) +
          protoString(7, "fixture-$id"))

  private fun params(url: String): Map<String, String> = URI(url).rawQuery.split('&').associate { pair ->
    val parts = pair.split('=', limit = 2)
    URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts.getOrElse(1) { "" }, "UTF-8")
  }

  private fun assertWbi(url: String, expected: Map<String, String>) {
    val parameters = params(url)
    assertEquals(expected + ("wts" to "100"), parameters - "w_rid")
    val signedText = URI(url).rawQuery.substringBefore("&w_rid=")
    assertEquals(signedText.split('&').sorted(), signedText.split('&'))
    val expectedDigest = MessageDigest.getInstance("MD5")
        .digest((signedText + "OPscVixApSk56dND1LfRBjKt32oHmGJn").toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    assertEquals(expectedDigest, parameters["w_rid"])
  }
}
