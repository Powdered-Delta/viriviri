package com.m0e_n00b.viriviri

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

@Composable
private fun avatarImage(app: ViriViriAppState, normalizedUrl: String?, retryAttempt: Int = 0): ThumbnailState? {
  val images by app.avatars.states.collectAsState()
  DisposableEffect(normalizedUrl, retryAttempt) {
    val release = app.avatars.acquire(normalizedUrl)
    onDispose { release() }
  }
  return images[normalizedUrl]
}

@Composable
internal fun AccountAvatarButton(app: ViriViriAppState, tint: Color, onClick: () -> Unit) {
  val account = app.accountController?.state?.collectAsState()?.value?.account
  val image = avatarImage(app, normalizedThumbnailUrl(account?.avatarUrl))
  com.m0e_n00b.spatialworkbench.compose.WorkbenchIconHint("我的主页") {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp).semantics { contentDescription = "我的主页" }) {
      if (account != null && image is ThumbnailState.Ready) {
        Image(image.bitmap.asImageBitmap(), null,
            Modifier.size(30.dp).clip(CircleShape).border(1.dp, tint.copy(alpha = 0.85f), CircleShape),
            contentScale = ContentScale.Crop)
      } else {
        Icon(Icons.Default.Person, null, tint = tint, modifier = Modifier.size(24.dp))
      }
    }
  }
}

@Composable
internal fun UserAvatar(appState: ViriViriAppState, url: String?, name: String?, palette: CinemaPalette,
    modifier: Modifier = Modifier.size(48.dp)) {
  val normalized = normalizedThumbnailUrl(url)
  var attempt by remember(normalized) { mutableStateOf(0) }
  val image = avatarImage(appState, normalized, attempt)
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
    onOpen: (() -> Unit)? = null, inlineFollow: Boolean = false) {
  if (!appState.supports(PlatformFeature.CREATOR_PROFILES)) return
  val state by appState.state.collectAsState()
  val context by appState.videoContext.collectAsState()
  val selected = state.selected
  val creator = context.takeIf { it.identity == selected?.identity }?.details?.creator
      ?: selected?.creatorIdentity?.let { CreatorProfile(it, selected.authorName, selected.authorAvatarUrl) }
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val author: @Composable (Modifier) -> Unit = { modifier ->
    Row(modifier.clickable(enabled = creator != null) {
      val latest = appState.state.value.selected
      val latestCreator = appState.videoContext.value.takeIf { it.identity == latest?.identity }?.details?.creator
          ?: latest?.creatorIdentity?.let { CreatorProfile(it, latest.authorName, latest.authorAvatarUrl) }
      if (selected?.identity == latest?.identity && creator?.identity == latestCreator?.identity) {
        if (onOpen != null) onOpen() else appState.openSelectedCreator()
      }
    }.padding(8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      UserAvatar(appState, creator?.avatarUrl, creator?.name ?: selected?.authorName, palette)
      Column {
        Text(creator?.name ?: selected?.authorName ?: "未知作者", color = style.text,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (creator != null) "查看作者主页" else if (context.loadingDetails) "正在加载作者信息…" else "作者信息暂不可用",
            color = style.secondaryText)
      }
    }
  }
  val follow: @Composable () -> Unit = {
    creator?.let { displayed ->
      appState.legacyCreatorUid(displayed.identity)?.let { uid ->
        FollowButton(appState, uid, palette) {
          val current = appState.state.value
          val latest = current.selected
          val currentCreator = appState.videoContext.value.takeIf { it.identity == latest?.identity }?.details?.creator?.identity ?: latest?.creatorIdentity
          !current.profileOpen && !current.accountOpen && !current.engagementOpen && latest?.identity == selected?.identity && currentCreator == displayed.identity
        }
      }
    }
  }
  Column(Modifier.fillMaxWidth().padding(8.dp)) {
    if (inlineFollow) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        author(Modifier.weight(1f))
        follow()
      }
    } else {
      author(Modifier.fillMaxWidth())
      follow()
    }
    if (creator == null && context.detailsError != null && appState.supports(PlatformFeature.DETAILS)) {
      TextButton(onClick = appState::retryVideoContext) { Text("重试作者信息", color = style.text) }
    }
  }
}

