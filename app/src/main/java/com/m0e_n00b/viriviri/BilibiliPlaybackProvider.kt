package com.m0e_n00b.viriviri

import android.net.Uri
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import org.json.JSONArray
import org.json.JSONObject
import com.m0e_n00b.spatialworkbench.core.ContentAccess

data class Recommendation(
    val videoId: String,
    val title: String,
    val authorName: String,
    val coverUrl: String?,
    val durationSeconds: Int?,
    val viewCount: Long?,
    val displayLabel: String?,
    val videoUrl: String,
    val access: ContentAccess = ContentAccess.STANDARD,
    val likeCount: Long? = null,
    val publishedAtEpochSeconds: Long? = null,
    val danmakuCount: Long? = null,
    val favoriteCount: Long? = null,
    val contentId: Long? = null,
    val partNumber: Int? = null,
    val partTitle: String? = null,
    val authorUid: Long? = null,
    val authorAvatarUrl: String? = null,
)

internal fun recommendationAccess(
    isChargeableSeason: Boolean,
): ContentAccess =
    if (isChargeableSeason) ContentAccess.CHARGING_EXCLUSIVE else ContentAccess.STANDARD

internal data class BilibiliRecommendationVideo(
    val bvid: String,
    val title: String,
    val authorName: String,
    val coverUrl: String,
    val durationSeconds: Int,
    val viewCount: Long,
    val displayLabel: String?,
    val isChargeableSeason: Boolean = false,
    val likeCount: Long = -1L,
    val publishedAtEpochSeconds: Long? = null,
    val danmakuCount: Long = -1L,
    val favoriteCount: Long = -1L,
)

internal data class BilibiliSearchVideo(
    val bvid: String,
    val title: String,
    val author: String,
    val pic: String,
    val duration: String,
    val play: String,
    val pubdate: String?,
    val isChargeableSeason: Boolean = false,
    val danmakuCount: Long = -1L,
    val favoriteCount: Long = -1L,
)

data class BilibiliSearchOptions(
    val order: String = "totalrank",
    val pubdate: Int? = null,
    val duration: Int? = null,
)

class PlaybackProviderException(message: String, cause: Throwable? = null) : Exception(message, cause)

