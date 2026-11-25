package com.m0e_n00b.viriviri

import java.net.URI
import kotlin.math.roundToLong
import org.json.JSONObject

internal fun parseBilibiliCaptionUrl(raw: String): String? {
  val url = when {
    raw.startsWith("//") -> "https:$raw"
    raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.substring(7)
    else -> raw
  }
  val uri = runCatching { URI(url) }.getOrNull() ?: return null
  val host = uri.host?.lowercase() ?: return null
  val official = listOf("hdslb.com", "bilibili.com", "bilivideo.com")
      .any { host == it || host.endsWith(".$it") }
  return url.takeIf { official && uri.scheme == "https" && uri.userInfo == null && (uri.port == -1 || uri.port == 443) }
}

internal fun parseBilibiliCaptionTimeline(response: JSONObject): CaptionTimeline {
  val body = response.optJSONArray("body") ?: throw PlaybackProviderException("Bilibili did not return subtitle cues")
  val cues = (0 until body.length()).mapNotNull(body::optJSONObject).mapNotNull { cue ->
    val from = cue.optDouble("from")
    val to = cue.optDouble("to")
    if (!from.isFinite() || !to.isFinite() || from < 0 || to <= from) return@mapNotNull null
    val start = (from * 1000).roundToLong()
    val end = (to * 1000).roundToLong()
    val text = cue.optString("content").trim()
    if (end > start && text.isNotBlank()) TimedCaption(start, end, text) else null
  }
  return CaptionTimeline(cues)
}
