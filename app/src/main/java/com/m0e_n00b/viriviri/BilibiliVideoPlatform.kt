package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import java.security.MessageDigest

internal const val BILIBILI_PLATFORM_ID = "bilibili"

/** The only translation from the neutral content contract to Bilibili's legacy protocol provider. */
internal class BilibiliVideoPlatform(
    private val provider: BilibiliPlaybackProvider = BilibiliPlaybackProvider(),
) : VideoPlatform {
  override val descriptor = PlatformDescriptor(
      id = BILIBILI_PLATFORM_ID,
      displayName = "Bilibili",
      capabilities = PlatformCapabilities(
          recommendations = true, search = true, hotSearch = true, details = true, related = true,
          playback = true, danmaku = true, creatorProfiles = true,
          legacyAccount = true, legacyInteractions = true,
      ),
  )

  override val creatorProfiles: CreatorProfileProvider = object : CreatorProfileProvider {
    override fun loadProfile(identity: CreatorIdentity): CreatorProfile {
      val profile = provider.loadUserProfile(creatorUid(identity))
      return CreatorProfile(identity, profile.name, profile.avatarUrl, profile.biography,
          profile.verification, profile.level, profile.followers, profile.uploadCount, profile.followingCount, profile.receivedLikes, profile.membershipLabel)
    }

    override val supportsUploadSearch = true

    override fun loadUploads(identity: CreatorIdentity, request: VideoPageRequest): VideoPage =
        searchUploads(identity, "", request)

    override fun searchUploads(identity: CreatorIdentity, query: String, request: VideoPageRequest): VideoPage {
      val uid = creatorUid(identity)
      val keyword = normalizeSearchQuery(query)
      val scope = cursorScope(identity.creatorId, request.pageSize.toString(), keyword)
      val page = readCursor(request.cursor, "uploads", scope, first = 1)
      val result = provider.loadUserUploads(uid, page, request.pageSize, keyword)
      return VideoPage(result.videos,
          if (result.hasMore && result.videos.isNotEmpty()) cursor("uploads", scope, increment(page, 1)) else null)
    }
  }

  override fun loadRecommendations(request: VideoPageRequest): VideoPage {
    val scope = cursorScope(request.pageSize.toString())
    val freshIndex = readCursor(request.cursor, "recommendations", scope, first = 0)
    val result = provider.loadRecommendations(freshIndex, request.pageSize)
    return VideoPage(result.videos,
        if (result.hasMore) cursor("recommendations", scope, increment(freshIndex, 1)) else null)
  }

  override fun searchVideos(query: String, filter: VideoListFilterState, request: VideoPageRequest): VideoPage {
    val keyword = normalizeSearchQuery(query)
    val scope = cursorScope(keyword, filter.sort.name, filter.date.name, filter.duration.name, filter.fromDay.toString(), filter.throughDay.toString(), request.pageSize.toString())
    val page = readCursor(request.cursor, "search", scope, first = 1)
    if (keyword.isBlank()) return VideoPage(emptyList())
    val items = provider.searchVideos(keyword, page, request.pageSize, filter.toBilibiliSearchOptions())
    return VideoPage(items,
        if (items.size >= request.pageSize) cursor("search", scope, increment(page, 1)) else null)
  }

  override fun hotSearchKeywords(limit: Int): List<String> = provider.hotSearchKeywords(limit)

  override fun loadVideoContext(identity: MediaIdentity): VideoContextDetails {
    requireMedia(identity)
    return provider.loadVideoContext(identity.videoId)
  }

  override fun loadRelatedVideos(identity: MediaIdentity): List<Recommendation> {
    requireMedia(identity)
    return provider.loadRelatedVideos(identity.videoId)
  }

  override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource =
      resolvePlaybackSource(identity, quality, tryGuest1080p = true)

  override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality, tryGuest1080p: Boolean): PlaybackSource {
    requireMedia(identity)
    return provider.resolvePlaybackSource(identity.videoId, quality, contentId(identity), tryGuest1080p)
  }

  override fun loadCaptionTracks(identity: MediaIdentity): List<CaptionTrack.External> =
      loadCaptionTracks(identity, session = null)

  fun loadCaptionTracks(identity: MediaIdentity, session: EngagementSession?): List<CaptionTrack.External> {
    requireMedia(identity)
    return provider.loadCaptionTracks(identity.videoId, contentId(identity), session)
  }

  override fun danmakuSource(identity: MediaIdentity): DanmakuDataSource {
    requireMedia(identity)
    val explicitCid = contentId(identity)
    return object : DanmakuDataSource {
      override val windowDurationMs: Long = BilibiliDanmakuProto.SEGMENT_DURATION_MS
      // Source construction does no I/O. Concurrent window requests resolve the first-part CID once.
      private val cid: Long by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        provider.danmakuContentId(identity.videoId, explicitCid)
      }

      override fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent> {
        require(startMs >= 0 && startMs % windowDurationMs == 0L) { "Window start must be aligned" }
        require(endExclusiveMs > startMs && endExclusiveMs - startMs == windowDurationMs) {
          "A request must cover exactly one half-open window"
        }
        val index = startMs / windowDurationMs + 1L
        require(index <= Int.MAX_VALUE) { "Danmaku window is outside the supported media range" }
        return provider.loadDanmakuSegmentOrThrow(cid, index.toInt())
            .filter { it.startMs >= startMs && it.startMs < endExclusiveMs }
      }
    }
  }

  override fun imageRequestHeaders(): Map<String, String> = BilibiliPlaybackProvider.publicImageHeaders()

  private fun requireMedia(identity: MediaIdentity) {
    require(identity.platformId == descriptor.id) { "Media belongs to another platform" }
  }

  private fun contentId(identity: MediaIdentity): Long? = identity.partId?.let {
    it.toLongOrNull()?.takeIf { value -> value > 0 }
        ?: throw IllegalArgumentException("Invalid Bilibili part identity")
  }

  private fun creatorUid(identity: CreatorIdentity): Long {
    require(identity.platformId == descriptor.id) { "Creator belongs to another platform" }
    return identity.creatorId.toLongOrNull()?.takeIf { it > 0 }
        ?: throw IllegalArgumentException("Invalid Bilibili creator identity")
  }

  private fun cursor(kind: String, scope: String, index: Int): String =
      "$BILIBILI_PLATFORM_ID:v1:$kind:$scope:$index"

  private fun readCursor(value: String?, kind: String, scope: String, first: Int): Int {
    if (value == null) return first
    val prefix = "$BILIBILI_PLATFORM_ID:v1:$kind:$scope:"
    require(value.startsWith(prefix)) { "Cursor belongs to another platform or query" }
    return value.removePrefix(prefix).toIntOrNull()?.takeIf { it >= first }
        ?: throw IllegalArgumentException("Invalid Bilibili page cursor")
  }

  private fun increment(value: Int, amount: Int): Int {
    require(value <= Int.MAX_VALUE - amount) { "Page cursor overflow" }
    return value + amount
  }

  private fun cursorScope(vararg fields: String): String {
    val value = fields.joinToString("") { "${it.length}:$it" }
    return MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
  }
}

