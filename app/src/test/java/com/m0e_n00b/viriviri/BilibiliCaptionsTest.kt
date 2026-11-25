package com.m0e_n00b.viriviri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliCaptionsTest {
  @Test fun subtitleCatalogUsesRequestedPartAndLoadsOnlyTheSelectedLanguage() {
    val catalog = "https://api.bilibili.com/x/player/wbi/v2?"
    val cdn = "https://aisubtitle.hdslb.com/en.json"
    val requests = mutableListOf<String>()
    val provider = BilibiliPlaybackProvider(clockSeconds = { 100 }, jsonTransport = { url, headers ->
      requests += url
      when {
        url.endsWith("/nav") -> JSONObject("""{"code":0,"data":{"wbi_img":{
          "img_url":"https://i0.hdslb.com/bfs/wbi/abcdefghijklmnopqrstuvwxyz012345.jpg",
          "sub_url":"https://i0.hdslb.com/bfs/wbi/ABCDEFGHIJKLMNOPQRSTUVWXYZ678901.png"}}}""")
        url.startsWith(catalog) -> {
          assertTrue("cid=200" in url && "w_rid=" in url)
          assertTrue("Cookie" in headers)
          JSONObject("""{"code":0,"data":{"subtitle":{"subtitles":[
            {"subtitle_url":"//aisubtitle.hdslb.com/zh.json","lan_doc":"中文"},
            {"subtitle_url":"http://aisubtitle.hdslb.com/en.json","lan_doc":"English"}
          ]}}}""")
        }
        url == cdn -> {
          assertFalse("Cookie" in headers)
          JSONObject("""{"body":[{"from":1,"to":2,"content":"hello"}]}""")
        }
        else -> error("Unexpected request $url")
      }
    }).apply { sessionCookieHeader = { "test-session" } }
    val tracks = provider.loadCaptionTracks("BV123", 200)
    assertEquals(listOf("中文", "English"), tracks.map { it.label })
    assertEquals(2, requests.size)
    assertEquals("hello", tracks[1].load().textAt(1_500))
    assertEquals(cdn, requests.last())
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
}
