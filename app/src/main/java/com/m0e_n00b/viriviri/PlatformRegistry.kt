package com.m0e_n00b.viriviri

/** A snapshot of compiled factories, not instances. No unselected factory is ever evaluated. */
internal class PlatformRegistry<T : Any>(
    factories: Map<String, () -> T>,
    private val platformId: (T) -> String,
    private val unavailableFactory: (String) -> T,
) {
  private val factories = factories.toMap()

  fun select(result: PlatformConfigurationResult): T {
    val configuration = when (result) {
      is PlatformConfigurationResult.Valid -> result.configuration
      is PlatformConfigurationResult.Invalid -> return unavailableFactory(result.message)
    }
    val factory = factories[configuration.platformId]
        ?: return unavailableFactory("Platform unavailable: '${configuration.platformId}' is not registered in this build")
    return try {
      val selected = factory()
      if (platformId(selected) != configuration.platformId) {
        unavailableFactory("Platform unavailable: selected factory returned a different platform")
      } else {
        selected
      }
    } catch (_: Exception) {
      // An unavailable selected factory must never cause a different platform to be initialized.
      unavailableFactory("Platform unavailable: '${configuration.platformId}' could not be initialized")
    }
  }
}

/** Fail closed without a player, account session, endpoint, or network request. */
internal class UnavailableVideoPlatform(reason: String) : VideoPlatform {
  override val descriptor = PlatformDescriptor(
      id = "unavailable",
      displayName = "Platform unavailable",
      capabilities = PlatformCapabilities(recommendations = false, playback = false),
      unavailableReason = reason,
  )

  override fun loadRecommendations(request: VideoPageRequest): VideoPage = unavailable()

  override fun searchVideos(query: String, filter: VideoListFilterState, request: VideoPageRequest): VideoPage = unavailable()

  override fun hotSearchKeywords(limit: Int): List<String> = unavailable()

  override fun loadVideoContext(identity: MediaIdentity): VideoContextDetails = unavailable()

  override fun loadRelatedVideos(identity: MediaIdentity): List<Recommendation> = unavailable()

  override fun resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource = unavailable()

  override fun danmakuSource(identity: MediaIdentity): DanmakuDataSource = unavailable()

  private fun unavailable(): Nothing = throw PlaybackProviderException(checkNotNull(descriptor.unavailableReason))
}
