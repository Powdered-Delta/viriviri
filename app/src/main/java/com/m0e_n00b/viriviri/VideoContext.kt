package com.m0e_n00b.viriviri

internal data class VideoPart(
    val identity: MediaIdentity,
    val number: Int,
    val title: String,
    val durationSeconds: Int?,
    val videoUrl: String,
    /** Optional Bilibili legacy metadata. Common selection uses identity.partId instead. */
    val contentId: Long? = null,
) {
  init {
    require(identity.partId != null) { "A video part must have an opaque partId" }
    require(number > 0) { "Part number must be positive" }
  }
  val partId: String get() = requireNotNull(identity.partId)
}

internal data class VideoCollectionSection(val title: String, val videos: List<Recommendation>)
internal data class VideoContextDetails(
    val parts: List<VideoPart> = emptyList(),
    val collectionTitle: String? = null,
    val sections: List<VideoCollectionSection> = emptyList(),
    val creator: CreatorProfile? = null,
    /** Optional Bilibili legacy engagement metadata; not a generic content identity. */
    val aid: Long? = null,
    val coinLimit: Int? = null,
    val description: String? = null,
    val publishedAt: Long? = null,
    val views: Long? = null,
    val danmaku: Long? = null,
    val likes: Long? = null,
    val coins: Long? = null,
    val favorites: Long? = null,
    /** Optional legacy copyright classification. Absence never implies an account capability. */
    val copyright: Int? = null,
)
internal data class VideoContextState(
    val identity: MediaIdentity? = null,
    val details: VideoContextDetails = VideoContextDetails(),
    val related: List<Recommendation> = emptyList(),
    val loadingDetails: Boolean = false,
    val loadingRelated: Boolean = false,
    val detailsError: String? = null,
    val relatedError: String? = null,
    // Retained for same-video retries; empty lists alone never establish a successful load.
    val detailsLoaded: Boolean = false,
) {
  val videoId: String? get() = identity?.videoId
}

internal enum class ContextTab(val label: String) {
  COLLECTION("合集"),
  RELATED("相关视频"),
  COMMENTS("评论"),
}

internal fun contextTabs(
    supportsDetails: Boolean,
    supportsRelated: Boolean,
    includeComments: Boolean,
    collectionKnownEmpty: Boolean,
): List<ContextTab> = buildList {
  if (supportsDetails && (!collectionKnownEmpty || !supportsRelated)) add(ContextTab.COLLECTION)
  if (supportsRelated) add(ContextTab.RELATED)
  if (includeComments) add(ContextTab.COMMENTS)
  if (isEmpty()) add(ContextTab.COLLECTION)
}

internal fun selectedContextTab(
    tabs: List<ContextTab>,
    selection: ContextTab?,
    default: ContextTab,
    commentsOpen: Boolean,
): ContextTab = when {
  commentsOpen && ContextTab.COMMENTS in tabs -> ContextTab.COMMENTS
  selection != null && selection in tabs -> selection
  default in tabs -> default
  else -> tabs.first()
}

/** Default selection highlights the first part, but never a part owned by another video/platform. */
internal fun Recommendation.matchesPart(part: VideoPart): Boolean =
    identity.videoIdentity() == part.identity.videoIdentity() &&
        (partId?.let { it == part.partId } ?: (part.number == 1))

internal fun Recommendation.withPart(part: VideoPart): Recommendation {
  require(identity.videoIdentity() == part.identity.videoIdentity()) { "Part belongs to another video" }
  return copy(
      partId = part.partId,
      contentId = part.contentId,
      partNumber = part.number,
      partTitle = part.title,
      durationSeconds = part.durationSeconds,
      videoUrl = part.videoUrl,
  )
}
