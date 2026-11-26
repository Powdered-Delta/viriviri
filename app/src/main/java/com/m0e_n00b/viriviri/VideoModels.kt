package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.ContentAccess

/** Provider-owned opaque keys. Never parse these keys or omit the platform from a cache key. */
data class MediaIdentity(
    val platformId: String,
    val videoId: String,
    val partId: String? = null,
) {
  init {
    require(platformId.isNotBlank()) { "platformId must not be blank" }
    require(videoId.isNotBlank()) { "videoId must not be blank" }
    require(partId == null || partId.isNotBlank()) { "partId must be null or non-blank" }
  }

  fun videoIdentity(): MediaIdentity = copy(partId = null)
}

data class CreatorIdentity(val platformId: String, val creatorId: String) {
  init {
    require(platformId.isNotBlank()) { "platformId must not be blank" }
    require(creatorId.isNotBlank()) { "creatorId must not be blank" }
  }
}

/** Public profile data, not an account/session or a Bilibili login DTO. */
internal data class CreatorProfile(
    val identity: CreatorIdentity,
    val name: String? = null,
    val avatarUrl: String? = null,
    val biography: String? = null,
    val verification: String? = null,
    val level: Int? = null,
    val followers: Long? = null,
    val uploadCount: Long? = null,
    val followingCount: Long? = null,
    val receivedLikes: Long? = null,
    val membershipLabel: String? = null,
)

/**
 * Shared content presentation. Providers populate the opaque keys even when they also supply legacy
 * metadata. contentId/authorUid are optional Bilibili compatibility metadata for existing account
 * actions; they are not identities and are never required by another platform. The bilibili default
 * preserves older Bilibili card constructors; every other adapter must supply its own platformId.
 */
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
    val platformId: String = "bilibili",
    val partId: String? = null,
    val creatorId: String? = null,
) {
  val identity: MediaIdentity get() = MediaIdentity(platformId, videoId, partId)
  val creatorIdentity: CreatorIdentity? get() = creatorId?.let { CreatorIdentity(platformId, it) }
}

/** Null cursor starts a new query; only the issuing provider interprets a non-null cursor. */
internal data class VideoPageRequest(
    val cursor: String? = null,
    val pageSize: Int = RECOMMENDATION_PAGE_SIZE,
) {
  init {
    require(cursor == null || cursor.isNotBlank()) { "cursor must be null or non-blank" }
    require(pageSize in 1..100) { "pageSize must be between 1 and 100" }
  }
}

/** A null nextCursor is terminal, including short and empty pages. */
internal data class VideoPage(val items: List<Recommendation>, val nextCursor: String? = null)

class PlaybackProviderException(
    message: String,
    cause: Throwable? = null,
    internal val platformMessage: String? = null,
) : Exception(message, cause)

internal fun normalizeSearchQuery(query: String): String = query.trim().replace(Regex("\\s+"), " ")
