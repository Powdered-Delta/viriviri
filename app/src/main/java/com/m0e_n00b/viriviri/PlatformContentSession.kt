package com.m0e_n00b.viriviri

/** Features admitted by the selected provider, before any provider operation or UI action runs. */
internal enum class PlatformFeature {
  RECOMMENDATIONS, SEARCH, HOT_SEARCH, DETAILS, RELATED, PLAYBACK, DANMAKU, CREATOR_PROFILES,
  LEGACY_ACCOUNT, LEGACY_INTERACTIONS,
}

internal data class ContentPlaybackRequest(val identity: MediaIdentity, val generation: Long)

/** Length-prefix every component: provider ids may themselves contain punctuation or separators. */
internal val MediaIdentity.stableKey: String
  get() = listOf(platformId, videoId, partId).joinToString("|") { value ->
    if (value == null) "-1:" else "${value.length}:$value"
  }

/**
 * Pure content coordinator used by AppState. Selection is fixed for this session's lifetime;
 * all protocol calls, capability admission and playback request identities pass through here.
 */
internal class PlatformContentSession(private val platform: VideoPlatform) {
  val descriptor: PlatformDescriptor = platform.descriptor
  val capabilities: PlatformCapabilities = descriptor.capabilities
  @Volatile private var playbackRequest: ContentPlaybackRequest? = null
  private var playbackGeneration = 0L
  private var danmakuRequest: ContentPlaybackRequest? = null
  private var currentDanmakuSource: DanmakuDataSource? = null

  fun supports(feature: PlatformFeature): Boolean = descriptor.unavailableReason == null && when (feature) {
    PlatformFeature.RECOMMENDATIONS -> capabilities.recommendations
    PlatformFeature.SEARCH -> capabilities.search
    PlatformFeature.HOT_SEARCH -> capabilities.hotSearch
    PlatformFeature.DETAILS -> capabilities.details
    PlatformFeature.RELATED -> capabilities.related
    PlatformFeature.PLAYBACK -> capabilities.playback
    PlatformFeature.DANMAKU -> capabilities.danmaku
    PlatformFeature.CREATOR_PROFILES -> capabilities.creatorProfiles && platform.creatorProfiles != null
    PlatformFeature.LEGACY_ACCOUNT -> capabilities.legacyAccount
    PlatformFeature.LEGACY_INTERACTIONS -> capabilities.legacyInteractions
  }

