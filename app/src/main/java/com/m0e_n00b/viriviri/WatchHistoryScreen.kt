package com.m0e_n00b.viriviri

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelShell
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTitle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun WatchHistoryScreen(
    app: ViriViriAppState,
    visible: Boolean,
    refreshRequest: Int,
    miniPlayerVisible: Boolean,
    onBack: () -> Unit,
    onImmersive: (() -> Unit)?,
    onSelect: (WatchRecord) -> Unit,
    palette: CinemaPalette = CinemaPalette.DARK,
) {
  val style = remember(palette) { WorkbenchPanelStyle.fromPalette(palette) }
  val account = app.accountController?.state?.collectAsState()?.value
  val uid = account?.account?.uid
  val revision = account?.sessionRevision ?: 0
  val resolvingAccount = uid == null && account?.hasSession == true && account.busy
  key(uid, revision) {
    val listState = rememberLazyListState()
    val local by app.localWatchHistory.records.collectAsState()
    var cloud by remember { mutableStateOf<List<WatchRecord>>(emptyList()) }
    var next by remember { mutableStateOf<WatchCursor?>(null) }
    var lastRefresh by remember { mutableStateOf(-1) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var failedCursor by remember { mutableStateOf<WatchCursor?>(null) }
    val scope = rememberCoroutineScope()
    var pendingDelete by remember { mutableStateOf<HistoryRemoval?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val removedCloudKeys = remember { mutableSetOf<String>() }
    val canClearLocal = local.any { it.video.platformId == app.platformDescriptor.id }
    val canClearCloud = uid != null && !loading
    fun remove(action: HistoryRemoval) {
      if (deleting) return
      if (action is HistoryRemoval.Bulk && (action.cloud && !canClearCloud || !action.local && !action.cloud)) return
      pendingDelete = null
      deleteError = null
      deleting = true
      scope.launch {
        try {
          when (action) {
            is HistoryRemoval.Bulk -> {
              if (action.cloud) {
                app.clearCloudWatchHistory(requireNotNull(uid), revision)
                cloud = emptyList()
                next = null
                failed = false
                failedCursor = null
                removedCloudKeys.clear()
                lastRefresh = refreshRequest
              }
              if (action.local) app.localWatchHistory.clear(app.platformDescriptor.id)
            }
            is HistoryRemoval.Single -> {
              action.record.local?.let(app.localWatchHistory::delete)
              val cloudRecord = action.record.cloud
              if (cloudRecord != null && uid != null) {
                val cloudKey = cloudRecord.cloudKey ?: throw EngagementFailure("云端记录缺少删除标识")
                app.deleteCloudWatchHistory(uid, revision, cloudKey)
                removedCloudKeys.add(cloudKey)
                cloud = cloud.filterNot { it.cloudKey == cloudKey }
              }
            }
          }
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: EngagementUnknown) {
          deleteError = "云端操作结果待确认，请刷新历史"
        } catch (failure: EngagementFailure) {
          deleteError = failure.readable
        } catch (_: Exception) {
          deleteError = "历史记录操作失败"
        } finally {
          deleting = false
        }
      }
    }
    fun load(cursor: WatchCursor?) {
      if (uid == null || loading || deleting || pendingDelete != null) return
      loading = true
      failed = false
      scope.launch {
        try {
          val page = app.loadCloudWatchHistory(uid, revision, cursor)
          cloud = ((if (cursor == null) emptyList() else cloud) + page.records.filterNot { it.cloudKey in removedCloudKeys }).distinctBy { it.video.identity }
          next = page.next
          lastRefresh = refreshRequest
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: Exception) {
          lastRefresh = refreshRequest
          failedCursor = cursor
          failed = true
        } finally {
          loading = false
        }
      }
    }
    LaunchedEffect(visible, refreshRequest, loading, deleting, pendingDelete) {
      if (visible && lastRefresh != refreshRequest) load(null)
    }
    if (visible) {
      HostBackHandler { if (pendingDelete != null) pendingDelete = null else onBack() }
      Box(Modifier.fillMaxSize()) {
        WorkbenchPanelShell(style = style, modifier = Modifier
            .then(if (pendingDelete != null) Modifier.semantics { invisibleToUser() } else Modifier)
            .clickable(indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
          Column(Modifier.fillMaxSize().padding(horizontal = style.horizontalPadding)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, "返回", style, onClick = onBack)
              Column(Modifier.weight(1f)) {
                WorkbenchTitle("观看历史", style)
                WorkbenchSecondaryText(if (uid == null) "本机记录" else "本机和云端记录", style)
              }
              TextButton(onClick = { pendingDelete = HistoryRemoval.Bulk() },
                  enabled = !deleting && (canClearLocal || canClearCloud),
                  colors = ButtonDefaults.textButtonColors(contentColor = style.text)) {
                Text("清空历史")
              }
              if (uid != null) {
                PanelIconButton(Icons.Default.Refresh, "刷新历史", style, enabled = !loading && !deleting) { load(null) }
              }
              onImmersive?.let { PancakeImmersiveAction(onClick = it) }
            }
            Divider(color = style.border)
            deleteError?.let { Text(it, color = style.text) }
            val records = mergeWatchHistory(local.filter { it.video.platformId == app.platformDescriptor.id }, cloud)
            LazyColumn(state = listState, contentPadding = PaddingValues(top = style.sectionSpacing, bottom = if (miniPlayerVisible) 214.dp else style.sectionSpacing),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
              items(records, key = { (it.cloud ?: it.resume).video.identity.stableKey }) { record ->
                WatchHistoryRow(app, record, style, deleteEnabled = !deleting,
                    onDelete = { pendingDelete = HistoryRemoval.Single(record) }) {
                  val current = app.accountController?.state?.value
                  if (record.resume == record.local || (current?.account?.uid == uid && (current?.sessionRevision ?: 0L) == revision)) onSelect(record.resume)
                }
              }
              item {
                when {
                  loading || resolvingAccount -> WorkbenchSecondaryText("正在加载…", style)
                  failed -> TextButton(onClick = { load(failedCursor) }) { Text("云端加载失败，重试", color = style.accent) }
                  next != null -> TextButton(onClick = { load(next) }) { Text("加载更多", color = style.accent) }
                  records.isEmpty() -> WorkbenchSecondaryText("暂无观看记录", style)
                }
              }
            }
          }
        }
        pendingDelete?.let { action ->
          WatchHistoryDeleteConfirmation(action, style, canClearLocal, canClearCloud,
              onCancel = { pendingDelete = null }, onConfirm = ::remove)
        }
      }
    }
  }
}

@Composable
private fun WatchHistoryDeleteConfirmation(
    action: HistoryRemoval,
    style: WorkbenchPanelStyle,
    canClearLocal: Boolean,
    canClearCloud: Boolean,
    onCancel: () -> Unit,
    onConfirm: (HistoryRemoval) -> Unit,
) {
  // A Spatial panel has its own window context. Keep confirmation in its Compose hierarchy.
  val bulk = action is HistoryRemoval.Bulk
  var localSelected by remember(action) { mutableStateOf(false) }
  var cloudSelected by remember(action) { mutableStateOf(false) }
  val clearLocal = localSelected && canClearLocal
  val clearCloud = cloudSelected && canClearCloud
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.matchParentSize().background(style.background.copy(alpha = 0.72f))
        .pointerInput(Unit) { detectTapGestures {} })
    Surface(
        modifier = Modifier.align(Alignment.Center).padding(style.horizontalPadding)
            .widthIn(max = 400.dp).fillMaxWidth().semantics { paneTitle = action.title },
        shape = MaterialTheme.shapes.medium,
        color = style.surface,
        contentColor = style.text,
    ) {
      Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(style.sectionSpacing)) {
        WorkbenchTitle(action.title, style)
        Text(action.message)
        if (bulk) {
          HistorySourceChoice("本机 · 当前平台在此设备上的观看记录", clearLocal, canClearLocal, style) {
            localSelected = it
          }
          HistorySourceChoice("云端 · 当前哔哩哔哩账号的全部云端历史", clearCloud, canClearCloud, style) {
            cloudSelected = it
          }
          if (clearCloud) {
            WorkbenchSecondaryText("包括其他设备同步的记录。若同时选择本机，将在云端确认成功后清空本机。", style)
          }
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          TextButton(onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = style.text)) {
            Text("取消")
          }
          Button(onClick = { onConfirm(if (bulk) HistoryRemoval.Bulk(clearLocal, clearCloud) else action) },
              enabled = !bulk || clearLocal || clearCloud, colors = ButtonDefaults.buttonColors(
              backgroundColor = style.accent, contentColor = style.accentContent)) {
            Text(action.confirmLabel)
          }
        }
      }
    }
  }
}

