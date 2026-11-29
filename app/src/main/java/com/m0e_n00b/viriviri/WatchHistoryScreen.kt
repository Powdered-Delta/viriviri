package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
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
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchDialogSurface
import com.m0e_n00b.spatialworkbench.compose.WorkbenchMediaCard
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTitle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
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
    palette: CinemaPalette = LocalWorkbenchTheme.current.palette,
) {
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val account = app.accountController?.state?.collectAsState()?.value
  val uid = account?.cloudHistoryUid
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
    val deleteUnconfirmed = stringResource(R.string.history_delete_unconfirmed)
    val deleteFailed = stringResource(R.string.history_delete_failed)
    val deleteMissingKey = stringResource(R.string.history_delete_missing_key)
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
                val cloudKey = cloudRecord.cloudKey ?: throw EngagementFailure(deleteMissingKey)
                app.deleteCloudWatchHistory(uid, revision, cloudKey)
                removedCloudKeys.add(cloudKey)
                cloud = cloud.filterNot { it.cloudKey == cloudKey }
              }
            }
          }
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: EngagementUnknown) {
          deleteError = deleteUnconfirmed
        } catch (failure: EngagementFailure) {
          deleteError = failure.readable
        } catch (_: Exception) {
          deleteError = deleteFailed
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
        WorkbenchPage(style = style, modifier = Modifier
            .then(if (pendingDelete != null) Modifier.semantics { invisibleToUser() } else Modifier)
            .clickable(indication = null,
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}) {
          WorkbenchPageHeader(
              title = stringResource(R.string.history_title), style = style,
              subtitle = if (uid == null) stringResource(R.string.history_local_records) else stringResource(R.string.history_all_records),
              leading = { PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.nav_back), style, onClick = onBack) },
          ) {
            TextButton(onClick = { pendingDelete = HistoryRemoval.Bulk() },
                enabled = !deleting && (canClearLocal || canClearCloud),
                colors = ButtonDefaults.textButtonColors(contentColor = style.text)) {
              Text(stringResource(R.string.history_clear))
            }
            if (uid != null) {
              PanelIconButton(Icons.Default.Refresh, stringResource(R.string.history_refresh), style, enabled = !loading && !deleting) { load(null) }
            }
            onImmersive?.let { PancakeImmersiveAction(onClick = it) }
          }
          deleteError?.let { Text(it, color = style.text) }
          val records = mergeWatchHistory(local.filter { it.video.platformId == app.platformDescriptor.id }, cloud)
          LazyColumn(state = listState, contentPadding = PaddingValues(bottom = if (miniPlayerVisible) 214.dp else style.sectionSpacing),
              verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing)) {
            items(records, key = { (it.cloud ?: it.resume).video.identity.stableKey }) { record ->
              WatchHistoryRow(app, record, style, deleteEnabled = !deleting,
                  onDelete = { pendingDelete = HistoryRemoval.Single(record) }) {
                val current = app.accountController?.state?.value
                if (record.resume == record.local || (current?.cloudHistoryUid == uid && (current?.sessionRevision ?: 0L) == revision)) onSelect(record.resume)
              }
            }
            item {
              when {
                loading || resolvingAccount -> WorkbenchSecondaryText(stringResource(R.string.common_loading), style)
                failed -> TextButton(onClick = { load(failedCursor) }) { Text(stringResource(R.string.history_cloud_retry), color = style.highlightText) }
                next != null -> TextButton(onClick = { load(next) }) { Text(stringResource(R.string.list_loading_more), color = style.highlightText) }
                records.isEmpty() -> WorkbenchSecondaryText(stringResource(R.string.history_empty), style)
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
  val title = stringResource(if (bulk) R.string.history_clear_title else R.string.history_delete)
  val message = when (action) {
    is HistoryRemoval.Bulk -> stringResource(R.string.history_clear_prompt)
    is HistoryRemoval.Single -> stringResource(
        R.string.history_delete_prompt, action.record.resume.video.title, stringResource(action.record.sourceLabelRes),
    )
  }
  var localSelected by remember(action) { mutableStateOf(false) }
  var cloudSelected by remember(action) { mutableStateOf(false) }
  val clearLocal = localSelected && canClearLocal
  val clearCloud = cloudSelected && canClearCloud
  Box(Modifier.fillMaxSize()) {
    Box(Modifier.matchParentSize().background(LocalWorkbenchTheme.current.overlayScrim)
        .pointerInput(Unit) { detectTapGestures {} })
    WorkbenchDialogSurface(
        modifier = Modifier.align(Alignment.Center).padding(style.horizontalPadding)
            .widthIn(max = 400.dp).fillMaxWidth().semantics { paneTitle = title },
        style = style,
  ) {
      WorkbenchTitle(title, style)
      Text(message)
      if (bulk) {
        HistorySourceChoice(stringResource(R.string.history_clear_local), clearLocal, canClearLocal, style) {
          localSelected = it
        }
        HistorySourceChoice(stringResource(R.string.history_clear_cloud), clearCloud, canClearCloud, style) {
          cloudSelected = it
        }
        if (clearCloud) {
          WorkbenchSecondaryText(stringResource(R.string.history_clear_cloud_detail), style)
        }
      }
      Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onCancel, colors = ButtonDefaults.textButtonColors(contentColor = style.text)) {
          Text(stringResource(R.string.common_cancel))
        }
        Button(onClick = { onConfirm(if (bulk) HistoryRemoval.Bulk(clearLocal, clearCloud) else action) },
            enabled = !bulk || clearLocal || clearCloud, colors = ButtonDefaults.buttonColors(
            backgroundColor = LocalWorkbenchTheme.current.danger,
            contentColor = LocalWorkbenchTheme.current.onDanger)) {
          Text(stringResource(if (bulk) R.string.history_confirm_clear else R.string.history_confirm_delete))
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
  data class Single(val record: MergedWatchRecord) : HistoryRemoval
  data class Bulk(val local: Boolean = false, val cloud: Boolean = false) : HistoryRemoval
}

private val MergedWatchRecord.sourceLabelRes: Int
  get() = when {
    local != null && cloud != null -> R.string.history_both_sources
    cloud != null -> R.string.history_cloud_source
    else -> R.string.history_local_source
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
  WorkbenchMediaCard(104.dp, 58.5.dp, onClick, style = style, thumbnail = {
      if (thumbnail is ThumbnailState.Ready) {
        Image(thumbnail.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      }
  }, trailing = {
    PanelIconButton(Icons.Default.DeleteOutline, stringResource(R.string.history_delete), style, enabled = deleteEnabled, onClick = onDelete)
  }) {
      Text(video.title, color = style.text, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      val part = video.partNumber?.let { "P" + it + " " + video.partTitle.orEmpty() }
      val progress = if (record.completed) stringResource(R.string.history_completed) else formatTransportTimecode(record.positionMs) +
          (video.durationSeconds?.let { " / " + formatTransportTimecode(it * 1_000L) } ?: "")
      Text(listOfNotNull(video.authorName.takeIf { it.isNotBlank() }, part, progress).joinToString(" · "),
          style = MaterialTheme.typography.body2, color = style.secondaryText, maxLines = 2,
          overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      Surface(shape = MaterialTheme.shapes.small, color = style.surfaceStrong, contentColor = style.text) {
        Text(stringResource(entry.sourceLabelRes), Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.caption)
      }
  }
}
