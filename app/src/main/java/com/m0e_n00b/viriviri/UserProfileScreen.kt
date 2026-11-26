package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaBadge
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaCard
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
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
  val style = LocalWorkbenchTheme.current.panelFor(palette)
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
internal fun CreatorProfileEntry(appState: ViriViriAppState, palette: CinemaPalette = LocalWorkbenchTheme.current.palette,
    onOpen: (() -> Unit)? = null, inlineFollow: Boolean = false) {
  if (!appState.supports(PlatformFeature.CREATOR_PROFILES)) return
  val state by appState.state.collectAsState()
  val context by appState.videoContext.collectAsState()
  val selected = state.selected
  val creator = context.takeIf { it.identity == selected?.identity }?.details?.creator
      ?: selected?.creatorIdentity?.let { CreatorProfile(it, selected.authorName, selected.authorAvatarUrl) }
  val style = LocalWorkbenchTheme.current.panelFor(palette)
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
  val style = LocalWorkbenchTheme.current.panelFor(palette)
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
      if (appState.userProfiles.state.value.identity == identity) {
        appState.inputController.hide()
        appState.closeUserProfile()
      }
    }
    HostBackHandler {
      if (appState.state.value.inputUi.visible) appState.inputController.hide() else close()
    }
    WorkbenchPage(style = style) {
      WorkbenchPageHeader(
          title = when {
            ownerAccount != null -> stringResource(R.string.guest_profile_title)
            nativeActions == null -> "用户主页"
            else -> "UP 主资料"
          },
          style = style,
          leading = { PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", style, onClick = close) },
      ) {
        if (ownerAccount != null && onOpenHistory != null) {
          PanelIconButton(Icons.Default.History, "观看历史", style, onClick = onOpenHistory)
        }
        if (ownerAccount != null) {
          GuestModeProfileButton(appState, account, style)
          PanelIconButton(Icons.Default.Settings, "设置", style, onClick = appState::openPlaybackSettings)
        }
        nativeActions?.invoke()
      }
      if (appState.userProfiles.supportsUploadSearch) {
        ProfileUploadSearchField(appState, state.uploadsQuery, style, currentView) { query, activeView ->
          appState.userProfiles.searchUploads(activeView, query,
              ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
        }
      }
      LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing)) {
        if (state.uploadsQuery.isNotEmpty()) item(key = "query") {
          WorkbenchSecondaryText("「${state.uploadsQuery}」的投稿搜索结果", style)
        }
        if (state.uploadsQuery.isEmpty()) item(key = "profile") {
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
          }
        }
        if (state.firstPage > 1) item(key = "previous") {
          TextButton(onClick = {
            currentView?.let { if (state.canLoadPrevious) appState.userProfiles.loadPrevious(it) else appState.userProfiles.loadFirstPage(it) }
          }, enabled = currentView != null && !state.loadingUploads && !state.uploadsPaused && state.uploadsError == null) {
            Text(if (state.canLoadPrevious) "加载前一页（当前从第 ${state.firstPage} 页开始）" else "更早游标已释放，返回第一页", color = style.text)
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
            } else if (state.videos.isEmpty() && !state.hasMore) {
              Text(if (state.uploadsQuery.isEmpty()) "暂无可播放的视频投稿" else "没有找到匹配的投稿", color = style.secondaryText)
            } else if (state.hasMore) TextButton(onClick = { currentView?.let(appState.userProfiles::loadMore) }) { Text("加载更多", color = style.text) }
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

@Composable
private fun ProfileUploadSearchField(
    app: ViriViriAppState,
    query: String,
    style: WorkbenchPanelStyle,
    view: UserProfileView?,
    onSubmit: (String, UserProfileView) -> Unit,
) {
  var draft by rememberSaveable(query, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(query)) }
  val input = remember { InputFieldHandle() }
  fun admitted() = view != null && app.userProfiles.isCurrentView(view) && app.state.value.profileOpen
  fun submit(value: String) {
    if (!admitted()) return
    input.dismiss()
    onSubmit(value, checkNotNull(view))
  }
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    AppInputField("profile-upload-search", draft, { draft = it }, app.inputController,
        modifier = Modifier.weight(1f).border(1.dp, style.border, MaterialTheme.shapes.small)
            .padding(LocalWorkbenchTheme.current.fieldInset),
        handle = input, imeAction = ImeAction.Search, readoutLabel = "搜索当前用户的视频",
        textStyle = TextStyle(color = style.text), cursorColor = style.text,
        onEditorAction = { submit(draft.text) }, admitted = ::admitted,
        decorationBox = { field ->
          Box {
            if (draft.text.isBlank()) Text("搜索当前用户的视频", color = style.secondaryText)
            field()
          }
        })
    if (draft.text.isNotEmpty() || query.isNotEmpty()) {
      PanelIconButton(Icons.Default.Close, "清空投稿搜索", style, enabled = view != null) {
        draft = TextFieldValue()
        submit("")
      }
    }
    PanelIconButton(Icons.Default.Search, "搜索投稿", style, enabled = view != null && draft.text.isNotBlank()) {
      submit(draft.text)
    }
  }
}

@Composable
private fun ProfileUploadRow(video: Recommendation, appState: ViriViriAppState, palette: CinemaPalette, onClick: () -> Unit) {
  val images by appState.thumbnailStates.collectAsState()
  val url = normalizedThumbnailUrl(video.coverUrl)
  val image = images[url]
  LaunchedEffect(url, image == null) { if (image == null) appState.requestThumbnail(url) }
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val publishedDate = remember(video.publishedAtEpochSeconds) {
    video.publishedAtEpochSeconds?.takeIf { it in 1..253_402_300_799L }?.let {
      Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
  }
  WorkbenchMediaCard(128.dp, 72.dp, onClick, style = style, thumbnail = {
    if (image is ThumbnailState.Ready) {
      Image(image.bitmap.asImageBitmap(), video.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    } else {
      Text(if (image == ThumbnailState.Failed) "封面不可用" else "封面", color = style.secondaryText)
    }
    video.durationSeconds?.let { WorkbenchMediaBadge(formatTransportTimecode(it * 1000L)) }
  }) {
    Text(video.title, color = style.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val metrics = listOfNotNull(
        video.viewCount?.let { formatMetric(it, "播放") },
        video.danmakuCount?.let { formatMetric(it, "弹幕") },
    )
    if (metrics.isNotEmpty()) WorkbenchSecondaryText(metrics.joinToString(" · "), style)
    val details = listOfNotNull(
        publishedDate?.let { "发布于 $it" },
        "充电专属".takeIf { video.access == com.m0e_n00b.spatialworkbench.core.ContentAccess.CHARGING_EXCLUSIVE },
    )
    if (details.isNotEmpty()) WorkbenchSecondaryText(details.joinToString(" · "), style)
  }
}