@Composable
private fun HistorySourceChoice(label: String, checked: Boolean, enabled: Boolean, style: WorkbenchPanelStyle,
    onChange: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
      verticalAlignment = Alignment.CenterVertically) {
    Checkbox(checked, onCheckedChange = null, enabled = enabled,
        colors = CheckboxDefaults.colors(checkedColor = style.accent, checkmarkColor = style.accentContent,
            uncheckedColor = style.secondaryText))
    Text(label, Modifier.padding(start = 8.dp), color = if (enabled) style.text else style.secondaryText)
  }
}

private sealed interface HistoryRemoval {
  val title: String
  val message: String
  val confirmLabel: String

  data class Single(val record: MergedWatchRecord) : HistoryRemoval {
    override val title = "删除观看记录"
    override val message = "删除「${record.resume.video.title}」的${record.sourceLabel.replace(" + ", "和")}记录？"
    override val confirmLabel = "删除记录"
  }

  data class Bulk(val local: Boolean = false, val cloud: Boolean = false) : HistoryRemoval {
    override val title = "清空观看历史"
    override val message = "选择要清空的来源。此操作无法撤销。"
    override val confirmLabel = "确认清空"
  }
}

private val MergedWatchRecord.sourceLabel: String
  get() = when {
    local != null && cloud != null -> "本机 + 云端"
    cloud != null -> "云端"
    else -> "本机"
  }

