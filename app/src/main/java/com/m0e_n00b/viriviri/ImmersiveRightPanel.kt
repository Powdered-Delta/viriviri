package com.m0e_n00b.viriviri

import androidx.compose.foundation.selection.selectableGroup
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSelectionTab
import androidx.compose.ui.draw.clip
import androidx.compose.material.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaBadge
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaCard
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelShell
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText

/** W3 contextTabs + playlistList: presentation only; AppState owns selection and requests. */
@Composable
internal fun ImmersiveRightPanel(
    appState: ViriViriAppState,
    native: Boolean = false,
    includeComments: Boolean = true,
) {
  val state by appState.state.collectAsState()
  val context by appState.videoContext.collectAsState()
  val thumbnails by appState.thumbnailStates.collectAsState()
  val selected = state.selected
  // Keep a proven same-BV default during retries; initial loading/failure cannot imply empty.
  val detailsKnown = selected != null && context.identity == selected.identity && context.detailsLoaded
  val hasCollectionContent = context.details.parts.size > 1 ||
      context.details.sections.any { it.videos.isNotEmpty() }
  val playbackMode = state.collectionPlaybackMode
  val tabKey = selected?.identity?.videoIdentity()
  var tabSelection by rememberSaveable(tabKey) { mutableStateOf<ContextTab?>(null) }
  val hasComments = native && includeComments && appState.supports(PlatformFeature.LEGACY_INTERACTIONS)
  val supportsDetails = appState.supports(PlatformFeature.DETAILS)
  val supportsRelated = appState.supports(PlatformFeature.RELATED)
  val tabs = contextTabs(supportsDetails, supportsRelated, hasComments, detailsKnown && !hasCollectionContent)
  val defaultTab = if (appState.isRelatedSequenceActive) ContextTab.RELATED else ContextTab.COLLECTION
  val tab = selectedContextTab(tabs, tabSelection, defaultTab, hasComments && state.engagementOpen)
  val engagement = if (hasComments) appState.engagement?.state?.collectAsState()?.value else null
  LaunchedEffect(tab, engagement?.identity, state.accountOpen, state.profileOpen) {
    if (tab == ContextTab.COMMENTS && !state.engagementOpen && !state.accountOpen && !state.profileOpen) {
      engagement?.identity?.let { appState.openEngagement(it, EngagementMode.COMMENTS) }
    }
  }
  val collectionScroll = rememberSaveable(tabKey, saver = LazyListState.Saver) { LazyListState() }
  val relatedScroll = rememberSaveable(tabKey, saver = LazyListState.Saver) { LazyListState() }
  val tokens = LocalWorkbenchTheme.current
  val style = tokens.panel
  val showPlaybackModes = selected != null &&
      ((tab == ContextTab.COLLECTION && detailsKnown && hasCollectionContent) ||
          (tab == ContextTab.RELATED && context.identity == selected.identity && context.related.isNotEmpty()))
  WorkbenchPanelShell(style = style) {
    Column(
        Modifier.fillMaxWidth().padding(
            start = tokens.cardInset, top = tokens.cardInset, end = tokens.cardInset,
        ),
        verticalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing),
    ) {
      if (tabs.size == 1) {
        Text(tab.label, color = style.text, style = MaterialTheme.typography.subtitle2,
            modifier = Modifier.padding(
                start = tokens.cardDetailSpacing, end = tokens.cardDetailSpacing, bottom = tokens.cardInset,
            ))
      } else {
        Row(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing)) {
          tabs.forEach { entry ->
            WorkbenchSelectionTab(
                label = entry.label,
                selected = tab == entry,
                style = style,
                modifier = Modifier.weight(1f),
                labelInset = tokens.cardDetailSpacing,
                onClick = {
                  tabSelection = entry
                  if (native && includeComments && entry != ContextTab.COMMENTS) appState.hideEngagement()
                },
            )
          }
        }
      }
      if (showPlaybackModes) {
        Row(Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(tokens.cardDetailSpacing)) {
          CollectionPlaybackMode.entries.forEach { mode ->
            WorkbenchSelectionTab(
                label = mode.label,
                selected = playbackMode == mode,
                onClick = { appState.selectCollectionPlaybackMode(mode, related = tab == ContextTab.RELATED) },
                modifier = Modifier.weight(1f),
                labelInset = tokens.cardDetailSpacing,
                style = style,
            )
          }
        }
      }
      Divider(color = style.border.copy(alpha = tokens.dividerOpacity))
    }
    if (selected == null) {
      Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        WorkbenchSecondaryText("选择视频后查看分P、合集和相关推荐")
      }
    } else if (tab == ContextTab.COMMENTS) {
      if (state.engagementOpen) EngagementScreen(appState, LocalWorkbenchTheme.current.palette, inline = true)
      else if (context.loadingDetails) ContextStatus("正在加载评论…")
      else ContextStatus(context.detailsError ?: "视频评论暂不可用", appState::retryVideoContext)
    } else {
      // Separate both lazy identity and scroll state: tab changes must not reuse item anchors.
      key(tab) {
        LazyColumn(state = if (tab == ContextTab.COLLECTION) collectionScroll else relatedScroll,
            modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
          if (state.isResolvingPlayback || state.error != null) {
            item("playback-status") {
              ContextStatus(
                  if (state.isResolvingPlayback) "正在加载视频…" else state.error.orEmpty(),
                  retry = if (state.isResolvingPlayback) null else appState::retrySelectedVideo)
            }
          }
          if (!appState.supports(if (tab == ContextTab.COLLECTION) PlatformFeature.DETAILS else PlatformFeature.RELATED)) {
            item { ContextStatus(if (tab == ContextTab.COLLECTION) "当前平台不支持详情和选集" else "当前平台不支持相关视频") }
          } else if (context.identity != selected.identity) {
            item { ContextStatus("正在加载…") }
          } else if (tab == ContextTab.COLLECTION) {
            if (context.loadingDetails) item("loading") { ContextStatus("正在加载选集…") }
            context.detailsError?.let { error ->
              item("error") { ContextStatus(error, appState::retryVideoContext) }
            }
            if (context.details.parts.size > 1) {
              item("parts-title") { ContextSectionTitle("分P · ${context.details.parts.size}") }
              items(context.details.parts, key = { "part:${it.identity.stableKey}" }) { part ->
                RequestContextThumbnail(appState, selected.coverUrl, thumbnails)
                ContextVideoRow(
                    title = "P${part.number}  ${part.title}", duration = part.durationSeconds,
                    thumbnail = thumbnails[normalizedThumbnailUrl(selected.coverUrl)],
                    selected = selected.matchesPart(part),
                    onRetryThumbnail = { appState.requestThumbnail(selected.coverUrl, retryFailed = true) },
                    onClick = { appState.selectContextPart(part.identity, selected.identity) })
              }
            }
            context.details.collectionTitle?.let { title ->
              item("collection-title") {
                ContextSectionTitle("$title · ${context.details.sections.sumOf { it.videos.size }}集")
              }
            }
            context.details.sections.forEachIndexed { index, section ->
              if (context.details.sections.size > 1 && section.title.isNotBlank()) {
                item("section:$index") { ContextSectionTitle("${section.title} · ${section.videos.size}集") }
              }
              items(section.videos, key = { "collection:$index:${it.identity.stableKey}" }) { video ->
                RequestContextThumbnail(appState, video.coverUrl, thumbnails)
                ContextRecommendationRow(video, thumbnails[normalizedThumbnailUrl(video.coverUrl)],
                    selected = selected.identity == video.identity,
                    onRetryThumbnail = { appState.requestThumbnail(video.coverUrl, retryFailed = true) }) {
                  appState.selectContextVideo(video, selected.identity)
                }
              }
            }
            if (detailsKnown && !context.loadingDetails && context.detailsError == null &&
                !hasCollectionContent) {
              item("empty") { ContextStatus("当前视频为单P，暂无合集") }
            }
          } else {
            if (context.loadingRelated) item("loading") { ContextStatus("正在加载相关推荐…") }
            context.relatedError?.let { error ->
              item("error") { ContextStatus(error, appState::retryVideoContext) }
            }
            items(context.related, key = { it.identity.stableKey }) { video ->
              RequestContextThumbnail(appState, video.coverUrl, thumbnails)
              ContextRecommendationRow(video, thumbnails[normalizedThumbnailUrl(video.coverUrl)],
                  onRetryThumbnail = { appState.requestThumbnail(video.coverUrl, retryFailed = true) }) {
                appState.selectContextVideo(video, selected.identity, fromRelated = true)
              }
            }
            if (!context.loadingRelated && context.relatedError == null && context.related.isEmpty()) {
              item("empty") { ContextStatus("暂无相关推荐") }
            }
          }
        }
      }
    }
  }
}

