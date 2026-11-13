package com.m0e_n00b.viriviri

internal const val RECOMMENDATION_PAGE_SIZE = 20

/** Actual state transition shared by initial recommendation/search pages and their append path. */
internal fun ViriViriUiState.applyVideoPage(
    response: VideoPage,
    requestCursor: String? = null,
    reset: Boolean = false,
): ViriViriUiState {
  val merged = mergeRecommendationPage(if (reset) emptyList() else recommendations, response.items)
  val visited = (if (reset) emptySet() else loadedPageCursors) + listOfNotNull(requestCursor)
  // Page length has no protocol meaning. Repeated cursors are invalid; empty/duplicate pages
  // with a fresh cursor pause automatic prefetch but remain explicitly continuable.
  val looping = response.nextCursor != null && response.nextCursor in visited
  val next = response.nextCursor?.takeUnless { looping }
  return copy(
      recommendations = merged.recommendations,
      isLoading = false,
      isLoadingNextPage = false,
      canLoadMore = next != null,
      nextCursor = next,
      loadedPageCursors = visited,
      paginationPaused = next != null && merged.addedCount == 0,
      paginationError = if (looping) "平台返回重复分页游标，请刷新列表" else null,
  )
}

/** A failed cursor may be retried explicitly, never by the near-end effect on every loading flip. */
internal fun ViriViriUiState.canRequestNextVideoPage(retryFailed: Boolean = false): Boolean =
    !isLoading && !isLoadingNextPage && canLoadMore && nextCursor != null &&
        nextCursor !in loadedPageCursors && ((!paginationPaused && paginationError == null) || retryFailed)

internal data class RecommendationPageMerge(
    val recommendations: List<Recommendation>,
    val addedCount: Int,
    val canLoadMore: Boolean,
)

internal fun mergeRecommendationPage(
    existing: List<Recommendation>,
    incoming: List<Recommendation>,
    pageSize: Int = RECOMMENDATION_PAGE_SIZE,
): RecommendationPageMerge {
  val seenIdentities = existing.mapTo(mutableSetOf()) { it.identity }
  val appended = incoming.filter { seenIdentities.add(it.identity) }
  return RecommendationPageMerge(
      recommendations = existing + appended,
      addedCount = appended.size,
      canLoadMore = incoming.size >= pageSize && appended.isNotEmpty(),
  )
}
