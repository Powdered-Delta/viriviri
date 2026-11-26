package com.m0e_n00b.viriviri

import android.content.Context
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal data class WatchRecord(
    val video: Recommendation,
    val positionMs: Long,
    val watchedAt: Long,
    val completed: Boolean,
    val cloudKey: String? = null,
) {
  val resumeMs get() = if (completed) 0L else positionMs
}

internal data class MergedWatchRecord(val local: WatchRecord?, val cloud: WatchRecord?) {
  val resume: WatchRecord get() = if (local != null && (cloud == null || local.watchedAt > cloud.watchedAt)) local
      else requireNotNull(cloud)
}

internal fun mergeWatchHistory(local: List<WatchRecord>, cloud: List<WatchRecord>): List<MergedWatchRecord> {
  val unmatched = cloud.toMutableList()
  val merged = local.map { record ->
    val index = unmatched.indexOfFirst { sameWatchPart(record.video, it.video) }
    MergedWatchRecord(record, if (index >= 0) unmatched.removeAt(index) else null)
  }
  return (merged + unmatched.map { MergedWatchRecord(null, it) }).sortedByDescending { it.resume.watchedAt }
}

internal data class WatchCursor(val max: Long, val viewAt: Long)
internal data class WatchPage(val records: List<WatchRecord>, val next: WatchCursor?)

private const val LOCAL_WATCH_HISTORY_LIMIT = 200

private fun sameLocalWatchEntry(first: Recommendation, second: Recommendation): Boolean =
    if (first.platformId == BILIBILI_PLATFORM_ID && second.platformId == BILIBILI_PLATFORM_ID) {
      first.identity.videoIdentity() == second.identity.videoIdentity()
    } else {
      sameWatchPart(first, second)
    }

internal fun upsertLocalWatchRecord(record: WatchRecord, records: List<WatchRecord>): List<WatchRecord> =
    (listOf(record) + records.filterNot { sameLocalWatchEntry(it.video, record.video) })
        .take(LOCAL_WATCH_HISTORY_LIMIT)

internal fun compactLocalWatchHistory(records: List<WatchRecord>): List<WatchRecord> {
  val seenUploads = mutableSetOf<MediaIdentity>()
  return records.sortedByDescending { it.watchedAt }.filter { record ->
    record.video.platformId != BILIBILI_PLATFORM_ID || seenUploads.add(record.video.identity.videoIdentity())
  }
}

internal class LocalWatchHistory(
    context: Context,
    scope: CoroutineScope,
    private val player: Player,
) {
  private val prefs = context.getSharedPreferences("watch_history", Context.MODE_PRIVATE)
  private val mutableRecords = MutableStateFlow(read())
  val records = mutableRecords.asStateFlow()
  private var video: Recommendation? = null
  private var watched = false
  private var suppressCurrentRecording = false
  private var completed = false

  init {
    player.addListener(object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying && video != null) {
          watched = true
          completed = false
        }
        save()
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED && watched) {
          completed = true
          save()
        }
      }
    })
    scope.launch {
      while (true) {
        delay(5_000)
        if (player.isPlaying && video != null) {
          watched = true
          save()
        }
      }
    }
  }

  fun bind(next: Recommendation?) {
    video = next
    if (next != null) suppressCurrentRecording = false
    watched = false
    completed = false
  }

  fun save() {
    val current = video ?: return
    if (!watched || suppressCurrentRecording) return
    val duration = player.duration.takeIf { it > 0 }?.div(1_000)?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
    val position = player.currentPosition.coerceAtLeast(0L)
    val existing = mutableRecords.value.firstOrNull()
    if (existing != null && existing.video.identity == current.identity && existing.video.partNumber == current.partNumber &&
        existing.positionMs == position && existing.completed == completed) return
    val record = WatchRecord(current.copy(durationSeconds = duration ?: current.durationSeconds), position,
        System.currentTimeMillis(), completed)
    persist(upsertLocalWatchRecord(record, records.value))
  }

  fun flush() {
    save()
    editRecords(records.value).commit()
  }

  fun delete(record: WatchRecord) {
    if (video?.let { sameLocalWatchEntry(it, record.video) } == true) {
      watched = false
      suppressCurrentRecording = true
    }
    persist(records.value.filterNot { sameLocalWatchEntry(it.video, record.video) })
  }

  fun clear(platformId: String) {
    if (video?.platformId == platformId) {
      watched = false
      suppressCurrentRecording = true
    }
    persist(records.value.filterNot { it.video.platformId == platformId })
  }

  private fun persist(updated: List<WatchRecord>) {
    mutableRecords.value = updated
    editRecords(updated).apply()
  }

  private fun editRecords(records: List<WatchRecord>) =
      prefs.edit().putString("records", JSONArray(records.map(::encodeWatchRecord)).toString())

  private fun read(): List<WatchRecord> {
    val array = runCatching { JSONArray(prefs.getString("records", "[]").orEmpty()) }.getOrNull() ?: return emptyList()
    val decoded = (0 until array.length()).mapNotNull { index ->
      runCatching { decodeWatchRecord(array.getJSONObject(index)) }.getOrNull()
    }
    val compacted = compactLocalWatchHistory(decoded)
    if (decoded.size == array.length() && compacted.size < decoded.size) editRecords(compacted).apply()
    return compacted
  }
}

