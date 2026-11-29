package com.m0e_n00b.viriviri

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryTest {
  @Test fun currentPlaybackRecordsAndResumesLocallyWithoutAnAccountGate() {
    val path = "src/main/java/com/m0e_n00b/viriviri/ViriViriAppState.kt"
    val source = listOf(File(path), File("app/$path")).first { it.isFile }.readText()
    val playback = source.substringAfter("private fun startPlaybackResolution(")
        .substringBefore("private fun providerError(")
    val resume = playback.substringAfter("val targetPosition =").substringBefore("localWatchHistory.bind(null)")

    assertTrue(resume.contains("!preferences.resume -> 0L"))
    assertTrue(resume.contains("localWatchHistory.records"))
    assertTrue(playback.lineSequence().any { it.trim() == "localWatchHistory.bind(recommendation)" })
    assertFalse(playback.contains("guestMode"))
  }

  @Test fun cloudHistoryNeverUsesTheSavedInteractionAccountInIncognito() {
    val signedIn = AccountUiState(account = BilibiliAccount(42, "Test", vip = false), hasSession = true,
        savedInteractionUid = 42)
    val incognito = signedIn.copy(account = null, guestMode = true)

    assertEquals(42L, signedIn.cloudHistoryUid)
    assertNull(AccountUiState().cloudHistoryUid)
    assertEquals(42L, incognito.interactionUid)
    assertNull(incognito.cloudHistoryUid)
    assertNull(signedIn.copy(guestMode = true).cloudHistoryUid)
  }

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

  @Test fun legacyLocalHistoryKeepsTheNewestPartAndItsResumePosition() {
    val first = Recommendation("BVtest", "Multipart", "Author", null, 60, null, null, "",
        partId = "10", partNumber = 1)
    val older = WatchRecord(first, 58_000L, 400, true)
    val latest = WatchRecord(first.copy(partId = "20", partNumber = 2, partTitle = "Second"), 7_000L, 900, false)
    val unrelated = WatchRecord(first.copy(videoId = "BVother"), 25_000L, 600, false)

    val records = compactLocalWatchHistory(listOf(older, unrelated, latest))

    assertEquals(listOf(latest, unrelated), records)
    assertEquals(MediaIdentity("bilibili", "BVtest", "20"), records.first().video.identity)
    assertEquals(7_000L, records.first().resumeMs)
    assertFalse(sameWatchPart(records.first().video, older.video))
  }

  @Test fun newlyWatchedPartReplacesThePreviousPartEvenWithTheSamePlaybackPosition() {
    val first = Recommendation("BVtest", "Multipart", "Author", null, 60, null, null, "",
        partId = "10", partNumber = 1)
    val older = WatchRecord(first, 1_000L, 900, false)
    val latest = WatchRecord(first.copy(partId = "20", partNumber = 2), 1_000L, 900, false)
    val otherPlatform = older.copy(video = first.copy(platformId = "fake"))

    assertEquals(listOf(latest, otherPlatform), upsertLocalWatchRecord(latest, listOf(older, otherPlatform)))
  }

  @Test fun localHistoryKeepsOtherPlatformsPartSpecific() {
    val first = Recommendation("BVtest", "Video", "Author", null, 60, null, null,
        "asset:///demo.mp4", platformId = "fake", partId = "episode-1", partNumber = 1)
    val partOne = WatchRecord(first, 21_000L, 600, false)
    val partTwo = WatchRecord(first.copy(partId = "episode-2", partNumber = 2), 30_000L, 900, false)
    val otherPlatform = partOne.copy(video = first.copy(platformId = "bilibili"))

    val expected = listOf(partTwo, partOne, otherPlatform)
    assertEquals(expected, compactLocalWatchHistory(listOf(partOne, otherPlatform, partTwo)))
    assertEquals(expected, upsertLocalWatchRecord(partTwo, listOf(partOne, otherPlatform)))
  }

  @Test fun localRoundTripRetainsVideoIdentityAndProgress() {
    val video = Recommendation("test", "Video", "Author", null, 60, null, null,
        "asset:///demo.mp4", platformId = "fake", partId = "episode-2", partNumber = 2, creatorId = "author")
    val record = WatchRecord(video, 11_024, 120_000, false)
    assertEquals(record, decodeWatchRecord(JSONObject(encodeWatchRecord(record).toString())))
  }
}
