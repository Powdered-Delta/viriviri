package com.m0e_n00b.viriviri

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun UserAvatar(appState: ViriViriAppState, url: String?, name: String?, palette: CinemaPalette,
    modifier: Modifier = Modifier.size(48.dp)) {
  val images by appState.avatars.states.collectAsState()
  val normalized = normalizedThumbnailUrl(url)
  val image = images[normalized]
  var attempt by remember(normalized) { mutableStateOf(0) }
  DisposableEffect(normalized, attempt) {
    val release = appState.avatars.acquire(normalized)
    onDispose { release() }
  }
  val style = WorkbenchPanelStyle.fromPalette(palette)
  Box(modifier.clip(CircleShape).background(style.surface).clickable(enabled = image == ThumbnailState.Failed) {
    appState.avatars.retry(normalized)
    attempt++
  }, contentAlignment = Alignment.Center) {
    when (image) {
      is ThumbnailState.Ready -> Image(image.bitmap.asImageBitmap(), "${name ?: "用户"}的头像",
          Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      ThumbnailState.Loading -> CircularProgressIndicator(Modifier.size(20.dp), color = style.text, strokeWidth = 2.dp)
      else -> Text(if (image == ThumbnailState.Failed) "重试" else "用户", color = style.text)
    }
  }
}

@Composable
internal fun CreatorProfileEntry(appState: ViriViriAppState, palette: CinemaPalette = CinemaPalette.DARK,
    onOpen: (() -> Unit)? = null) {
  val state by appState.state.collectAsState()
  val context by appState.videoContext.collectAsState()
  val selected = state.selected
  val creator = context.takeIf { it.videoId == selected?.videoId }?.details?.creator
      ?: selected?.authorUid?.let { UserProfile(it, selected.authorName, selected.authorAvatarUrl) }
  val style = WorkbenchPanelStyle.fromPalette(palette)
  Column(Modifier.fillMaxWidth().padding(8.dp)) {
    Row(Modifier.fillMaxWidth().clickable(enabled = creator != null) {
      if (onOpen != null) onOpen() else appState.openSelectedCreator()
    }.padding(8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      UserAvatar(appState, creator?.avatarUrl, creator?.name ?: selected?.authorName, palette)
      Column {
        Text(creator?.name ?: selected?.authorName ?: "未知作者", color = style.text)
        Text(if (creator != null) "查看 UP 主页" else if (context.loadingDetails) "正在加载 UP 信息…" else "UP 信息暂不可用",
            color = style.secondaryText)
      }
    }
    if (creator == null && context.detailsError != null) {
      TextButton(onClick = appState::retryVideoContext) { Text("重试 UP 信息", color = style.text) }
    }
  }
}

@Composable
internal fun UserProfileScreen(appState: ViriViriAppState, palette: CinemaPalette,
    onVideoSelected: (() -> Unit)? = null) {
  val state by appState.userProfiles.state.collectAsState()
  val style = WorkbenchPanelStyle.fromPalette(palette)
  BackHandler(onBack = appState::closeUserProfile)
  Surface(color = style.surface, modifier = Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = appState::closeUserProfile) { Text("返回", color = style.text) }
        Text("用户主页", color = style.text, fontWeight = FontWeight.Bold)
      }
      key(state.uid, state.windowRevision) {
        val list = rememberLazyListState(state.scroll.firstVisibleItemIndex, state.scroll.firstVisibleItemScrollOffset)
        LaunchedEffect(list, state.uid) {
          snapshotFlow { ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
              .distinctUntilChanged().collect { appState.userProfiles.saveScroll(state.uid, it) }
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          item(key = "profile") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(appState, state.profile?.avatarUrl, state.profile?.name, palette, Modifier.size(72.dp))
                Column {
                  Text(state.profile?.name ?: "用户 ${state.uid}", color = style.text, fontWeight = FontWeight.Bold)
                  Text("UID ${state.uid}", color = style.secondaryText)
                  state.profile?.level?.let { Text("等级 $it", color = style.secondaryText) }
                }
              }
              state.profile?.biography?.let { Text(it, color = style.text) }
              state.profile?.verification?.let { Text(it, color = style.secondaryText) }
              val stats = listOfNotNull(state.profile?.followers?.let { "粉丝 $it" }, state.profile?.uploadCount?.let { "投稿 $it" })
              if (stats.isNotEmpty()) Text(stats.joinToString(" · "), color = style.secondaryText)
              if (state.loadingProfile) Text("正在加载资料…", color = style.secondaryText)
              state.profileError?.let {
                Text(it, color = style.secondaryText)
                TextButton(onClick = appState.userProfiles::retryProfile) { Text("重试资料", color = style.text) }
              }
              Text("视频投稿", color = style.text, fontWeight = FontWeight.Bold)
              if (state.firstPage > 1) TextButton(onClick = appState.userProfiles::loadPrevious, enabled = !state.loadingUploads) {
                Text("加载前一页（当前从第 ${state.firstPage} 页开始）", color = style.text)
              }
            }
          }
          items(state.videos, key = { it.videoId }) { video ->
            ProfileUploadRow(video, appState, palette) {
              appState.selectProfileVideo(video, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
              onVideoSelected?.invoke()
            }
          }
          item(key = "pagination") {
            Column {
              if (state.loadingUploads) Text("正在加载投稿…", color = style.secondaryText)
              else if (state.uploadsError != null) {
                Text(state.uploadsError!!, color = style.secondaryText)
                TextButton(onClick = appState.userProfiles::retryUploads) { Text("重试投稿", color = style.text) }
              } else if (state.videos.isEmpty() && !state.hasMore) Text("暂无可播放的视频投稿", color = style.secondaryText)
              else if (state.hasMore) TextButton(onClick = appState.userProfiles::loadMore) { Text("加载更多", color = style.text) }
              else Text("已到最后一页", color = style.secondaryText)
              if (state.pages.size >= 5) Text("保留最近浏览的 5 页；可加载前一页或继续浏览。", color = style.secondaryText)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ProfileUploadRow(video: Recommendation, appState: ViriViriAppState, palette: CinemaPalette, onClick: () -> Unit) {
  val images by appState.thumbnailStates.collectAsState()
  val url = normalizedThumbnailUrl(video.coverUrl)
  val image = images[url]
  LaunchedEffect(url, image == null) { if (image == null) appState.requestThumbnail(url) }
  val style = WorkbenchPanelStyle.fromPalette(palette)
  Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(128.dp, 72.dp).background(style.surface), contentAlignment = Alignment.Center) {
      if (image is ThumbnailState.Ready) Image(image.bitmap.asImageBitmap(), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      else Text(if (image == ThumbnailState.Failed) "封面不可用" else "封面", color = style.secondaryText)
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(video.title, color = style.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
      val metrics = listOfNotNull(video.durationSeconds?.let { formatTransportTimecode(it * 1000L) }, video.viewCount?.let { "播放 $it" })
      if (metrics.isNotEmpty()) Text(metrics.joinToString(" · "), color = style.secondaryText)
      if (video.access == com.m0e_n00b.spatialworkbench.core.ContentAccess.CHARGING_EXCLUSIVE) Text("充电专属", color = style.secondaryText)
    }
  }
}