@Composable
private fun WatchHistoryRow(
    app: ViriViriAppState,
    entry: MergedWatchRecord,
    style: WorkbenchPanelStyle,
    deleteEnabled: Boolean,
    onDelete: () -> Unit,
    onClick: () -> Unit,
) {
  val record = entry.resume
  val video = record.video
  val thumbnails by app.thumbnailStates.collectAsState()
  val url = normalizedThumbnailUrl(video.coverUrl)
  LaunchedEffect(url) { app.requestThumbnail(url) }
  val thumbnail = thumbnails[url]
  Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(style.surface).clickable(onClick = onClick).padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(104.dp, 58.5.dp).clip(MaterialTheme.shapes.small).background(style.background)) {
      if (thumbnail is ThumbnailState.Ready) {
        Image(thumbnail.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      }
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(video.title, color = style.text, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      val part = video.partNumber?.let { "P" + it + " " + video.partTitle.orEmpty() }
      val progress = if (record.completed) "已看完" else formatTransportTimecode(record.positionMs) +
          (video.durationSeconds?.let { " / " + formatTransportTimecode(it * 1_000L) } ?: "")
      Text(listOfNotNull(video.authorName.takeIf { it.isNotBlank() }, part, progress).joinToString(" · "),
          style = MaterialTheme.typography.body2, color = style.secondaryText, maxLines = 2,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      Surface(shape = MaterialTheme.shapes.small, color = style.surfaceStrong, contentColor = style.text) {
        Text(entry.sourceLabel, Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.caption)
      }
    }
    PanelIconButton(Icons.Default.DeleteOutline, "删除观看记录", style, enabled = deleteEnabled, onClick = onDelete)
  }
}