/** Re-entering a lazy row also repairs a UI snapshot/cache miss. No work per recomposition. */
@Composable
private fun RequestContextThumbnail(
    appState: ViriViriAppState,
    coverUrl: String?,
    thumbnails: Map<String, ThumbnailState>,
) {
  val url = normalizedThumbnailUrl(coverUrl)
  val missing = thumbnails[url] == null
  LaunchedEffect(url, missing) { if (missing) appState.requestThumbnail(url) }
}

/** Both related and collection results expose enough context to choose a video. */
@Composable
private fun ContextRecommendationRow(
    video: Recommendation,
    thumbnail: ThumbnailState?,
    selected: Boolean = false,
    onRetryThumbnail: () -> Unit,
    onClick: () -> Unit,
) {
  val style = LocalWorkbenchTheme.current.panel
  WorkbenchMediaCard(112.dp, 63.dp, onClick,
      modifier = Modifier.padding(bottom = LocalWorkbenchTheme.current.cardDetailSpacing).heightIn(min = 88.dp),
      style = style, selected = selected, thumbnail = {
        ContextThumbnail(thumbnail, normalizedThumbnailUrl(video.coverUrl) != null, onRetryThumbnail)
      video.durationSeconds?.takeIf { it > 0 }?.let { duration ->
          WorkbenchMediaBadge(formatTransportTimecode(duration * 1000L))
        }
      }) {
      Text(video.title, color = style.text, fontSize = 14.sp, lineHeight = 19.sp,
          fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
      Text("${if (selected) "正在播放 · " else ""}UP · ${video.authorName.takeUnless { it.isBlank() || it == "Unknown author" } ?: "未知UP主"}",
          color = style.secondaryText, fontSize = 12.sp, maxLines = 1,
          overflow = TextOverflow.Ellipsis)
      Text("${formatMetric(video.viewCount, "播放")} · ${formatMetric(video.danmakuCount, "弹幕")}",
          color = style.secondaryText, fontSize = 11.sp, maxLines = 1,
          overflow = TextOverflow.Ellipsis)
  }
}

@Composable
private fun ContextThumbnail(state: ThumbnailState?, hasCover: Boolean, onRetry: () -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  when (state) {
    is ThumbnailState.Ready -> Image(state.bitmap.asImageBitmap(), null,
        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    ThumbnailState.Failed -> Box(Modifier.fillMaxSize().clickable(onClickLabel = "重试封面", onClick = onRetry),
        contentAlignment = Alignment.Center) {
      Text("封面失败\n点击重试", color = style.secondaryText, fontSize = 10.sp)
    }
    else -> Text(if (hasCover) "加载中…" else "暂无封面",
        color = style.secondaryText, fontSize = 10.sp)
  }
}

@Composable
private fun ContextSectionTitle(title: String) {
  Text(title, color = LocalWorkbenchTheme.current.panel.secondaryText, fontSize = 12.sp,
      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), maxLines = 2,
      overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ContextStatus(text: String, retry: (() -> Unit)? = null) {
  Column(Modifier.fillMaxWidth().padding(8.dp)) {
    WorkbenchSecondaryText(text)
    retry?.let { TextButton(onClick = it) { Text("重试") } }
  }
}

@Composable
private fun ContextVideoRow(
    title: String,
    duration: Int?,
    thumbnail: ThumbnailState?,
    selected: Boolean,
    onRetryThumbnail: () -> Unit,
    onClick: () -> Unit,
) {
  val style = LocalWorkbenchTheme.current.panel
  Row(modifier = Modifier.fillMaxWidth().height(56.dp).clip(MaterialTheme.shapes.medium)
      .background(if (selected) style.surfaceStrong else style.surface)
      .clickable(onClick = onClick).padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(48.dp).background(style.border), contentAlignment = Alignment.Center) {
      ContextThumbnail(thumbnail, thumbnail != null, onRetryThumbnail)
    }
    Text(title, color = style.text, fontSize = 13.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1,
        overflow = TextOverflow.Ellipsis)
    Text(duration?.let { formatTransportTimecode(it * 1000L) } ?: "--:--",
        color = style.secondaryText, fontSize = 10.sp)
  }
  Spacer(Modifier.height(2.dp))
}
