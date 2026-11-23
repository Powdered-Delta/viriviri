package com.m0e_n00b.viriviri

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Storage
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun WatchHistoryScreen(
    app: ViriViriAppState,
    visible: Boolean,
    refreshRequest: Int,
    miniPlayerVisible: Boolean,
    onBack: () -> Unit,
    onImmersive: (() -> Unit)?,
    onSelect: (WatchRecord) -> Unit,
) {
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
    var pendingDelete by remember { mutableStateOf<MergedWatchRecord?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    val removedCloudKeys = remember { mutableSetOf<String>() }
    fun remove(record: MergedWatchRecord) {
      val localRecord = record.local
      val cloudRecord = record.cloud
      val cloudKey = cloudRecord?.cloudKey
      if (deleting) return
      pendingDelete = null
      deleteError = null
      deleting = true
      scope.launch {
        try {
          if (localRecord != null) app.localWatchHistory.delete(localRecord)
          if (cloudRecord != null && uid != null) {
            if (cloudKey == null) {
              deleteError = "云端记录缺少删除标识"
            } else {
              app.deleteCloudWatchHistory(uid, revision, cloudKey)
              removedCloudKeys.add(cloudKey)
              cloud = cloud.filterNot { it.cloudKey == cloudKey }
            }
          }
        } catch (cancel: CancellationException) {
          throw cancel
        } catch (_: EngagementUnknown) {
          deleteError = "云端删除结果待确认，请刷新"
        } catch (_: Exception) {
          deleteError = "云端记录删除失败"
        } finally {
          deleting = false
        }
      }
    }
    fun load(cursor: WatchCursor?) {
      if (uid == null || loading) return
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
    LaunchedEffect(visible, refreshRequest, loading) {
      if (visible && lastRefresh != refreshRequest && !loading) load(null)
    }
    if (visible) {
      HostBackHandler(onBack = onBack)
      pendingDelete?.let { record ->
        val source = listOfNotNull("本机".takeIf { record.local != null }, "云端".takeIf { record.cloud != null }).joinToString("和")
        AlertDialog(onDismissRequest = { pendingDelete = null },
            title = { Text("删除观看记录") }, text = { Text("删除「" + record.resume.video.title + "」的" + source + "记录？") },
            confirmButton = { TextButton(onClick = { remove(record) }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } })
      }
      Surface(Modifier.fillMaxSize().clickable(indication = null,
          interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {},
          color = MaterialTheme.colors.surface) {
        Column {
          Row(verticalAlignment = Alignment.CenterVertically) {
            PancakeIcon(Icons.AutoMirrored.Filled.ArrowBack, "返回", onClick = onBack)
            Column(Modifier.weight(1f)) {
              Text("观看历史", style = MaterialTheme.typography.h6)
              Text(if (uid == null) "本机记录" else "本机和云端记录")
            }
            if (uid != null) PancakeIcon(Icons.Default.Refresh, "刷新历史", enabled = !loading) { load(null) }
            onImmersive?.let { PancakeImmersiveAction(onClick = it) }
          }
          deleteError?.let { Text(it, modifier = Modifier.padding(horizontal = 12.dp)) }
          val records = mergeWatchHistory(local.filter { it.video.platformId == app.platformDescriptor.id }, cloud)
          LazyColumn(state = listState, contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 12.dp,
                  bottom = if (miniPlayerVisible) 214.dp else 12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(records, key = { (it.cloud ?: it.resume).video.identity.stableKey }) { record ->
              WatchHistoryRow(app, record, onDelete = { if (!deleting) pendingDelete = record }) {
                val current = app.accountController?.state?.value
                if (record.resume == record.local || (current?.account?.uid == uid && (current?.sessionRevision ?: 0L) == revision)) onSelect(record.resume)
              }
            }
            item {
              when {
                loading || resolvingAccount -> Text("正在加载…")
                failed -> TextButton(onClick = { load(failedCursor) }) { Text("云端加载失败，重试") }
                next != null -> TextButton(onClick = { load(next) }) { Text("加载更多") }
                records.isEmpty() -> Text("暂无观看记录")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun WatchHistoryRow(app: ViriViriAppState, entry: MergedWatchRecord, onDelete: () -> Unit, onClick: () -> Unit) {
  val record = entry.resume
  val video = record.video
  val thumbnails by app.thumbnailStates.collectAsState()
  val url = normalizedThumbnailUrl(video.coverUrl)
  LaunchedEffect(url) { app.requestThumbnail(url) }
  val thumbnail = thumbnails[url]
  Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(8.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(128.dp, 72.dp).background(MaterialTheme.colors.background)) {
      if (thumbnail is ThumbnailState.Ready) {
        Image(thumbnail.bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
      }
    }
    Column(Modifier.weight(1f)) {
      Text(video.title, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
      val part = video.partNumber?.let { "P" + it + " " + video.partTitle.orEmpty() }
      val progress = if (record.completed) "已看完" else formatTransportTimecode(record.positionMs) +
          (video.durationSeconds?.let { " / " + formatTransportTimecode(it * 1_000L) } ?: "")
      Text(listOfNotNull(video.authorName.takeIf { it.isNotBlank() }, part, progress).joinToString(" · "),
          style = MaterialTheme.typography.body2)
    }
    if (entry.local != null) Icon(Icons.Default.Storage, "本机记录", Modifier.size(20.dp))
    if (entry.cloud != null) Icon(Icons.Default.Cloud, "云端记录", Modifier.size(20.dp))
    PancakeIcon(Icons.Default.DeleteOutline, "删除观看记录", onClick = onDelete)
  }
}