/** Legacy protocol helper retained for existing parameter tests, not part of the generic filter. */
internal fun VideoListFilterState.toBilibiliSearchOptions(): BilibiliSearchOptions =
    BilibiliSearchOptions(
        order = when (sort) {
          VideoListSort.COMPREHENSIVE -> "totalrank"
          VideoListSort.LATEST -> "pubdate"
          VideoListSort.DANMAKU -> "dm"
          VideoListSort.FAVORITES -> "stow"
          VideoListSort.MOST_PLAYED -> "click"
        },
        pubdate = when (date) {
          VideoListDateFilter.ANY -> null
          VideoListDateFilter.TODAY -> 1
          VideoListDateFilter.THIS_WEEK -> 2
          VideoListDateFilter.THIS_MONTH -> 3
          VideoListDateFilter.HALF_YEAR -> null
        },
        duration = when (duration) {
          VideoListDurationFilter.ANY -> null
          VideoListDurationFilter.SHORT -> 1
          VideoListDurationFilter.MEDIUM -> 2
          VideoListDurationFilter.LONG, VideoListDurationFilter.THIRTY_TO_SIXTY -> 3
          VideoListDurationFilter.OVER_HOUR -> 4
        },
        pubtimeBegin = fromDay?.let { java.time.LocalDate.ofEpochDay(it).atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() }
            ?: if (date == VideoListDateFilter.HALF_YEAR) java.time.LocalDate.now().minusMonths(6)
                .atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() else null,
        pubtimeEnd = throughDay?.let { java.time.LocalDate.ofEpochDay(it).plusDays(1)
            .atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond() - 1 }
            ?: if (date == VideoListDateFilter.HALF_YEAR) System.currentTimeMillis() / 1_000L else null,
    )

internal val PlaybackQuality.bilibiliQn: Int
  get() = when (this) {
    PlaybackQuality.AUTO, PlaybackQuality.P1080 -> 80
    PlaybackQuality.P360 -> 16
    PlaybackQuality.P480 -> 32
    PlaybackQuality.P720 -> 64
  }

/** Bilibili codec/quality compatibility entry points remain available to existing protocol tests. */
internal data class DashVideoStream(val codecs: String, val height: Int, val id: Int)

internal fun selectAvcVideoStream(streams: List<DashVideoStream>, quality: PlaybackQuality): DashVideoStream? {
  val avcStreams = streams.filter { it.codecs.contains("avc", ignoreCase = true) }
  if (avcStreams.isEmpty()) return null
  return when (val maximumHeight = quality.maximumHeight) {
    null -> avcStreams.maxWithOrNull(compareBy<DashVideoStream> { it.height }.thenBy { it.id })
    else -> avcStreams.filter { it.height <= maximumHeight }
        .maxWithOrNull(compareBy<DashVideoStream> { it.height }.thenBy { it.id })
        ?: avcStreams.minWithOrNull(compareBy<DashVideoStream> { it.height }.thenBy { it.id })
  }
}
