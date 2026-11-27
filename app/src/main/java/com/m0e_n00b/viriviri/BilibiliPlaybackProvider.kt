package com.m0e_n00b.viriviri

import android.util.Log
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
    val authorUid: Long? = null,
    val authorAvatarUrl: String? = null,
)

data class BilibiliSearchOptions(
    val order: String = "totalrank",
    val pubdate: Int? = null,
    val duration: Int? = null,
    val pubtimeBegin: Long? = null,
    val pubtimeEnd: Long? = null,
)

class BilibiliPlaybackProvider(
    private val apiBaseUrl: String = "https://api.bilibili.com",
    private val clockSeconds: () -> Long = { System.currentTimeMillis() / 1000L },
    private val jsonTransport: ((String, Map<String, String>) -> JSONObject)? = null,
    private val binaryTransport: ((String, Map<String, String>) -> ByteArray)? = null,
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

    internal fun publicImageHeaders(): Map<String, String> = mapOf(
        "Origin" to "https://www.bilibili.com",
        "Referer" to "https://www.bilibili.com/",
        "User-Agent" to USER_AGENT,
    )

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
            creatorId = item.optJSONObject("owner")?.optLong("mid")?.takeIf { it > 0 }?.toString(),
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
          videoUrl = bilibiliVideoPageUrl(bvid),
          platformId = BILIBILI_PLATFORM_ID,
          access = recommendationAccess(video.isChargeableSeason),
      )
    }

    internal fun mapVideoSearchResults(response: JSONObject): List<Recommendation> {
      val results = response.optJSONObject("data")?.optJSONArray("result")
          ?: throw PlaybackProviderException("Bilibili returned invalid search results")
      return mapVideoSearchResults(
          buildList {
        for (index in 0 until results.length()) {
          val result = results.optJSONObject(index)
              ?: throw PlaybackProviderException("Bilibili returned invalid search results")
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
                  authorUid = result.optLong("mid").takeIf { it > 0 },
                  authorAvatarUrl = result.profileText("upic"),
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
              videoUrl = bilibiliVideoPageUrl(bvid),
              platformId = BILIBILI_PLATFORM_ID,
              creatorId = result.authorUid?.toString(),
              authorUid = result.authorUid,
              authorAvatarUrl = result.authorAvatarUrl,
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

  internal data class RecommendationBatch(val videos: List<Recommendation>, val hasMore: Boolean)

  internal fun loadRecommendations(freshIndex: Int = 0, pageSize: Int = RECOMMENDATION_PAGE_SIZE): RecommendationBatch {
    require(freshIndex >= 0) { "freshIndex must not be negative" }
    require(pageSize > 0) { "pageSize must be positive" }
    val response = getJson(recommendationPageUrl(apiBaseUrl, freshIndex, pageSize))
    requireSuccess(response)
    val data = response.optJSONObject("data")
    val items = data?.optJSONArray("item")
        ?: throw PlaybackProviderException("推荐列表响应不完整，请重试")
    val videos = buildList {
      for (index in 0 until items.length()) {
        mapRecommendationItem(items.optJSONObject(index) ?: continue)?.let(::add)
      }
    }
    val hasMore = items.length() > 0 && data.optBoolean("has_more", true)
    return RecommendationBatch(videos, hasMore)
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
    requireNavStatus(nav)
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
          options.pubtimeBegin?.let { put("pubtime_begin_s", it.toString()) }
          options.pubtimeEnd?.let { put("pubtime_end_s", it.toString()) }
        },
        mixinKey,
        clockSeconds(),
    )
    val response = getJson("$apiBaseUrl$VIDEO_SEARCH_ENDPOINT_PATH?$signedQuery")
    requireSuccess(response)
    return mapVideoSearchResults(response)
  }

  internal fun searchCategory(keyword: String, category: SearchCategory, filter: CategoryFilter, page: Int): CategorySearchPage {
    val nav = getJson("$apiBaseUrl/x/web-interface/nav")
    requireNavStatus(nav)
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("搜索签名不可用")
    val key = BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("搜索签名不可用")
    val parameters = category.parameters(filter) + mapOf(
        "keyword" to keyword, "page" to page.toString(), "page_size" to "20",
        "platform" to "pc", "web_location" to "1430654",
    )
    val query = BilibiliWbi.sign(parameters, key, clockSeconds())
    val path = if (category == SearchCategory.ALL) "/x/web-interface/wbi/search/all/v2" else VIDEO_SEARCH_ENDPOINT_PATH
    val response = getJson("$apiBaseUrl$path?$query")
    requireSuccess(response)
    val data = response.optJSONObject("data") ?: throw PlaybackProviderException("搜索结果不可用")
    if (data.has("v_voucher") && !data.isNull("v_voucher")) throw PlaybackProviderException("搜索需要验证")
    return parseCategorySearch(data, category, page)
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
        data.optLong("follower", -1).takeIf { it >= 0 } ?: card.optLong("fans", -1).takeIf { it >= 0 },
        data.optLong("archive_count", -1).takeIf { it >= 0 },
        card.optLong("friend", -1).takeIf { it >= 0 },
        data.optLong("like_num", -1).takeIf { it >= 0 },
        card.optJSONObject("vip")?.takeIf { it.optInt("vipStatus") == 1 }?.let { vip ->
          vip.optJSONObject("label")?.profileText("text") ?: "大会员"
        })
  }

  internal fun loadSeekStoryboard(identity: MediaIdentity): SeekStoryboard? {
    val cid = identity.partId?.toLongOrNull() ?: resolveContentId(identity.videoId)
    val url = "$apiBaseUrl/x/player/videoshot?bvid=" + encode(identity.videoId) + "&cid=" + cid + "&index=1"
    val response = getJson(url, mapOf("Referer" to "https://www.bilibili.com/video/" + identity.videoId))
    requireSuccess(response)
    return response.optJSONObject("data")?.let(::parseSeekStoryboard)
  }

  internal fun loadWatchHistory(session: EngagementSession, cursor: WatchCursor?): WatchPage {
    val url = "$apiBaseUrl/x/web-interface/history/cursor?type=archive&ps=20&max=" +
        (cursor?.max ?: 0L) + "&view_at=" + (cursor?.viewAt ?: 0L)
    session.requireCurrent()
    val cookie = session.header(url) ?: throw PlaybackProviderException("登录已失效")
    val response = getJson(url, mapOf("Cookie" to cookie))
    session.requireCurrent()
    requireSuccess(response)
    val data = response.optJSONObject("data") ?: throw PlaybackProviderException("观看历史不可用")
    return parseCloudWatchPage(data, cursor)
  }

  internal fun loadUserUploads(uid: Long, page: Int, pageSize: Int = 30, keyword: String = ""): UserUploadPage {
    require(uid > 0 && page > 0 && pageSize in 1..100)
    val nav = getJson("$apiBaseUrl/x/web-interface/nav")
    requireNavStatus(nav)
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("Bilibili did not provide WBI signing data")
    val key = BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("Bilibili returned invalid WBI signing data")
    val params = mutableMapOf("mid" to uid.toString(), "pn" to page.toString(),
        "ps" to pageSize.toString(), "tid" to "0", "order" to "pubdate", "platform" to "web",
        "web_location" to "333.1387")
    if (keyword.isNotBlank()) params["keyword"] = keyword
    val query = BilibiliWbi.sign(params, key, clockSeconds())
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
            item.optLong("play", -1).takeIf { it >= 0 }, null, bilibiliVideoPageUrl(bv),
            access = recommendationAccess(item.optBoolean("is_charging_arc")), authorUid = owner,
            platformId = BILIBILI_PLATFORM_ID, creatorId = owner.toString(),
            publishedAtEpochSeconds = item.optLong("created").takeIf { it > 0 },
            danmakuCount = item.optLong("video_review", -1).takeIf { it >= 0 }))
      }
    }.distinctBy { it.videoId }
    val total = data.optJSONObject("page")?.optLong("count", -1)?.takeIf { it >= 0 }
    return UserUploadPage(page, videos, total?.let { page.toLong() * pageSize < it } ?: (list.length() >= pageSize))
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
    val data = response.optJSONArray("data")
        ?: throw PlaybackProviderException("Bilibili returned invalid related videos")
    return buildList {
      for (i in 0 until data.length()) {
        val item = data.optJSONObject(i)
            ?: throw PlaybackProviderException("Bilibili returned invalid related videos")
        mapRecommendationItem(item)?.takeIf { it.videoId != videoId }?.let { add(it) }
      }
    }.distinctBy { it.videoId }
  }

  internal fun loadCaptionTracks(
      videoId: String,
      contentId: Long?,
      session: EngagementSession? = null,
  ): List<CaptionTrack.External> {
    session?.requireCurrent()
    val cid = contentId?.takeIf { it > 0 } ?: resolveContentId(videoId, includeSession = false)
    val query = BilibiliWbi.sign(mapOf("bvid" to videoId, "cid" to cid.toString()),
        loadWbiMixinKey(includeSession = false), clockSeconds())
    val headers = mapOf("Referer" to bilibiliVideoPageUrl(videoId), "Origin" to "https://www.bilibili.com")
    val url = "$apiBaseUrl/x/player/wbi/v2?$query"
    // Only the subtitle list may receive the captured session, never its preflight or cue downloads.
    val catalogHeaders = if (session == null) headers else {
      val cookie = session.authenticatedHeader(url) ?: throw CaptionSignInRequired()
      session.requireCurrent()
      headers + ("Cookie" to cookie)
    }
    val response = getJson(url, catalogHeaders, includeSession = false)
    if (readResponseStatus(response) == -101) throw CaptionSignInRequired()
    requireSuccess(response)
    val data = response.optJSONObject("data") ?: throw PlaybackProviderException("Bilibili did not return caption data")
    val tracks = data.optJSONObject("subtitle")?.optJSONArray("subtitles") ?: return emptyList()
    return (0 until tracks.length()).mapNotNull(tracks::optJSONObject).mapNotNull { track ->
      val trackUrl = parseBilibiliCaptionUrl(track.optString("subtitle_url")) ?: return@mapNotNull null
      val label = track.optString("lan_doc").ifBlank { track.optString("lan") }
          .takeIf { it.isNotBlank() } ?: return@mapNotNull null
      trackUrl to label
    }.distinctBy { it.first }.map { (url, label) ->
      CaptionTrack.External(label) { parseBilibiliCaptionTimeline(getJson(url, headers, includeSession = false)) }
    }
  }

  private fun loadWbiMixinKey(includeSession: Boolean = true): String {
    val nav = getJson("$apiBaseUrl/x/web-interface/nav", includeSession = includeSession)
    requireNavStatus(nav)
    val wbi = nav.optJSONObject("data")?.optJSONObject("wbi_img")
        ?: throw PlaybackProviderException("Bilibili did not provide WBI signing data")
    return BilibiliWbi.mixinKey(wbi.optString("img_url"), wbi.optString("sub_url"))
        ?: throw PlaybackProviderException("Bilibili returned invalid WBI signing data")
  }

  internal fun resolvePlaybackSource(
      videoId: String,
      quality: PlaybackQuality = PlaybackQuality.AUTO,
      contentId: Long? = null,
      tryGuest1080p: Boolean = true,
  ): PlaybackSource {
    val cid = contentId?.takeIf { it > 0 } ?: resolveContentId(videoId)
    val mixinKey = loadWbiMixinKey()
    val endpoint = "$apiBaseUrl/x/player/wbi/playurl"
    val query = BilibiliWbi.sign(
        buildMap {
          put("bvid", videoId)
          put("cid", cid.toString())
          put("fnval", "16")
          put("fourk", "1")
          put("qn", quality.bilibiliQn.toString())
          if (tryGuest1080p && quality.bilibiliQn >= 80 && sessionCookieHeader?.invoke(endpoint).isNullOrBlank()) {
            put("try_look", "1")
          }
        },
        mixinKey,
        clockSeconds(),
    )
    val playUrl =
        getJson(
            "$endpoint?$query",
            mapOf(
                "Origin" to "https://www.bilibili.com",
                "Referer" to bilibiliVideoPageUrl(videoId),
            ),
        )
    requireSuccess(playUrl)
    val dash = playUrl.optJSONObject("data")?.optJSONObject("dash")
        ?: throw PlaybackProviderException("Bilibili did not provide DASH streams")
    val video = selectAvcVideo(dash.optJSONArray("video"), quality)
        ?: throw PlaybackProviderException("No compatible AVC DASH video stream is available")
    val audio = selectAudio(dash.optJSONArray("audio"))
        ?: throw PlaybackProviderException("No DASH audio stream is available")
    // Account cookies stay on the scoped API transport, never in the returned CDN description.
    val headers = mapOf(
        "Origin" to "https://www.bilibili.com",
        "Referer" to bilibiliVideoPageUrl(videoId),
        "User-Agent" to USER_AGENT,
    )
    return PlaybackSource.Merged(
        video = dashStream(video, "video/mp4", headers),
        audio = dashStream(audio, "audio/mp4", headers),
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
    return runCatching {
          require(contentId > 0)
          BilibiliDanmakuProto.parse(getBinary(danmakuSegmentUrl(contentId, segmentIndex)))
        }
        .getOrElse { error ->
          Log.w("ViriViriDanmaku", "seg.so segment $segmentIndex for cid $contentId failed", error)
          emptyList()
        }
  }

  /** Neutral time-window callers must distinguish a failed request from a successful empty window. */
  internal fun loadDanmakuSegmentOrThrow(contentId: Long, segmentIndex: Int): List<DanmakuEvent> {
    require(contentId > 0 && segmentIndex > 0)
    return BilibiliDanmakuProto.parseStrict(getBinary(danmakuSegmentUrl(contentId, segmentIndex)))
  }

  private fun danmakuSegmentUrl(contentId: Long, segmentIndex: Int): String =
      "$apiBaseUrl/x/v2/dm/web/seg.so?type=1&oid=$contentId&segment_index=$segmentIndex"

  private fun resolveContentId(videoId: String, includeSession: Boolean = true): Long {
    val detail = getJson("$apiBaseUrl/x/web-interface/view?bvid=${encode(videoId)}", includeSession = includeSession)
    requireSuccess(detail)
    val data = detail.optJSONObject("data")
        ?: throw PlaybackProviderException("Bilibili did not provide a playable video part")
    if (data.optString("bvid") != videoId) throw PlaybackProviderException("Video details identity mismatch")
    return data.optLong("cid").takeIf { it > 0L }
        ?: throw PlaybackProviderException("Bilibili did not provide a playable video part")
  }

  private fun dashStream(
      stream: JSONObject,
      mimeType: String,
      headers: Map<String, String>,
  ): PlaybackSource.Progressive {
    val url = stream.optString("base_url").ifBlank { stream.optString("baseUrl") }
    if (url.isBlank()) throw PlaybackProviderException("Bilibili returned a DASH stream without a URL")
    return PlaybackSource.Progressive(url, mimeType, headers,
        frameRate = if (mimeType.startsWith("video/")) parseVideoFrameRate(stream.optString("frameRate")) else null)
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

  private fun getJson(
      url: String,
      headers: Map<String, String> = emptyMap(),
      includeSession: Boolean = true,
  ): JSONObject {
    val requestHeaders = if (includeSession) apiRequestHeaders(url, headers) else headers + ("User-Agent" to USER_AGENT)
    jsonTransport?.let { return it(url, requestHeaders) }
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = NETWORK_TIMEOUT_MS
      connection.readTimeout = NETWORK_TIMEOUT_MS
      connection.requestMethod = "GET"
      connection.instanceFollowRedirects = false
      requestHeaders.forEach(connection::setRequestProperty)
      val responseCode = connection.responseCode
      if (responseCode !in 200..299) {
        throw PlaybackProviderException("Bilibili request failed with HTTP $responseCode")
      }
      return connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } catch (error: Exception) {
      if (error is PlaybackProviderException) throw error
      throw PlaybackProviderException("Unable to contact Bilibili", error)
    } finally {
      connection.disconnect()
    }
  }

  private fun apiRequestHeaders(url: String, headers: Map<String, String>): Map<String, String> = buildMap {
    put("User-Agent", USER_AGENT)
    sessionCookieHeader?.invoke(url)?.let { put("Cookie", it) }
    putAll(headers)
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
    // seg.so requires the web Origin/Referer like the other Bilibili web endpoints.
    val headers = apiRequestHeaders(url, publicImageHeaders())
    binaryTransport?.let { return it(url, headers) }
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
      connection.connectTimeout = NETWORK_TIMEOUT_MS
      connection.readTimeout = NETWORK_TIMEOUT_MS
      connection.requestMethod = "GET"
      connection.instanceFollowRedirects = false
      headers.forEach(connection::setRequestProperty)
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

  private fun readResponseStatus(response: JSONObject): Int {
    val rawCode = response.opt("code")
    val code = if (rawCode is Number) {
      runCatching { java.math.BigDecimal(rawCode.toString()).intValueExact() }.getOrNull()
    } else null
    return code ?: throw PlaybackProviderException("Bilibili returned an invalid response status")
  }

  private fun requireSuccess(response: JSONObject) {
    if (readResponseStatus(response) != 0) {
      val platformMessage = response.optString("message").takeIf { it.isNotBlank() }
      throw PlaybackProviderException(platformMessage ?: "Bilibili request failed", platformMessage = platformMessage)
    }
  }

  /** Anonymous navigation is the only status exception, and only for public WBI key material. */
  private fun requireNavStatus(response: JSONObject) {
    val code = readResponseStatus(response)
    if (code != 0 && code != -101) {
      throw PlaybackProviderException("Bilibili returned an unsuccessful navigation status")
    }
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