  fun unavailableMessage(feature: PlatformFeature): String =
      descriptor.unavailableReason ?: "${descriptor.displayName} 不支持${when (feature) {
        PlatformFeature.RECOMMENDATIONS -> "推荐列表"
        PlatformFeature.SEARCH -> "搜索"
        PlatformFeature.HOT_SEARCH -> "热门搜索"
        PlatformFeature.DETAILS -> "视频详情"
        PlatformFeature.RELATED -> "相关视频"
        PlatformFeature.PLAYBACK -> "视频播放"
        PlatformFeature.DANMAKU -> "弹幕"
        PlatformFeature.CREATOR_PROFILES -> "作者主页"
        PlatformFeature.LEGACY_ACCOUNT -> "账号登录"
        PlatformFeature.LEGACY_INTERACTIONS -> "账号互动"
      }}"

  fun requireCapability(feature: PlatformFeature) {
    check(supports(feature)) { unavailableMessage(feature) }
  }

  fun accepts(identity: MediaIdentity): Boolean =
      descriptor.unavailableReason == null && identity.platformId == descriptor.id

  private fun requireIdentity(identity: MediaIdentity) {
    descriptor.unavailableReason?.let { throw IllegalStateException(it) }
    require(identity.platformId == descriptor.id) { "内容不属于当前平台 ${descriptor.displayName}" }
  }

  private fun validatePage(page: VideoPage): VideoPage {
    page.items.forEach { requireIdentity(it.identity) }
    return page
  }

  fun loadRecommendations(request: VideoPageRequest = VideoPageRequest()): VideoPage {
    requireCapability(PlatformFeature.RECOMMENDATIONS)
    return validatePage(platform.loadRecommendations(request))
  }

  fun searchVideos(query: String, filter: VideoListFilterState, request: VideoPageRequest = VideoPageRequest()): VideoPage {
    requireCapability(PlatformFeature.SEARCH)
    return validatePage(platform.searchVideos(query, filter, request))
  }

  fun hotSearchKeywords(limit: Int = 14): List<String> {
    requireCapability(PlatformFeature.HOT_SEARCH)
    return platform.hotSearchKeywords(limit)
  }

  fun loadVideoContext(identity: MediaIdentity): VideoContextDetails {
    requireIdentity(identity)
    requireCapability(PlatformFeature.DETAILS)
    return platform.loadVideoContext(identity).also { details ->
      require(details.creator == null || details.creator.identity.platformId == descriptor.id) { "作者不属于当前平台" }
      details.parts.forEach { part ->
        requireIdentity(part.identity)
        require(part.identity.videoIdentity() == identity.videoIdentity()) { "分集不属于当前视频" }
      }
      details.sections.forEach { section -> section.videos.forEach { requireIdentity(it.identity) } }
    }
  }

  fun loadRelatedVideos(identity: MediaIdentity): List<Recommendation> {
    requireIdentity(identity)
    requireCapability(PlatformFeature.RELATED)
    return platform.loadRelatedVideos(identity).also { videos -> videos.forEach { requireIdentity(it.identity) } }
  }

  @Synchronized
  fun beginPlayback(identity: MediaIdentity): ContentPlaybackRequest {
    requireIdentity(identity)
    requireCapability(PlatformFeature.PLAYBACK)
    return ContentPlaybackRequest(identity, ++playbackGeneration).also { playbackRequest = it }
  }

  fun isCurrent(request: ContentPlaybackRequest): Boolean = playbackRequest == request

  fun currentPlayback(): ContentPlaybackRequest? = playbackRequest

  fun resolvePlaybackSource(
      request: ContentPlaybackRequest,
      quality: PlaybackQuality = PlaybackQuality.AUTO,
      tryGuest1080p: Boolean = true,
  ): PlaybackSource {
    requireIdentity(request.identity)
    requireCapability(PlatformFeature.PLAYBACK)
    check(isCurrent(request)) { "播放请求已失效" }
    return platform.resolvePlaybackSource(request.identity, quality, tryGuest1080p).also {
      check(isCurrent(request)) { "播放请求已失效" }
    }
  }

  fun loadCaptionTracks(identity: MediaIdentity): List<CaptionTrack.External> {
    requireIdentity(identity)
    requireCapability(PlatformFeature.PLAYBACK)
    return platform.loadCaptionTracks(identity)
  }

  @Synchronized
  fun danmakuSource(request: ContentPlaybackRequest): DanmakuDataSource {
    requireIdentity(request.identity)
    requireCapability(PlatformFeature.DANMAKU)
    check(isCurrent(request)) { "弹幕请求已失效" }
    if (danmakuRequest == request) currentDanmakuSource?.let { return it }
    return platform.danmakuSource(request.identity).also {
      check(isCurrent(request)) { "弹幕请求已失效" }
      danmakuRequest = request
      currentDanmakuSource = it
    }
  }

  fun loadCreatorProfile(identity: CreatorIdentity): CreatorProfile {
    requireCreator(identity)
    return checkNotNull(platform.creatorProfiles).loadProfile(identity).also {
      require(it.identity == identity) { "作者资料身份不匹配" }
    }
  }

  val supportsCreatorUploadSearch: Boolean
    get() = supports(PlatformFeature.CREATOR_PROFILES) && platform.creatorProfiles?.supportsUploadSearch == true

  fun loadCreatorUploads(identity: CreatorIdentity, request: VideoPageRequest, query: String = ""): VideoPage {
    requireCreator(identity)
    val provider = checkNotNull(platform.creatorProfiles)
    return validatePage(if (query.isBlank()) provider.loadUploads(identity, request)
        else provider.searchUploads(identity, query, request))
  }

  private fun requireCreator(identity: CreatorIdentity) {
    requireCapability(PlatformFeature.CREATOR_PROFILES)
    require(identity.platformId == descriptor.id) { "作者不属于当前平台 ${descriptor.displayName}" }
  }

  fun imageRequestHeaders(): Map<String, String> {
    if (descriptor.unavailableReason != null) return emptyMap()
    return platform.imageRequestHeaders().toMap().also { headers ->
      require(headers.keys.none { it.equals("Cookie", true) || it.equals("Cookie2", true) ||
          it.equals("Authorization", true) || it.equals("Proxy-Authorization", true) }) {
        "平台图片策略不得携带账号凭据"
      }
    }
  }
}