class BilibiliPlaybackProvider(
    private val apiBaseUrl: String = "https://api.bilibili.com",
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
) {
  /** Supplied by the account owner. Never attached to media/CDN data sources. */
  internal var sessionCookieHeader: ((String) -> String?)? = null
  companion object {
    internal const val RECOMMENDATION_ENDPOINT_PATH = "/x/web-interface/wbi/index/top/feed/rcmd"
    internal const val VIDEO_SEARCH_ENDPOINT_PATH = "/x/web-interface/wbi/search/type"
    internal const val HOT_SEARCH_API_BASE = "https://s.search.bilibili.com"
    internal const val HOT_SEARCH_ENDPOINT_PATH = "/main/hotword"
    private const val DEFAULT_HOT_SEARCH_LIMIT = 14
    private const val NETWORK_TIMEOUT_MS = 15_000
    private const val USER_AGENT =
        "Mozilla/5.0 AppleWebKit/537.36 Chrome/124.0.0.0 Safari/537.36"

    internal fun recommendationEndpointPath(): String = RECOMMENDATION_ENDPOINT_PATH
    internal fun videoSearchEndpointPath(): String = VIDEO_SEARCH_ENDPOINT_PATH

    internal fun recommendationPageUrl(apiBaseUrl: String, freshIndex: Int, pageSize: Int): String =
        "$apiBaseUrl$RECOMMENDATION_ENDPOINT_PATH" +
            "?version=1&feed_version=V8&homepage_ver=1&ps=$pageSize" +
            "&fresh_idx=$freshIndex&brush=$freshIndex&fresh_type=4"

    internal fun mapRecommendationItem(item: JSONObject): Recommendation? =
        mapRecommendationVideo(
            BilibiliRecommendationVideo(
                bvid = item.optString("bvid"),
                title = item.optString("title", "Untitled video"),
                authorName = item.optJSONObject("owner")?.optString("name", "Unknown author") ?: "Unknown author",
                coverUrl = item.optString("pic"),
                durationSeconds = item.optInt("duration"),
                viewCount = item.optJSONObject("stat")?.optLong("view") ?: -1L,
                likeCount = item.optJSONObject("stat")?.optLong("like") ?: -1L,
                danmakuCount = item.optJSONObject("stat")?.optLong("danmaku") ?: -1L,
                favoriteCount = item.optJSONObject("stat")?.optLong("favorite") ?: -1L,
                publishedAtEpochSeconds = item.optLong("pubdate").takeIf { it > 0L },
                displayLabel = item.optJSONObject("rcmd_reason")?.optString("content"),
                isChargeableSeason = item.optBoolean("is_chargeable_season"),
            )
        )?.copy(
            authorUid = item.optJSONObject("owner")?.optLong("mid")?.takeIf { it > 0 },
            authorAvatarUrl = item.optJSONObject("owner")?.profileText("face"),
        )

    internal fun mapRecommendationVideo(video: BilibiliRecommendationVideo): Recommendation? {
      val bvid = video.bvid.trim().takeIf { it.isNotBlank() } ?: return null
      return Recommendation(
          videoId = bvid,
          title = video.title,
          authorName = video.authorName,
          coverUrl = video.coverUrl.takeIf { it.isNotBlank() },
          durationSeconds = video.durationSeconds.takeIf { it > 0 },
          viewCount = video.viewCount.takeIf { it >= 0 },
          likeCount = video.likeCount.takeIf { it >= 0 },
          publishedAtEpochSeconds = video.publishedAtEpochSeconds,
          danmakuCount = video.danmakuCount.takeIf { it >= 0 },
          favoriteCount = video.favoriteCount.takeIf { it >= 0 },
          displayLabel = video.displayLabel?.takeIf { it.isNotBlank() },
          videoUrl = "https://www.bilibili.com/video/$bvid",
          access = recommendationAccess(video.isChargeableSeason),
      )
    }

    internal fun mapVideoSearchResults(response: JSONObject): List<Recommendation> {
      val results = response.optJSONObject("data")?.optJSONArray("result") ?: JSONArray()
      return mapVideoSearchResults(
          buildList {
        for (index in 0 until results.length()) {
          val result = results.optJSONObject(index) ?: continue
          add(
              BilibiliSearchVideo(
                  bvid = result.optString("bvid"),
                  title = result.optString("title"),
                  author = result.optString("author"),
                  pic = result.optString("pic"),
                  duration = result.optString("duration"),
                  play = result.optString("play"),
                  pubdate = result.opt("pubdate")?.toString(),
                  isChargeableSeason = result.optBoolean("is_chargeable_season"),
                  danmakuCount = result.optLong("video_review", -1L),
                  favoriteCount = result.optLong("favorites", -1L),
              )
          )
        }
      }
      )
    }

    internal fun mapVideoSearchResults(results: List<BilibiliSearchVideo>): List<Recommendation> =
        results.mapNotNull { result ->
          val bvid = result.bvid.trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
          Recommendation(
              videoId = bvid,
              title = sanitizeSearchTitle(result.title).ifBlank { "Untitled video" },
              authorName = result.author.ifBlank { "Unknown author" },
              coverUrl = result.pic.takeIf { it.isNotBlank() },
              durationSeconds = parseSearchDuration(result.duration),
              viewCount = parseSearchCount(result.play),
              displayLabel = result.pubdate?.takeIf { it.isNotBlank() },
              publishedAtEpochSeconds = result.pubdate?.toLongOrNull(),
              danmakuCount = result.danmakuCount.takeIf { it >= 0 },
              favoriteCount = result.favoriteCount.takeIf { it >= 0 },
              videoUrl = "https://www.bilibili.com/video/$bvid",
              access = recommendationAccess(result.isChargeableSeason),
          )
        }

    internal fun sanitizeSearchTitle(title: String): String =
        title
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .trim()

    private fun parseSearchDuration(value: String): Int? {
      val parts = value.split(':').map { it.toIntOrNull() ?: return null }
      if (parts.isEmpty() || parts.size > 3) return null
      return parts.fold(0) { seconds, part -> seconds * 60 + part }.takeIf { it > 0 }
    }

    private fun parseSearchCount(value: String): Long? {
      val normalized = value.replace(",", "").trim()
      return when {
        normalized.endsWith("万") -> normalized.removeSuffix("万").toDoubleOrNull()?.times(10_000)?.toLong()
        normalized.endsWith("亿") -> normalized.removeSuffix("亿").toDoubleOrNull()?.times(100_000_000)?.toLong()
        else -> normalized.toLongOrNull()
      }
    }

  }

  fun loadRecommendations(freshIndex: Int = 0, pageSize: Int = RECOMMENDATION_PAGE_SIZE): List<Recommendation> {
    require(freshIndex >= 0) { "freshIndex must not be negative" }
    require(pageSize > 0) { "pageSize must be positive" }
    val response = getJson(recommendationPageUrl(apiBaseUrl, freshIndex, pageSize))
    requireSuccess(response)
    val items = response.optJSONObject("data")?.optJSONArray("item") ?: JSONArray()
    return buildList {
      for (index in 0 until items.length()) {
        mapRecommendationItem(items.optJSONObject(index) ?: continue)?.let(::add)
      }
    }.ifEmpty { throw PlaybackProviderException("Bilibili returned no recommendations") }
  }

  /**
   * Fetches the current Bilibili hot-search keyword list.
   *
   * The hot-word endpoint is hosted on `s.search.bilibili.com` (a different host from the
   * main WBI API) and needs no login or WBI signing. It returns `data.list[].keyword`.
   * Failures are returned as an empty list so the search discovery surface keeps its
   * last-known/default keywords instead of surfacing a playback-style error.
   */
  fun hotSearchKeywords(limit: Int = DEFAULT_HOT_SEARCH_LIMIT): List<String> {
    require(limit > 0) { "limit must be positive" }
    return runCatching {
      val response =
          getJson(
              "$HOT_SEARCH_API_BASE$HOT_SEARCH_ENDPOINT_PATH",
              mapOf("Referer" to "https://www.bilibili.com"),
          )
      val list = response.optJSONArray("list") ?: response.optJSONObject("data")?.optJSONArray("list")
      buildList {
        if (list != null) {
          for (index in 0 until list.length()) {
            val keyword = list.optJSONObject(index)?.optString("keyword").orEmpty().trim()
            if (keyword.isNotEmpty()) add(keyword)
            if (size >= limit) break
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  fun searchVideos(
      query: String,
      page: Int = 1,
      pageSize: Int = RECOMMENDATION_PAGE_SIZE,
      options: BilibiliSearchOptions = BilibiliSearchOptions(),
  ): List<Recommendation> {
    require(page > 0) { "page must be positive" }
    require(pageSize > 0) { "pageSize must be positive" }
    val keyword = normalizeSearchQuery(query)
    if (keyword.isBlank()) return emptyList()
    val nav = getJson("$apiBaseUrl/x/web-interface/nav")
    // Anonymous nav responses use code -101 but still expose the public WBI key material.
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("Bilibili did not provide WBI signing data")
    val mixinKey = BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("Bilibili returned invalid WBI signing data")
    val signedQuery = BilibiliWbi.sign(
        buildMap {
          put("search_type", "video")
          put("keyword", keyword)
          put("page", page.toString())
          put("page_size", pageSize.toString())
          put("order", options.order)
          put("platform", "pc")
          put("web_location", "1430654")
          options.pubdate?.let { put("pubdate", it.toString()) }
          options.duration?.let { put("duration", it.toString()) }
        },
        mixinKey,
        clockSeconds(),
    )
    val response = getJson("$apiBaseUrl$VIDEO_SEARCH_ENDPOINT_PATH?$signedQuery")
    requireSuccess(response)
    return mapVideoSearchResults(response)
  }

  /** Same public card and WBI upload contracts as PiliPlus MemberHttp; no fingerprint fabrication. */
  internal fun loadUserProfile(uid: Long): UserProfile {
    require(uid > 0)
    val response = getJson("$apiBaseUrl/x/web-interface/card?mid=$uid&photo=false")
    requireSuccess(response)
    val data = response.optJSONObject("data") ?: throw PlaybackProviderException("用户资料不可用")
    val card = data.optJSONObject("card") ?: throw PlaybackProviderException("用户资料不可用")
    if (card.optString("mid").toLongOrNull() != uid) throw PlaybackProviderException("用户身份不匹配")
    val official = card.optJSONObject("Official")
    return UserProfile(uid, card.profileText("name"),
        card.profileText("face"),
        card.profileText("sign"),
        official?.takeIf { it.optInt("type", -1) >= 0 }?.profileText("title"),
        card.optJSONObject("level_info")?.optInt("current_level", -1)?.takeIf { it >= 0 },
        data.optLong("follower", -1).takeIf { it >= 0 },
        data.optLong("archive_count", -1).takeIf { it >= 0 })
  }

  internal fun loadUserUploads(uid: Long, page: Int): UserUploadPage {
    require(uid > 0 && page > 0)
    val nav = getJson("$apiBaseUrl/x/web-interface/nav")
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("Bilibili did not provide WBI signing data")
    val key = BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("Bilibili returned invalid WBI signing data")
    val query = BilibiliWbi.sign(mapOf("mid" to uid.toString(), "pn" to page.toString(),
        "ps" to "30", "tid" to "0", "order" to "pubdate", "platform" to "web",
        "web_location" to "333.1387"), key, clockSeconds())
    val response = getJson("$apiBaseUrl/x/space/wbi/arc/search?$query", mapOf(
        "Origin" to "https://space.bilibili.com", "Referer" to "https://space.bilibili.com/$uid"))
    requireSuccess(response)
    val data = response.optJSONObject("data") ?: throw PlaybackProviderException("投稿列表不可用")
    val list = data.optJSONObject("list")?.optJSONArray("vlist")
        ?: throw PlaybackProviderException("投稿列表格式不可用")
    val videos = buildList {
      for (i in 0 until list.length()) {
        val item = list.optJSONObject(i) ?: continue
        val bv = item.optString("bvid").takeIf { it.startsWith("BV") } ?: continue
        // Paid lessons and redirected external media are outside the existing BV player contract.
        if (item.optInt("is_lesson_video") == 1 || item.profileText("jump_url") != null) continue
        val owner = item.optLong("mid").takeIf { it > 0 } ?: uid
        if (owner != uid) continue
        add(Recommendation(bv, item.profileText("title") ?: bv, item.profileText("author").orEmpty(),
            item.profileText("pic"), parseSearchDuration(item.profileText("length").orEmpty()),
            item.optLong("play", -1).takeIf { it >= 0 }, null, "https://www.bilibili.com/video/$bv",
            access = recommendationAccess(item.optBoolean("is_charging_arc")), authorUid = owner,
            publishedAtEpochSeconds = item.optLong("created").takeIf { it > 0 },
            danmakuCount = item.optLong("video_review", -1).takeIf { it >= 0 }))
      }
    }.distinctBy { it.videoId }
    val total = data.optJSONObject("page")?.optLong("count", -1)?.takeIf { it >= 0 }
    return UserUploadPage(page, videos, total?.let { page.toLong() * 30 < it } ?: (list.length() >= 30))
  }

  internal fun loadVideoContext(videoId: String): VideoContextDetails {
    val response = getJson("$apiBaseUrl/x/web-interface/view?bvid=${encode(videoId)}")
    requireSuccess(response)
    val data = response.optJSONObject("data")
        ?: throw PlaybackProviderException("Video details are unavailable")
    if (data.optString("bvid") != videoId) throw PlaybackProviderException("Video details identity mismatch")
    return parseVideoContext(data)
  }

  internal fun loadRelatedVideos(videoId: String): List<Recommendation> {
    val response = getJson("$apiBaseUrl/x/web-interface/archive/related?bvid=${encode(videoId)}")
    requireSuccess(response)
    val data = response.optJSONArray("data") ?: return emptyList()
    return buildList {
      for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: continue
        mapRecommendationItem(item)?.takeIf { it.videoId != videoId }?.let { add(it) }
      }
    }.distinctBy { it.videoId }
  }

  fun createMediaSource(
      videoId: String,
      quality: PlaybackQuality = PlaybackQuality.AUTO,
      contentId: Long? = null,
  ): MediaSource {
    val cid = contentId?.takeIf { it > 0 } ?: resolveContentId(videoId)
    val nav = getJson("$apiBaseUrl/x/web-interface/nav")
    // Anonymous nav responses use code -101 but still expose the public WBI key material.
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("Bilibili did not provide WBI signing data")
    val mixinKey = BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("Bilibili returned invalid WBI signing data")
    val query = BilibiliWbi.sign(
        mapOf(
            "bvid" to videoId,
            "cid" to cid.toString(),
            "fnval" to "16",
            "fourk" to "1",
            "qn" to quality.qn.toString(),
        ),
        mixinKey,
        clockSeconds(),
    )
    val playUrl =
        getJson(
            "$apiBaseUrl/x/player/wbi/playurl?$query",
            mapOf(
                "Origin" to "https://www.bilibili.com",
                "Referer" to "https://www.bilibili.com/video/$videoId",
            ),
        )
    requireSuccess(playUrl)
    val dash = playUrl.optJSONObject("data")?.optJSONObject("dash")
        ?: throw PlaybackProviderException("Bilibili did not provide DASH streams")
    val video = selectAvcVideo(dash.optJSONArray("video"), quality)
        ?: throw PlaybackProviderException("No compatible AVC DASH video stream is available")
    val audio = selectAudio(dash.optJSONArray("audio"))
        ?: throw PlaybackProviderException("No DASH audio stream is available")
    val factory =
        DefaultHttpDataSource.Factory().setDefaultRequestProperties(
            mapOf(
                "Origin" to "https://www.bilibili.com",
                "Referer" to "https://www.bilibili.com/video/$videoId",
                "User-Agent" to USER_AGENT,
            )
        )
    return MergingMediaSource(
        ProgressiveMediaSource.Factory(factory).createMediaSource(dashItem(video, MimeTypes.VIDEO_MP4)),
        ProgressiveMediaSource.Factory(factory).createMediaSource(dashItem(audio, MimeTypes.AUDIO_MP4)),
    )
  }

  fun loadDanmaku(videoId: String) =
      parseBilibiliDanmakuXml(getText("$apiBaseUrl/x/v1/dm/list.so?oid=${resolveContentId(videoId)}"))

  /** Resolves the danmaku content id (cid) used by both the legacy and segmented danmaku APIs. */
  fun danmakuContentId(videoId: String, contentId: Long? = null): Long =
      contentId?.takeIf { it > 0 } ?: resolveContentId(videoId)

  /**
   * Fetches one 6-minute danmaku segment as protobuf (seg.so) and decodes it. Segments are
   * 1-based (see [BilibiliDanmakuProto.segmentIndexFor]). Returns an empty list on a non-OK or
   * empty response so callers treat missing segments as "no danmaku" without aborting.
   */
  fun loadDanmakuSegment(contentId: Long, segmentIndex: Int): List<DanmakuEvent> {
    if (segmentIndex <= 0) return emptyList()
    val url = "$apiBaseUrl/x/v2/dm/web/seg.so?type=1&oid=$contentId&segment_index=$segmentIndex"
    return runCatching { BilibiliDanmakuProto.parse(getBinary(url)) }
        .getOrElse { error ->
          Log.w("ViriViriDanmaku", "seg.so segment $segmentIndex for cid $contentId failed", error)
          emptyList()
        }
  }

  private fun resolveContentId(videoId: String): Long {
    val detail = getJson("$apiBaseUrl/x/web-interface/view?bvid=${encode(videoId)}")
    requireSuccess(detail)
    return detail.optJSONObject("data")?.optLong("cid")?.takeIf { it > 0L }
        ?: throw PlaybackProviderException("Bilibili did not provide a playable video part")
  }

  private fun dashItem(stream: JSONObject, mimeType: String): MediaItem {
    val url = stream.optString("base_url").ifBlank { stream.optString("baseUrl") }
    if (url.isBlank()) throw PlaybackProviderException("Bilibili returned a DASH stream without a URL")
    return MediaItem.Builder().setUri(Uri.parse(url)).setMimeType(mimeType).build()
  }

  private fun selectAvcVideo(streams: JSONArray?, quality: PlaybackQuality): JSONObject? = streams?.let { list ->
    val candidates =
        (0 until list.length()).mapNotNull { index ->
          list.optJSONObject(index)?.let { stream ->
            DashVideoStream(
                codecs = stream.optString("codecs"),
                height = stream.optInt("height"),
                id = stream.optInt("id"),
            ) to stream
          }
        }
    val selected = selectAvcVideoStream(candidates.map { it.first }, quality) ?: return null
    candidates.firstOrNull { it.first == selected }?.second
  }

  private fun selectAudio(streams: JSONArray?): JSONObject? = streams?.let { list ->
    (0 until list.length()).mapNotNull(list::optJSONObject).firstOrNull {
      it.optString("codecs").contains("mp4a", ignoreCase = true)
    }
  }

  private fun getJson(url: String, headers: Map<String, String> = emptyMap()): JSONObject {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = NETWORK_TIMEOUT_MS
      connection.readTimeout = NETWORK_TIMEOUT_MS
      connection.requestMethod = "GET"
      connection.setRequestProperty("User-Agent", USER_AGENT)
      connection.instanceFollowRedirects = false
      sessionCookieHeader?.invoke(url)?.let { connection.setRequestProperty("Cookie", it) }
      headers.forEach(connection::setRequestProperty)
      val responseCode = connection.responseCode
      if (responseCode !in 200..299) {
        val responseBody = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        throw PlaybackProviderException("Bilibili request failed with HTTP $responseCode: ${responseBody.take(160)}")
      }
      return connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } catch (error: Exception) {
      if (error is PlaybackProviderException) throw error
      throw PlaybackProviderException("Unable to contact Bilibili", error)
    } finally {
      connection.disconnect()
    }
  }

  private fun getText(url: String): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = NETWORK_TIMEOUT_MS
      connection.readTimeout = NETWORK_TIMEOUT_MS
      connection.requestMethod = "GET"
      connection.setRequestProperty("User-Agent", USER_AGENT)
      connection.instanceFollowRedirects = false
      sessionCookieHeader?.invoke(url)?.let { connection.setRequestProperty("Cookie", it) }
      if (connection.responseCode !in 200..299) {
        throw PlaybackProviderException("Bilibili danmaku request failed with HTTP ${connection.responseCode}")
      }
      return decodeResponseBody(connection.inputStream.readBytes(), connection.contentEncoding)
    } catch (error: Exception) {
      if (error is PlaybackProviderException) throw error
      throw PlaybackProviderException("Unable to load Bilibili danmaku", error)
    } finally {
      connection.disconnect()
    }
  }

  private fun getBinary(url: String): ByteArray {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = NETWORK_TIMEOUT_MS
      connection.readTimeout = NETWORK_TIMEOUT_MS
      connection.requestMethod = "GET"
      connection.setRequestProperty("User-Agent", USER_AGENT)
      connection.instanceFollowRedirects = false
      sessionCookieHeader?.invoke(url)?.let { connection.setRequestProperty("Cookie", it) }
      // seg.so requires the web Origin/Referer like the other bilibili web endpoints.
      connection.setRequestProperty("Origin", "https://www.bilibili.com")
      connection.setRequestProperty("Referer", "https://www.bilibili.com/")
      if (connection.responseCode !in 200..299) {
        throw PlaybackProviderException("Bilibili danmaku segment failed with HTTP ${connection.responseCode}")
      }
      return connection.inputStream.use { it.readBytes() }
    } catch (error: Exception) {
      if (error is PlaybackProviderException) throw error
      throw PlaybackProviderException("Unable to load Bilibili danmaku segment", error)
    } finally {
      connection.disconnect()
    }
  }

  private fun decodeResponseBody(body: ByteArray, contentEncoding: String?): String {
    val decoded =
        when (contentEncoding?.lowercase()) {
          "gzip" -> GZIPInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
          "deflate" ->
              runCatching {
                    InflaterInputStream(ByteArrayInputStream(body)).use { it.readBytes() }
                  }
                  .getOrElse {
                    InflaterInputStream(ByteArrayInputStream(body), Inflater(true)).use { it.readBytes() }
                  }
          else -> body
        }
    return decoded.toString(Charsets.UTF_8)
  }

  private fun requireSuccess(response: JSONObject) {
    if (response.optInt("code") != 0) throw PlaybackProviderException(response.optString("message", "Bilibili request failed"))
  }

  private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

}

object BilibiliWbi {
  private val permutation = intArrayOf(46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52)
  private val disallowed = Regex("[!'()*]")

  fun mixinKey(imageUrl: String, subUrl: String): String? {
    val image = imageUrl.substringAfterLast('/').substringBefore('.').takeIf { it.isNotBlank() } ?: return null
    val sub = subUrl.substringAfterLast('/').substringBefore('.').takeIf { it.isNotBlank() } ?: return null
    val source = image + sub
    if (source.length <= permutation.max()) return null
    return permutation.joinToString("") { source[it].toString() }.take(32)
  }

  fun sign(parameters: Map<String, String>, mixinKey: String, timestamp: Long): String {
    val query = (parameters + ("wts" to timestamp.toString())).toSortedMap().entries.joinToString("&") {
      "${encode(it.key)}=${encode(disallowed.replace(it.value, ""))}"
    }
    return "$query&w_rid=${md5(query + mixinKey)}"
  }

  // WBI signs RFC 3986 query encoding. Java form encoding writes spaces as '+',
  // which the signed search endpoint does not treat as a keyword separator.
  private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
  private fun md5(value: String): String = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

internal fun normalizeSearchQuery(query: String): String = query.trim().replace(Regex("\\s+"), " ")
