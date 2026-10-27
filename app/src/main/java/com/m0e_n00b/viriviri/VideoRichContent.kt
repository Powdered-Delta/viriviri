package com.m0e_n00b.viriviri

import org.json.JSONObject

internal data class CommentEmote(val token: String, val url: String)
internal data class CommentPicture(val url: String, val width: Int?, val height: Int?)
internal data class TextPlaybackTarget(val videoId: String, val contentId: Long?, val request: Long)
internal data class VideoTimeLink(val start: Int, val end: Int, val seconds: Long)

internal fun parseCommentEmotes(content: JSONObject): List<CommentEmote> {
  val raw = content.optJSONObject("emote") ?: return emptyList()
  return raw.keys().asSequence().take(48).mapNotNull { token ->
    val url = normalizedThumbnailUrl(raw.optJSONObject(token)?.opt("url") as? String)
    if (token.isBlank() || token.length > 100 || url == null) null else CommentEmote(token, url)
  }.toList()
}

internal fun parseCommentPictures(content: JSONObject): List<CommentPicture> {
  val raw = content.optJSONArray("pictures") ?: return emptyList()
  return (0 until minOf(raw.length(), 9)).mapNotNull { index ->
    val picture = raw.optJSONObject(index) ?: return@mapNotNull null
    val url = normalizedThumbnailUrl(picture.opt("img_src") as? String) ?: return@mapNotNull null
    CommentPicture(url, picture.exactNonNegative("img_width")?.takeIf { it in 1..100000 }?.toInt(),
        picture.exactNonNegative("img_height")?.takeIf { it in 1..100000 }?.toInt())
  }
}

private val timePattern = Regex("(?<![A-Za-z0-9_:/])(?:[0-9]{1,3}:)?[0-9]{1,3}:[0-9]{2}(?![A-Za-z0-9_:])")

/** URL fragments and malformed/out-of-range components must remain ordinary text. */
internal fun videoTimeLinks(text: String): List<VideoTimeLink> = timePattern.findAll(text).mapNotNull { match ->
  val prefix = text.substring(maxOf(0, match.range.first - 256), match.range.first).substringAfterLast(' ').substringAfterLast('\n')
  if (prefix.contains("://") || prefix.contains("www.")) return@mapNotNull null
  val fields = match.value.split(':').map { it.toLong() }
  if (fields.last() > 59 || (fields.size == 3 && fields[1] > 59)) return@mapNotNull null
  val seconds = if (fields.size == 3) fields[0] * 3600 + fields[1] * 60 + fields[2] else fields[0] * 60 + fields[1]
  VideoTimeLink(match.range.first, match.range.last + 1, seconds)
}.take(200).toList()
