package com.m0e_n00b.viriviri

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchDialogSurface
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Video-context controls shared by Viewer and the existing detail rail. No route or Surface. */
@Composable
internal fun EngagementEntry(app: ViriViriAppState, palette: CinemaPalette,
    onOpen: ((EngagementIdentity, EngagementMode) -> Unit)? = null, includeComments: Boolean = true,
    besideComments: Boolean = false) {
  if (!app.supports(PlatformFeature.LEGACY_INTERACTIONS)) return
  val controller = app.engagement ?: return
  val s by controller.state.collectAsState()
  val ui by app.state.collectAsState()
  val context by app.videoContext.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val hostContext = androidx.compose.ui.platform.LocalContext.current
  val id = s.identity
  val mediaIdentity = ui.selected?.identity
  val allowed = mediaIdentity != null && (besideComments || !ui.engagementOpen) && !ui.accountOpen && !ui.profileOpen && app.currentLegacyMedia(id?.videoId) == mediaIdentity
  key(id, mediaIdentity) {
    var sheet by remember { mutableStateOf<EngagementMode?>(null) }
    var amount by remember { mutableStateOf(1) }
    var withLike by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf(false) }
    var lease by remember { mutableStateOf<EngagementView?>(null) }
    DisposableEffect(id, mediaIdentity, lifecycle, allowed, ui.engagementOpen) {
      fun release() { lease?.let(controller::release); lease = null; sheet = null; recovery = false }
      fun sync() {
        if (allowed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          if (lease == null && id != null) lease = controller.claimEntry(id, besideComments) {
            // Re-read on every admission, including protocol preflight on the IO thread.
            // Do not wait for recomposition or the asynchronous identity binder to revoke old callbacks.
            val current = app.state.value
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current.selected?.identity == mediaIdentity && app.currentLegacyMedia(id.videoId) == mediaIdentity &&
                (besideComments || !current.engagementOpen) && !current.accountOpen && !current.profileOpen
          }
        } else release()
      }
      val observer = LifecycleEventObserver { _, _ -> sync() }
      lifecycle.addObserver(observer); sync()
      onDispose { lifecycle.removeObserver(observer); release() }
    }
    fun act(block: (EngagementView) -> Unit) {
      lease?.takeIf { allowed && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && controller.valid(it) }?.let(block)
    }
    fun choose(mode: EngagementMode) = act { value ->
      if (id?.uid == null) { controller.prepareEntry(value, mode); return@act }
      sheet = if (sheet == mode) null else mode
      recovery = false; amount = 1; withLike = false
      if (sheet != null) controller.prepareEntry(value, mode)
    }
    LaunchedEffect(s.completed) {
      if ((s.completedAction == "coin" && sheet == EngagementMode.COINS) ||
          (s.completedAction == "favorite" && sheet == EngagementMode.FAVORITES)) sheet = null
    }
    val active = lease?.let(controller::valid) == true
    val idle = active && s.busy.isEmpty()
    val known = s.relation != null && !s.relationLoading && s.relationError == null
    val colors = ButtonDefaults.buttonColors(backgroundColor = style.accent, contentColor = style.accentContent,
        disabledBackgroundColor = style.surfaceStrong, disabledContentColor = style.secondaryText)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        EngagementIcon(if (s.relation?.liked == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
            if ("like" in s.unknown) "待确认" else if (s.relation?.liked == true) "已点赞" else "点赞",
            s.relation?.liked == true, "like" in s.busy,
            idle && "like" !in s.unknown && (id?.uid == null || known), style, Modifier.weight(1f)) { act(controller::like) }
        EngagementIcon(if ((s.relation?.coins ?: 0) > 0) Icons.Filled.Toll else Icons.Outlined.Toll,
            s.relation?.coins?.takeIf { it > 0 }?.let { "已投 $it 枚" } ?: "投币",
            (s.relation?.coins ?: 0) > 0, "coin" in s.busy, idle, style, Modifier.weight(1f)) { choose(EngagementMode.COINS) }
        EngagementIcon(if (s.relation?.favorite == true) Icons.Filled.Star else Icons.Outlined.StarBorder,
            if (s.relation?.favorite == true) "已收藏" else "收藏", s.relation?.favorite == true,
            "favorite" in s.busy, idle, style, Modifier.weight(1f)) { choose(EngagementMode.FAVORITES) }
        val video = ui.selected
        EngagementIcon(Icons.Filled.Share, "分享", false, false, !video?.videoUrl.isNullOrBlank(), style, Modifier.weight(1f)) {
          if (video != null) {
            val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
              type = "text/plain"
              putExtra(android.content.Intent.EXTRA_TEXT, "${video.title}\n${video.videoUrl}")
            }
            val chooser = android.content.Intent.createChooser(share, "分享视频")
            val activity = generateSequence(hostContext) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()
            if (activity is PancakeActivity) activity.startActivity(chooser)
            else hostContext.startActivity(chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
          }
        }
        if (includeComments) EngagementIcon(Icons.AutoMirrored.Outlined.Comment, "评论", false, false, active, style, Modifier.weight(1f)) {
          act { value -> if (onOpen != null) onOpen(value.identity, EngagementMode.COMMENTS) else if (!ui.engagementOpen) app.openEngagement(value.identity, EngagementMode.COMMENTS) }
        }
      }
      if (id == null) {
        val loading = context.identity == ui.selected?.identity && context.loadingDetails
        Text(if (loading) "互动信息加载中" else "视频详情未就绪，互动暂不可用", color = style.secondaryText)
        if (!loading && ui.selected != null) TextButton(onClick = {
          val current = app.state.value
          if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && current.selected?.identity == ui.selected?.identity &&
              (besideComments || !current.engagementOpen) && !current.accountOpen && !current.profileOpen) app.retryVideoContext()
        }) { Text("重试视频详情", color = style.text) }
      }
      if (s.relationLoading && s.busy.isEmpty()) Text("正在同步互动状态…", color = style.secondaryText)
      s.message?.let { Text(it, color = style.secondaryText) }
      if (s.relationError != null || (s.unknown.any { it == "like" || it == "favorite" } && !s.relationLoading && !s.foldersLoading)) {
        Text(s.relationError ?: "上次操作仍未确认，请稍后同步；不会重复提交。", color = style.secondaryText)
        TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text("重试同步", color = style.text) }
      }
      val dismissSheet = { sheet = null; recovery = false }
      val sheetContent: @Composable () -> Unit = {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing)) {
          WorkbenchPageHeader(if (sheet == EngagementMode.COINS) "投币" else "选择收藏夹", style) {
            PanelIconButton(Icons.Filled.Close, "关闭", style, onClick = dismissSheet)
          }
          if (sheet == EngagementMode.COINS) {
            val maximum = if (known && s.coinLimit != null) (s.coinLimit!! - s.relation!!.coins).coerceIn(0, 2) else 0
            LaunchedEffect(maximum) { if (maximum > 0) amount = amount.coerceIn(1, maximum) }
            Text("投币不可撤销。", color = style.secondaryText)
            s.message?.let { Text(it, color = style.text) }
            s.relationError?.let { error ->
              Text(error, color = style.secondaryText)
              TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text("重试同步", color = style.text) }
            }
            if ("coin" in s.busy) Text("正在投币…", color = style.secondaryText)
            when {
              "coin" in s.unknown -> {
                Text("上次投币可能已经到账，已暂停再次投币。", color = style.text)
                if (!s.relationLoading) TextButton(enabled = idle, onClick = { act(controller::refreshEntry) }) { Text("重新获取当前状态", color = style.text) }
                s.relation?.let { Text("当前已投 ${it.coins} 枚", color = style.secondaryText) }
                if ("coin" in s.reconciled && known) {
                  TextButton(enabled = idle, onClick = { recovery = !recovery }) { Text("处理投币异常", color = style.text) }
                  if (recovery) {
                    Text("请先在官方客户端确认实际记录。结束待确认状态不会撤销投币，也不会自动重发。", color = style.secondaryText)
                    TextButton(enabled = idle, onClick = { act(controller::acknowledgeCoin); recovery = false }) { Text("已确认记录，结束待确认状态", color = style.text) }
                  }
                }
              }
              !known -> Text("正在获取投币状态，加载失败可重试同步。", color = style.secondaryText)
              s.coinLimit == null -> {
                val loading = context.videoId == id?.videoId && context.loadingDetails
                Text(if (loading) "正在获取视频投币信息…" else "视频详情未就绪，暂不能确定投币上限。", color = style.secondaryText)
                if (!loading) TextButton(enabled = idle, onClick = { act { app.retryVideoContext() } }) { Text("重试视频详情", color = style.text) }
              }
              maximum == 0 -> Text("已达到本视频投币上限。", color = style.secondaryText)
              else -> {
                Row { (1..maximum).forEach { n ->
                  TextButton(enabled = idle, onClick = { amount = n }) {
                    RadioButton(selected = amount == n, enabled = idle, onClick = { amount = n },
                        colors = RadioButtonDefaults.colors(selectedColor = style.accent, unselectedColor = style.secondaryText))
                    Text("$n 枚", color = style.text)
                  }
                } }
                if (s.relation?.liked != true) Row(verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked = withLike, enabled = idle, onCheckedChange = { withLike = it },
                      colors = CheckboxDefaults.colors(checkedColor = style.accent, uncheckedColor = style.secondaryText))
                  Text("同时点赞", color = style.text)
                }
                Button(enabled = idle && amount in 1..maximum, colors = colors,
                    onClick = { act { controller.coin(it, amount, withLike) } }) { Text("确认投 $amount 枚") }
              }
            }
          } else {
            s.message?.let { Text(it, color = style.text) }
            if (s.foldersLoading) Text("正在加载收藏夹…", color = style.secondaryText)
            s.foldersError?.let {
              Text(it, color = style.secondaryText)
              TextButton(enabled = idle, onClick = { act { controller.prepareEntry(it, EngagementMode.FAVORITES) } }) { Text("重试收藏夹", color = style.text) }
            }
            if (s.foldersLoaded && s.folders.isEmpty()) Text("暂无收藏夹，可在官方客户端创建。", color = style.secondaryText)
            Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
              s.folders.forEach { folder ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                  Checkbox(checked = folder.id in s.selectedFolders, enabled = idle && !s.foldersLoading && s.foldersError == null && "favorite" !in s.unknown,
                      onCheckedChange = { act { controller.selectFolder(it, folder) } },
                      colors = CheckboxDefaults.colors(checkedColor = style.accent, uncheckedColor = style.secondaryText))
                  Text(folder.title, color = style.text)
                }
              }
            }
            val changed = s.selectedFolders != s.folders.filter { it.contains }.map { it.id }.toSet()
            Button(
                onClick = { act(controller::favorite) },
                enabled = idle && changed && s.foldersLoaded && !s.foldersLoading &&
                    s.foldersError == null && "favorite" !in s.unknown,
                colors = colors,
            ) { Text(if ("favorite" in s.busy) "正在保存…" else "保存收藏夹") }
          }
        }
      }
      if (sheet != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = dismissSheet,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
          WorkbenchDialogSurface(Modifier.widthIn(max = 400.dp).fillMaxWidth(0.86f), style) {
            sheetContent()
          }
        }
      }
    }
  }
}

@Composable
private fun EngagementIcon(icon: ImageVector, label: String, selected: Boolean, busy: Boolean,
    enabled: Boolean, style: WorkbenchPanelStyle, modifier: Modifier, onClick: () -> Unit) {
  val filled = selected && enabled
  val tint = if (filled) style.accentContent else style.text
  TextButton(enabled = enabled, onClick = onClick,
      colors = ButtonDefaults.textButtonColors(backgroundColor = if (filled) style.accent else Color.Transparent),
      modifier = modifier.heightIn(min = 56.dp)
      .semantics { stateDescription = if (busy) "正在提交" else if (selected) "已选中" else "未选中" }) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = tint, strokeWidth = 2.dp)
      else Icon(icon, contentDescription = null, tint = if (enabled) tint else style.secondaryText, modifier = Modifier.size(24.dp))
      Text(label, color = if (enabled) tint else style.secondaryText, style = MaterialTheme.typography.caption)
    }
  }
}
