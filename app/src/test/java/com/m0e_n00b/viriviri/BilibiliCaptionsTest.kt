package com.m0e_n00b.viriviri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliCaptionsTest {
  @Test fun signedCatalogUsesRequestedPartAndOnlySendsTheSessionToTheCatalog() {
    val cdn = "https://aisubtitle.hdslb.com/en.json?auth_key=test-key"
    val requests = mutableListOf<String>()
    val provider = BilibiliPlaybackProvider(clockSeconds = { 100 }, jsonTransport = { url, headers ->
      requests += url
      when {
        url == BILIBILI_NAV_URL -> {
          assertFalse("Cookie" in headers)
          publicNav()
        }
        url.startsWith(CATALOG) -> {
          assertTrue("bvid=BV123" in url && "cid=200" in url && "w_rid=" in url)
          assertEquals("SESSDATA=test-session", headers["Cookie"])
          JSONObject("""{"code":0,"data":{"subtitle":{"subtitles":[
            {"subtitle_url":"//aisubtitle.hdslb.com/zh.json","lan_doc":"Chinese"},
            {"subtitle_url":"http://aisubtitle.hdslb.com/en.json?auth_key=test-key","lan_doc":"English"}
          ]}}}""")
        }
        url == cdn -> {
          assertFalse("Cookie" in headers)
          JSONObject("""{"body":[{"from":1,"to":2,"content":"hello"}]}""")
        }
        else -> error("Unexpected request $url")
      }
    }).apply { sessionCookieHeader = { error("Caption requests must not consult the browsing cookie") } }
    val tracks = provider.loadCaptionTracks("BV123", 200, signedSession())
    assertEquals(listOf("Chinese", "English"), tracks.map { it.label })
    assertEquals(2, requests.size)
    assertEquals("hello", tracks[1].load().textAt(1_500))
    assertEquals(cdn, requests.last())
  }

  @Test fun anonymousCatalogAndFirstPartResolutionNeverUseTheBrowsingCookie() {
    val requests = mutableListOf<String>()
    val provider = BilibiliPlaybackProvider(clockSeconds = { 100 }, jsonTransport = { url, headers ->
      assertFalse("Cookie" in headers)
      requests += url
      when {
        url == "https://api.bilibili.com/x/web-interface/view?bvid=BV123" ->
          JSONObject("""{"code":0,"data":{"bvid":"BV123","cid":300}}""")
        url == BILIBILI_NAV_URL -> publicNav()
        url.startsWith(CATALOG) -> {
          assertTrue("cid=300" in url)
          JSONObject("""{"code":0,"data":{"subtitle":{"subtitles":[
            {"subtitle_url":"//aisubtitle.hdslb.com/public.json","lan":"en"}
          ]}}}""")
        }
        else -> error("Unexpected request $url")
      }
    }).apply { sessionCookieHeader = { error("Caption requests must not consult the browsing cookie") } }
    assertEquals(listOf("en"), provider.loadCaptionTracks("BV123", null).map { it.label })
    assertEquals(3, requests.size)
  }

  @Test fun catalogDistinguishesLoginRequirementFromRiskAndSuccessfulEmptyResults() {
    var response = JSONObject("""{"code":-101}""")
    val provider = BilibiliPlaybackProvider(clockSeconds = { 100 }, jsonTransport = { url, _ ->
      if (url == BILIBILI_NAV_URL) publicNav() else response
    })
    assertThrows(CaptionSignInRequired::class.java) { provider.loadCaptionTracks("BV123", 200) }
    assertThrows(CaptionSignInRequired::class.java) { provider.loadCaptionTracks("BV123", 200, signedSession()) }
    response = JSONObject("""{"code":-412}""")
    assertThrows(PlaybackProviderException::class.java) { provider.loadCaptionTracks("BV123", 200) }
    response = JSONObject("""{"code":0,"data":{"subtitle":{"subtitles":[]}}}""")
    assertTrue(provider.loadCaptionTracks("BV123", 200).isEmpty())
    assertTrue(provider.loadCaptionTracks("BV123", 200, signedSession()).isEmpty())
  }

  @Test fun signedCatalogDoesNotSendTheRequestIfTheAccountChangesDuringAnonymousPreflight() {
    var current = true
    val provider = BilibiliPlaybackProvider(jsonTransport = { url, _ ->
      check(url == BILIBILI_NAV_URL) { "Stale credentials must not reach the catalog" }
      current = false
      publicNav()
    })
    assertThrows(EngagementFailure::class.java) {
      provider.loadCaptionTracks("BV123", 200, signedSession { current })
    }
  }

  @Test fun signedCatalogDoesNotSilentlyDowngradeToAnonymousWhenCredentialsAreMissing() {
    val provider = BilibiliPlaybackProvider(jsonTransport = { url, _ ->
      check(url == BILIBILI_NAV_URL) { "No metadata request without valid scoped credentials" }
      publicNav()
    })
    val expired = EngagementSession(42, 1, BilibiliCookies()) { true }
    assertThrows(CaptionSignInRequired::class.java) { provider.loadCaptionTracks("BV123", 200, expired) }
  }

  @Test fun subtitleTimingSupportsSeekOverlapAndExactEndBoundaries() {
    val timeline = parseBilibiliCaptionTimeline(JSONObject("""{"body":[
      {"from":2,"to":3,"content":"second"},
      {"from":1,"to":2.5,"content":"first"},
      {"from":6,"to":5,"content":"invalid"}
    ]}"""))
    assertEquals("", timeline.textAt(999))
    assertEquals("first\nsecond", timeline.textAt(2_000))
    assertEquals("second", timeline.textAt(2_500))
    assertEquals("", timeline.textAt(3_000))
    assertEquals("first", timeline.textAt(1_100))
    assertNull(parseBilibiliCaptionUrl("https://hdslb.com.example.org/subtitle.json"))
  }

  private fun signedSession(current: () -> Boolean = { true }) =
      EngagementSession(42, 1, BilibiliCookies().apply {
        accept(BILIBILI_NAV_URL, listOf("SESSDATA=test-session; Domain=.bilibili.com; Path=/; Secure"))
      }, current)

  private fun publicNav() = JSONObject("""{"code":-101,"data":{"wbi_img":{
    "img_url":"https://i0.hdslb.com/bfs/wbi/abcdefghijklmnopqrstuvwxyz012345.jpg",
    "sub_url":"https://i0.hdslb.com/bfs/wbi/ABCDEFGHIJKLMNOPQRSTUVWXYZ678901.png"}}}""")

  private companion object {
    const val CATALOG = "https://api.bilibili.com/x/player/wbi/v2?"
  }
}