@Composable
internal fun UserProfileScreen(appState: ViriViriAppState, palette: CinemaPalette,
    onVideoSelected: (() -> Unit)? = null, nativeActions: (@Composable () -> Unit)? = null, onOpenHistory: (() -> Unit)? = null) {
  if (!appState.supports(PlatformFeature.CREATOR_PROFILES)) {
    Text("当前平台不支持作者主页")
    return
  }
  val state by appState.userProfiles.state.collectAsState()
  val account = appState.accountController?.state?.collectAsState()?.value
  val legacyUid = state.creator?.let(appState::legacyCreatorUid)
  val ownerAccount = account?.account?.takeIf { it.uid == legacyUid }
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val identity = state.identity
  key(identity) {
    val list = rememberLazyListState(state.scroll.firstVisibleItemIndex, state.scroll.firstVisibleItemScrollOffset)
    var view by remember { mutableStateOf<UserProfileView?>(null) }
    var restored by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle, identity) {
      fun release() {
        view?.let { current ->
          // The departing host owns the final write; its late disposal cannot release a newer host.
          if (restored && list.layoutInfo.totalItemsCount > 0) {
            appState.userProfiles.saveScroll(current,
                ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
          }
          appState.userProfiles.releaseView(current)
        }
        view = null
        restored = false
      }
      fun synchronize() {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          if (view == null) view = appState.userProfiles.claimView(identity)
        } else release()
      }
      val observer = LifecycleEventObserver { _, _ -> synchronize() }
      lifecycle.addObserver(observer)
      synchronize()
      onDispose {
        lifecycle.removeObserver(observer)
        release()
      }
    }
    val claimedView = view
    val currentView = claimedView.takeIf { restored }
    LaunchedEffect(list, claimedView) {
      val current = claimedView ?: return@LaunchedEffect
      // Do not publish the new host's unmeasured/default position over the retained position.
      snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > 0 }
      val position = appState.userProfiles.scrollFor(current) ?: return@LaunchedEffect
      list.scrollToItem(position.firstVisibleItemIndex, position.firstVisibleItemScrollOffset)
      if (!appState.userProfiles.isCurrentView(current)) return@LaunchedEffect
      restored = true
      snapshotFlow { ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
          .distinctUntilChanged().collect { appState.userProfiles.saveScroll(current, it) }
    }
    val close = {
      if (currentView != null && appState.userProfiles.isCurrentView(currentView)) {
        appState.userProfiles.saveScroll(currentView,
            ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
      }
      if (appState.userProfiles.state.value.identity == identity) appState.closeUserProfile()
    }
    HostBackHandler(onBack = close)
    Surface(color = style.surface, modifier = Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().padding(if (nativeActions == null) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", style, onClick = close)
          Text(if (nativeActions == null) "用户主页" else if (ownerAccount != null) "我的主页" else "UP 主资料", modifier = Modifier.weight(1f), color = style.text, fontWeight = FontWeight.Bold)
          if (ownerAccount != null && onOpenHistory != null) {
            PanelIconButton(Icons.Default.History, "观看历史", style, onClick = onOpenHistory)
          }
          if (ownerAccount != null) TextButton(onClick = {
            if (currentView != null && appState.userProfiles.isCurrentView(currentView)) {
              appState.userProfiles.saveScroll(currentView,
                  ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
              if (nativeActions != null) appState.manageOwnProfile(ownerAccount.uid) else appState.openAccountWorkspace()
            }
          }) { Text("账号管理", color = style.text) }
          nativeActions?.invoke()
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          item(key = "profile") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(appState, state.profile?.avatarUrl, state.profile?.name, palette, Modifier.size(72.dp))
                Column {
                  Text(state.profile?.name ?: "用户 ${state.creator?.creatorId.orEmpty()}", color = style.text, fontWeight = FontWeight.Bold)
                  Text("${if (legacyUid != null) "UID" else "ID"} ${state.creator?.creatorId.orEmpty()}", color = style.secondaryText)
                }
              }
              val badges = listOfNotNull(state.profile?.level?.let { "等级 $it" },
                  state.profile?.membershipLabel ?: ownerAccount?.takeIf { it.vip }?.let { "大会员" })
              if (badges.isNotEmpty()) Text(badges.joinToString(" · "), color = style.secondaryText)
              if (ownerAccount != null && nativeActions != null) {
                val privateStats = listOfNotNull(
                    ownerAccount.coins?.let { "硬币 " + java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() },
                    ownerAccount.experience?.let { "经验 $it" + (ownerAccount.nextLevelExperience?.let { next -> " / $next" } ?: "") })
                if (privateStats.isNotEmpty()) Text(privateStats.joinToString(" · "), color = style.text)
              }
              if (legacyUid != null && ownerAccount == null) FollowButton(appState, legacyUid, palette) {
                val current = appState.state.value
                current.profileOpen && !current.accountOpen && !current.engagementOpen &&
                    appState.userProfiles.state.value.identity == identity && appState.userProfiles.state.value.creator == state.creator
              }
              state.profile?.biography?.let { Text(it, color = style.text) }
              state.profile?.verification?.let { Text("认证 · $it", color = style.secondaryText) }
              val stats = listOfNotNull(
                  state.profile?.followingCount?.let { "关注 $it" }, state.profile?.followers?.let { "粉丝 $it" },
                  state.profile?.receivedLikes?.let { "获赞 $it" }, state.profile?.uploadCount?.let { "投稿 $it" })
              if (stats.isNotEmpty()) Text(stats.joinToString(" · "), color = style.secondaryText)
              if (state.loadingProfile) Text("正在加载资料…", color = style.secondaryText)
              state.profileError?.let {
                Text(it, color = style.secondaryText)
                TextButton(onClick = { currentView?.let(appState.userProfiles::retryProfile) }) { Text("重试资料", color = style.text) }
              }
              Text("视频投稿", color = style.text, fontWeight = FontWeight.Bold)
              if (state.firstPage > 1) TextButton(onClick = { currentView?.let { if (state.canLoadPrevious) appState.userProfiles.loadPrevious(it) else appState.userProfiles.loadFirstPage(it) } },
                  enabled = currentView != null && !state.loadingUploads && !state.uploadsPaused && state.uploadsError == null) {
                Text(if (state.canLoadPrevious) "加载前一页（当前从第 ${state.firstPage} 页开始）" else "更早游标已释放，返回第一页", color = style.text)
              }
            }
          }
          items(state.videos, key = { it.identity.stableKey }) { video ->
            ProfileUploadRow(video, appState, palette) {
              if (currentView != null && appState.selectProfileVideo(currentView, video,
                  ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))) {
                onVideoSelected?.invoke()
              }
            }
          }
          item(key = "pagination") {
            Column {
              if (state.loadingUploads) Text("正在加载投稿…", color = style.secondaryText)
              else if (state.uploadsPaused) {
                Text("投稿加载已暂停，已保留播放前的位置。", color = style.secondaryText)
                TextButton(onClick = { currentView?.let(appState.userProfiles::retryUploads) }) {
                  Text("继续加载第 ${state.failedPage} 页", color = style.text)
                }
              } else if (state.uploadsError != null) {
                Text(state.uploadsError!!, color = style.secondaryText)
                TextButton(onClick = { currentView?.let(appState.userProfiles::retryUploads) }) { Text("重试投稿", color = style.text) }
              } else if (state.videos.isEmpty() && !state.hasMore) Text("暂无可播放的视频投稿", color = style.secondaryText)
              else if (state.hasMore) TextButton(onClick = { currentView?.let(appState.userProfiles::loadMore) }) { Text("加载更多", color = style.text) }
              else Text("已到最后一页", color = style.secondaryText)
              if (state.uploadsError != null || state.uploadsPaused) {
                TextButton(onClick = { currentView?.let(appState.userProfiles::loadFirstPage) },
                    enabled = currentView != null && !state.loadingUploads) {
                  Text("重新加载第一页", color = style.text)
                }
              }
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
