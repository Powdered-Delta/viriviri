package com.m0e_n00b.viriviri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryTest {
  @Test fun cloudRecordsKeepPartProgressAndSkipUnsupportedTypes() {
    val body = JSONObject("""{
      "cursor":{"max":123,"view_at":200},
      "list":[
        {"title":"Multipart","history":{"business":"archive","bvid":"BVtest","cid":42,"page":2},
          "progress":24,"view_at":200,"duration":60},
        {"title":"Finished","history":{"business":"archive","bvid":"BVdone"},"progress":-1},
        {"title":"Live","history":{"business":"live","bvid":"BVlive"}}
      ]
    }""")
    val page = parseCloudWatchPage(body, null)
    assertEquals(WatchCursor(123, 200), page.next)
    assertEquals(2, page.records.size)
    val record = page.records.first()
    assertEquals(MediaIdentity("bilibili", "BVtest", "42"), record.video.identity)
    assertEquals(2, record.video.partNumber)
    assertEquals(24_000L, record.resumeMs)
    assertEquals(0L, page.records.last().resumeMs)
    assertTrue(page.records.last().completed)
    assertNull(parseCloudWatchPage(body, page.next).next)
  }

  @Test fun mixedHistoryKeepsNewestPositionAndBothSourcesWithoutMergingOtherParts() {
    val first = Recommendation("BVtest", "Video", "Author", null, 60, null, null, "", partNumber = 1)
    val local = WatchRecord(first, 14_000L, 300, false)
    val cloud = WatchRecord(first.copy(partId = "10"), 9_000L, 100, false, "archive_2")
    val secondPart = WatchRecord(first.copy(partId = "20", partNumber = 2), 5_000L, 200, false, "archive_3")
    val results = mergeWatchHistory(listOf(local), listOf(secondPart, cloud))
    assertEquals(listOf(local, secondPart), results.map { it.resume })
    assertEquals(cloud, results.first().cloud)
    assertEquals(local, results.first().local)
    assertNull(results.last().local)
  }

  @Test fun localRoundTripRetainsVideoIdentityAndProgress() {
    val video = Recommendation("test", "Video", "Author", null, 60, null, null,
        "asset:///demo.mp4", platformId = "fake", partId = "episode-2", partNumber = 2, creatorId = "author")
    val record = WatchRecord(video, 11_024, 120_000, false)
    assertEquals(record, decodeWatchRecord(JSONObject(encodeWatchRecord(record).toString())))
  }
}