internal fun sameWatchPart(first: Recommendation, second: Recommendation): Boolean {
  if (first.identity == second.identity) return true
  return first.identity.videoIdentity() == second.identity.videoIdentity() &&
      (first.partId == null || second.partId == null) &&
      (first.partNumber ?: 1) == (second.partNumber ?: 1)
}

internal fun encodeWatchRecord(record: WatchRecord): JSONObject = JSONObject().apply {
  val video = record.video
  put("platform", video.platformId)
  put("video", video.videoId)
  put("title", video.title)
  put("author", video.authorName)
  put("cover", video.coverUrl)
  put("duration", video.durationSeconds)
  put("url", video.videoUrl)
  put("part", video.partId)
  put("page", video.partNumber)
  put("partTitle", video.partTitle)
  put("creator", video.creatorId)
  put("authorUid", video.authorUid)
  put("position", record.positionMs)
  put("watchedAt", record.watchedAt)
  put("completed", record.completed)
}

internal fun decodeWatchRecord(json: JSONObject): WatchRecord {
  val part = json.profileText("part")
  val video = Recommendation(
      videoId = json.getString("video"), title = json.getString("title"), authorName = json.optString("author"),
      coverUrl = json.profileText("cover"), durationSeconds = json.optInt("duration").takeIf { it > 0 },
      viewCount = null, displayLabel = null, videoUrl = json.optString("url"),
      platformId = json.getString("platform"), partId = part, contentId = part?.toLongOrNull(),
      creatorId = json.profileText("creator"), authorUid = json.optLong("authorUid").takeIf { it > 0 },
      partNumber = json.optInt("page").takeIf { it > 0 }, partTitle = json.profileText("partTitle"),
  )
  return WatchRecord(video, json.getLong("position"), json.getLong("watchedAt"), json.optBoolean("completed"))
}

internal fun parseCloudWatchPage(data: JSONObject, cursor: WatchCursor?): WatchPage {
  val list = data.optJSONArray("list")
  val records = (0 until (list?.length() ?: 0)).mapNotNull { index ->
    val item = list?.optJSONObject(index) ?: return@mapNotNull null
    val history = item.optJSONObject("history") ?: return@mapNotNull null
    if (history.optString("business") != "archive") return@mapNotNull null
    val bvid = history.profileText("bvid") ?: return@mapNotNull null
    val cid = history.optLong("cid").takeIf { it > 0 }
    val page = history.optInt("page").takeIf { it > 0 }
    val video = Recommendation(
        videoId = bvid, title = item.optString("title"), authorName = item.optString("author_name"),
        coverUrl = item.profileText("cover"), durationSeconds = item.optInt("duration").takeIf { it > 0 },
        viewCount = null, displayLabel = null, videoUrl = "https://www.bilibili.com/video/$bvid",
        creatorId = item.optLong("author_mid").takeIf { it > 0 }?.toString(),
        authorUid = item.optLong("author_mid").takeIf { it > 0 },
        partId = cid?.toString(), contentId = cid, partNumber = page, partTitle = item.profileText("show_title"),
    )
    val progress = item.optLong("progress")
    WatchRecord(video, progress.coerceAtLeast(0L) * 1000, item.optLong("view_at") * 1000, progress == -1L,
        item.optLong("kid").takeIf { it > 0 }?.let { "archive_" + it })
  }
  val next = data.optJSONObject("cursor")?.let { WatchCursor(it.optLong("max"), it.optLong("view_at")) }
      ?.takeIf { it != cursor && it.max > 0 && it.viewAt > 0 && (list?.length() ?: 0) > 0 }
  return WatchPage(records, next)
}
