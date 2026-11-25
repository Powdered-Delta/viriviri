package com.m0e_n00b.viriviri

internal data class PlatformCapabilities(
    val recommendations: Boolean = true,
    val search: Boolean = false,
    val hotSearch: Boolean = false,
    val details: Boolean = false,
    val related: Boolean = false,
    val playback: Boolean = true,
    val danmaku: Boolean = false,
    val creatorProfiles: Boolean = false,
    // These two authorize an optional, separately composed Bilibili legacy add-on, not generic auth.
    val legacyAccount: Boolean = false,
    val legacyInteractions: Boolean = false,
)

internal data class PlatformDescriptor(
    val id: String,
    val displayName: String,
    val capabilities: PlatformCapabilities,
    val unavailableReason: String? = null,
) {
  init {
    require(id.isNotBlank()) { "Platform id must not be blank" }
    require(displayName.isNotBlank()) { "Platform display name must not be blank" }
  }
}

internal class UnsupportedPlatformCapabilityException(platformId: String, capability: String) :
    UnsupportedOperationException("$platformId does not support $capability")

/** Optional public creator browsing; credentials and account actions do not belong to this API. */
internal interface CreatorProfileProvider {
  fun loadProfile(identity: CreatorIdentity): CreatorProfile
  fun loadUploads(identity: CreatorIdentity, request: VideoPageRequest = VideoPageRequest()): VideoPage
  val supportsUploadSearch: Boolean get() = false
  fun searchUploads(identity: CreatorIdentity, query: String, request: VideoPageRequest): VideoPage =
      throw UnsupportedPlatformCapabilityException(identity.platformId, "creator upload search")
}

/**
 * Blocking content operations run on the caller's worker dispatcher. Each provider validates the
 * platform on identities and owns its cursor/URL/protocol mapping. Unsupported operations fail
 * explicitly, never fall back to another provider. Creating a danmaku source itself must do no I/O.
 */
internal interface VideoPlatform {
  val descriptor: PlatformDescriptor
  val creatorProfiles: CreatorProfileProvider? get() = null

  fun loadRecommendations(request: VideoPageRequest = VideoPageRequest()): VideoPage

  fun searchVideos(
      query: String,
      filter: VideoListFilterState = VideoListFilterState(),
      request: VideoPageRequest = VideoPageRequest(),
  ): VideoPage = throw UnsupportedPlatformCapabilityException(descriptor.id, "search")

  fun hotSearchKeywords(limit: Int = 14): List<String> =
      throw UnsupportedPlatformCapabilityException(descriptor.id, "hot search")

  fun loadVideoContext(identity: MediaIdentity): VideoContextDetails =
      throw UnsupportedPlatformCapabilityException(descriptor.id, "details")

  fun loadRelatedVideos(identity: MediaIdentity): List<Recommendation> =
      throw UnsupportedPlatformCapabilityException(descriptor.id, "related videos")

  fun resolvePlaybackSource(
      identity: MediaIdentity,
      quality: PlaybackQuality = PlaybackQuality.AUTO,
  ): PlaybackSource

  fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality, tryGuest1080p: Boolean): PlaybackSource =
      resolvePlaybackSource(identity, quality)

  fun danmakuSource(identity: MediaIdentity): DanmakuDataSource = EmptyDanmakuDataSource
  fun loadCaptionTracks(identity: MediaIdentity): List<CaptionTrack.External> = emptyList()

  /** Public non-credential headers only. The platform must not return account/session cookies. */
  fun imageRequestHeaders(): Map<String, String> = emptyMap()
}
