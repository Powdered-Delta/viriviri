package com.m0e_n00b.viriviri

import org.json.JSONObject

/** Bilibili-only view/UGC parsing. Common context models never inspect JSON or assemble host URLs. */
internal fun parseVideoContext(data: JSONObject): VideoContextDetails {
  val videoId = data.optString("bvid")
  val pages = data.optJSONArray("pages")
  val parts = buildList {
    if (videoId.isNotBlank() && pages != null) for (i in 0 until pages.length()) {
      val page = pages.optJSONObject(i) ?: continue
      val cid = page.optLong("cid").takeIf { it > 0 } ?: continue
      val number = page.optInt("page", i + 1).coerceAtLeast(1)
      add(VideoPart(
          identity = MediaIdentity(BILIBILI_PLATFORM_ID, videoId, cid.toString()),
          number = number,
          title = page.optString("part").ifBlank { "P${i + 1}" },
          durationSeconds = page.optInt("duration").takeIf { it > 0 },
          videoUrl = bilibiliVideoPageUrl(videoId, number),
          contentId = cid,
      ))
    }
  }.distinctBy { it.identity }
  val season = data.optJSONObject("ugc_season")
  val rawSections = season?.optJSONArray("sections")
  val sections = buildList {
    if (rawSections != null) for (i in 0 until rawSections.length()) {
      val section = rawSections.optJSONObject(i) ?: continue
      val episodes = section.optJSONArray("episodes") ?: continue
      val videos = buildList {
        for (j in 0 until episodes.length()) {
          val episode = episodes.optJSONObject(j) ?: continue
          val arc = episode.optJSONObject("arc") ?: episode
          val bvid = episode.optString("bvid").ifBlank { arc.optString("bvid") }
          if (bvid.isBlank()) continue
          val owner = arc.optJSONObject("owner") ?: arc.optJSONObject("author") ?: data.optJSONObject("owner")
          val stat = arc.optJSONObject("stat")
          val cid = episode.optLong("cid").takeIf { it > 0 }
          val uid = owner?.optLong("mid")?.takeIf { it > 0 }
          add(Recommendation(videoId = bvid,
              title = episode.optString("title").ifBlank { arc.optString("title", bvid) },
              authorName = owner?.optString("name").orEmpty(),
              authorUid = uid,
              creatorId = uid?.toString(),
              authorAvatarUrl = owner?.profileText("face"),
              coverUrl = arc.optString("pic").ifBlank { episode.optString("pic") }
                  .ifBlank { if (bvid == videoId) data.optString("pic") else "" }
                  .takeIf { it.isNotBlank() },
              durationSeconds = arc.optInt("duration").takeIf { it > 0 },
              viewCount = stat?.optLong("view", -1L)?.takeIf { it >= 0 },
              danmakuCount = stat?.optLong("danmaku", -1L)?.takeIf { it >= 0 },
              likeCount = stat?.optLong("like", -1L)?.takeIf { it >= 0 },
              favoriteCount = stat?.optLong("favorite", -1L)?.takeIf { it >= 0 },
              publishedAtEpochSeconds = arc.optLong("pubdate").takeIf { it > 0 },
              displayLabel = null, videoUrl = bilibiliVideoPageUrl(bvid),
              contentId = cid, partId = cid?.toString(), platformId = BILIBILI_PLATFORM_ID))
        }
      }.distinctBy { it.identity }
      if (videos.isNotEmpty()) add(VideoCollectionSection(section.optString("title"), videos))
    }
  }
  val owner = data.optJSONObject("owner")
  val creator = owner?.optLong("mid")?.takeIf { it > 0 }?.let {
    CreatorProfile(CreatorIdentity(BILIBILI_PLATFORM_ID, it.toString()), owner.profileText("name"),
        owner.profileText("face"))
  }
  return VideoContextDetails(parts, season?.optString("title")?.takeIf { it.isNotBlank() }, sections, creator,
      (data.opt("aid") as? Number)?.let { runCatching { java.math.BigDecimal(it.toString()).longValueExact() }.getOrNull() }?.takeIf { it > 0 },
      // PiliPlus: only reposts have a one-coin cap; absent copyright defaults to original.
      // This runs only after a successful matching-BV view response, not on empty/loading state.
      if (data.exactNonNegative("copyright") == 2L) 1 else 2,
      parseVideoDescription(data),
      data.exactNonNegative("pubdate")?.takeIf { it > 0 && it <= Long.MAX_VALUE / 1000 },
      data.optJSONObject("stat")?.exactNonNegative("view"),
      data.optJSONObject("stat")?.exactNonNegative("danmaku"),
      data.optJSONObject("stat")?.exactNonNegative("like"),
      data.optJSONObject("stat")?.exactNonNegative("coin"),
      data.optJSONObject("stat")?.exactNonNegative("favorite"),
      data.exactNonNegative("copyright")?.takeIf { it in 1..2 }?.toInt())
}

internal fun bilibiliVideoPageUrl(videoId: String, partNumber: Int? = null): String =
    "https://www.bilibili.com/video/$videoId" + (partNumber?.let { "?p=$it" } ?: "")

internal fun JSONObject.exactNonNegative(key: String): Long? = (opt(key) as? Number)?.let {
  runCatching { java.math.BigDecimal(it.toString()).longValueExact() }.getOrNull()?.takeIf { value -> value >= 0 }
}

/** Keep readable source text; shared rendering adds timestamps without changing its meaning. */
private fun parseVideoDescription(data: JSONObject): String {
  val segments = data.optJSONArray("desc_v2")
  val structured = buildString {
    if (segments != null) for (index in 0 until segments.length()) {
      val segment = segments.optJSONObject(index) ?: continue
      val text = segment.opt("raw_text") as? String ?: continue
      if (segment.optInt("type") == 2) append("@")
      append(text)
    }
  }
  return structured.takeIf { it.isNotBlank() } ?: (data.opt("desc") as? String).orEmpty()
}
