package com.m0e_n00b.viriviri

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged

/** The same explicit entry is rendered in the detail rail and 2D Viewer. */
@Composable
internal fun EngagementEntry(app: ViriViriAppState, palette: CinemaPalette,
    onOpen: ((EngagementIdentity, EngagementMode) -> Unit)? = null, includeComments: Boolean = true) {
  val s by app.engagement.state.collectAsState()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val style = WorkbenchPanelStyle.fromPalette(palette)
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
    listOf(EngagementMode.OVERVIEW to "点赞", EngagementMode.COINS to "投币",
        EngagementMode.FAVORITES to "收藏", EngagementMode.COMMENTS to "评论").filter { includeComments || it.first != EngagementMode.COMMENTS }.forEach { (mode, label) ->
      TextButton(enabled = s.identity != null, onClick = {
        val id = s.identity
        if (id != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && app.engagement.state.value.identity == id) {
          if (onOpen != null) onOpen(id, mode) else app.openEngagement(id, mode)
        }
      }) { Text(if (mode == EngagementMode.OVERVIEW && s.relation?.liked == true) "已点赞" else label, color = style.text) }
    }
  }
  if (s.identity == null) Text("互动信息加载中；若未完成，请重试视频详情", color = style.secondaryText)
}

@Composable
internal fun EngagementScreen(app: ViriViriAppState, palette: CinemaPalette) {
  val s by app.engagement.state.collectAsState()
  val controller = app.engagement
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val id = s.identity
  val relation = s.relation
  val coinLimit = s.coinLimit
  val selectedVideoId = app.state.value.selected?.videoId
  key(id, s.window, s.mode) {
    val window = s.window
    val list = rememberLazyListState()
    var lease by remember { mutableStateOf<EngagementView?>(null) }
    var restored by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf<VideoComment?>(null) }
    var coinAmount by remember { mutableStateOf(1) }
    DisposableEffect(id, window, lifecycle) {
      fun release() {
        lease?.let { value ->
          if (restored) controller.saveScroll(value, window, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
          controller.release(value)
        }
        lease = null; restored = false
      }
      fun sync() {
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          if (lease == null && id != null) lease = controller.claim(id)
        } else release()
      }
      val observer = LifecycleEventObserver { _, _ -> sync() }
      lifecycle.addObserver(observer); sync()
      onDispose { lifecycle.removeObserver(observer); release() }
    }
    val claimed = lease
    LaunchedEffect(claimed) {
      val value = claimed ?: return@LaunchedEffect
      snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > 0 }
      if (!controller.valid(value)) return@LaunchedEffect
      val position = controller.state.value.scroll
      list.scrollToItem(position.firstVisibleItemIndex, position.firstVisibleItemScrollOffset)
      if (!controller.valid(value)) return@LaunchedEffect
      restored = true
      snapshotFlow { ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset) }
          .distinctUntilChanged().collect { controller.saveScroll(value, window, it) }
    }
    val active = lease?.takeIf { restored && controller.valid(it) }
    fun action(block: (EngagementView) -> Unit) {
      active?.takeIf { lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && controller.valid(it) }?.let { value ->
        controller.saveScroll(value, window, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
        block(value)
      }
    }
    val close = {
      if (id == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) app.closeUnavailableEngagement(selectedVideoId)
      action { value ->
        controller.saveScroll(value, window, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
        app.closeEngagement(value)
      }
    }
    // Consume Back while restoring too, so the retained Viewer cannot navigate underneath the overlay.
    HostBackHandler(onBack = close)
    Surface(color = style.surface, modifier = Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          TextButton(onClick = close) { Text("返回视频", color = style.text) }
          TextButton(enabled = active != null && s.busy.isEmpty(), onClick = { action(controller::refresh) }) { Text("刷新核对", color = style.text) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
          listOf(EngagementMode.OVERVIEW to "点赞", EngagementMode.COINS to "投币", EngagementMode.FAVORITES to "收藏", EngagementMode.COMMENTS to "评论").forEach { (mode, title) ->
            TextButton(onClick = { action { if (controller.open(it.identity, mode)) app.inputController.hide() } }) {
              Text(if (mode == s.mode) "[$title]" else title, color = style.text)
            }
          }
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          item(key = "status") {
            Column {
              if (id == null) Text("视频标识尚未加载，请返回并重试视频详情。", color = style.text)
              if (id != null && id.uid == null) TextButton(onClick = { action { app.openEngagementLogin(it) } }) { Text("登录后使用互动功能", color = style.text) }
              if (s.busy.isNotEmpty()) Text("正在提交，请勿重复操作…", color = style.secondaryText)
              s.message?.let { Text(it, color = style.text) }
              if (s.unknown.isNotEmpty()) Text("有操作结果未确认。请先刷新并核对实际状态，不能直接重发。", color = style.text)
              if (s.relationLoading) Text("正在加载互动状态…", color = style.secondaryText)
              s.relationError?.let { Text(it, color = style.text) }
              if ("coin" in s.unknown && "coin" in s.reconciled && relation != null && !s.relationLoading && s.relationError == null) {
                Text("接口当前显示已投 ${relation.coins} 枚。", color = style.text)
                TextButton(onClick = { action(controller::acknowledgeCoin) }) { Text("我已核对投币记录，结束未确认操作", color = style.text) }
              }
            }
          }
          when (s.mode) {
            EngagementMode.OVERVIEW -> item(key = "like") {
              Column {
                Text(when (s.relation?.liked) { true -> "已点赞"; false -> "尚未点赞"; null -> "点赞状态未知" }, color = style.text)
                Button(enabled = active != null && s.busy.isEmpty() && "like" !in s.unknown && !s.relationLoading && s.relationError == null && (id?.uid == null || s.relation != null),
                    onClick = { action(controller::like) }) { Text(if (s.relation?.liked == true) "取消点赞" else "点赞") }
              }
            }
            EngagementMode.COINS -> item(key = "coins") {
              Column {
                Text("投币不可撤销，本操作不会同时点赞。", color = style.text)
                Text(s.relation?.let { "本视频已投 ${it.coins} 枚" } ?: "投币状态未知", color = style.secondaryText)
                val maximum = if (coinLimit != null && relation != null) (coinLimit - relation.coins).coerceAtLeast(0) else 0
                if (s.coinLimit == null) Text("视频投币上限信息缺失，暂不可投币。", color = style.text)
                else if (maximum == 0 && s.relation != null) Text("已达到本视频投币上限。", color = style.text)
                Row { (1..maximum).forEach { n -> TextButton(onClick = { coinAmount = n }) { Text(if (n == coinAmount) "[$n 枚]" else "$n 枚", color = style.text) } } }
                Button(enabled = active != null && s.busy.isEmpty() && s.unknown.none { it == "coin" } && coinAmount in 1..maximum && !s.relationLoading && s.relationError == null,
                    onClick = { action { controller.coin(it, coinAmount) } }) { Text("确认投 $coinAmount 枚") }
              }
            }
            EngagementMode.FAVORITES -> {
              item(key = "folders-status") {
                Column {
                  if (s.foldersLoading) Text("正在加载收藏夹…", color = style.text)
                  s.foldersError?.let { Text(it, color = style.text) }
                  if (s.foldersLoaded && s.folders.isEmpty()) Text("没有可用收藏夹，请先在官方客户端创建。", color = style.text)
                }
              }
              items(s.folders, key = { "folder-${it.id}" }) { folder ->
                Row(Modifier.fillMaxWidth()) {
                  Checkbox(checked = folder.id in s.selectedFolders, enabled = active != null && s.busy.isEmpty() && "favorite" !in s.unknown,
                      onCheckedChange = { action { controller.selectFolder(it, folder) } })
                  Text(folder.title, color = style.text, modifier = Modifier.padding(top = 12.dp))
                }
              }
              item(key = "save-folders") { Button(enabled = active != null && s.busy.isEmpty() && "favorite" !in s.unknown && s.foldersLoaded && !s.foldersLoading && s.foldersError == null,
                  onClick = { action(controller::favorite) }) { Text("保存收藏夹选择") } }
            }
            EngagementMode.COMMENTS -> {
              item(key = "thread-header") {
                Column {
                  s.root?.let { root ->
                    Text("${root.name}：${root.text}", color = style.text)
                    TextButton(onClick = { action { controller.thread(it, null) } }) { Text("返回全部评论", color = style.text) }
                  }
                  if (s.commentsLoaded && s.comments.isEmpty()) Text("暂无评论", color = style.text)
                }
              }
              items(s.comments, key = { "reply-${it.id}" }) { comment ->
                Column(Modifier.fillMaxWidth().border(1.dp, style.border).padding(8.dp)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserAvatar(app, comment.avatar, comment.name, palette, Modifier.size(36.dp))
                    Column {
                      Text(comment.name, color = style.text)
                      comment.created?.let { created -> Text(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(created * 1000)), color = style.secondaryText) }
                    }
                  }
                  Text(comment.text, color = style.text)
                  Row {
                    TextButton(onClick = { action { controller.reply(it, comment) } }) { Text("回复", color = style.text) }
                    if (s.root == null && comment.replies != 0) TextButton(onClick = { action { controller.thread(it, comment) } }) { Text(comment.replies?.let { "查看 $it 条回复" } ?: "查看回复", color = style.text) }
                    if (comment.uid == id?.uid) TextButton(enabled = active != null && s.busy.isEmpty() && "delete" !in s.unknown,
                        onClick = { action { deletion = comment } }) { Text("删除", color = style.text) }
                  }
                  if (deletion == comment) Row {
                    TextButton(onClick = { action { controller.delete(it, comment) }; deletion = null }) { Text("确认删除自己的评论", color = style.text) }
                    TextButton(onClick = { deletion = null }) { Text("取消", color = style.text) }
                  }
                }
              }
              item(key = "comment-page") {
                Column {
                  if (s.commentsLoading) Text("正在加载评论…", color = style.text)
                  s.commentsError?.let { Text(it, color = style.text) }
                  if (!s.commentsLoading && (s.more || s.commentsError != null)) TextButton(onClick = { action(controller::page) }) { Text(if (s.commentsError != null) "重试本页" else "加载更多", color = style.text) }
                  if (s.comments.size >= 100) Text("仅保留最近 100 条；继续加载会移动窗口，刷新可从头查看。", color = style.secondaryText)
                  if (("comment" in s.unknown || "delete" in s.unknown) && s.unknown.filter { it == "comment" || it == "delete" }.all { it in s.reconciled } && s.commentsLoaded && !s.commentsLoading && s.commentsError == null) {
                    Text("热门列表未出现评论不能证明提交失败；必要时请在官方客户端核对自己的评论。", color = style.text)
                    TextButton(onClick = { action(controller::acknowledgeComment) }) { Text("我已核对自己的评论，结束未确认操作", color = style.text) }
                  }
                }
              }
            }
          }
        }
        if (s.mode == EngagementMode.COMMENTS) {
          Column(Modifier.fillMaxWidth()) {
            s.inputHint?.let { Text(it, color = style.secondaryText) }
            if (s.inputDisabled) Text("该视频暂不允许发表评论。", color = style.text)
            s.replyTarget?.let { target ->
              Row { Text("回复 ${target.name}", color = style.text); if (target != s.root) TextButton(onClick = { action { controller.reply(it, null) } }) { Text("取消回复", color = style.text) } }
            }
            val handle = remember { InputFieldHandle() }
            TextButton(onClick = { action { handle.system() } }) { Text("系统键盘", color = style.secondaryText) }
            var input by remember { mutableStateOf(TextFieldValue(s.draft)) }
            LaunchedEffect(s.draft) { if (input.text != s.draft) input = TextFieldValue(s.draft) }
            AppInputField("comment-${id?.generation}", input, { value -> action {
                  controller.draft(it, value.text)
                  val accepted = controller.state.value.draft
                  input = if (accepted == value.text) value else TextFieldValue(accepted, androidx.compose.ui.text.TextRange(accepted.length))
                } },
                app.inputController, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 90.dp).border(1.dp, style.border).padding(8.dp),
                options = InputFieldOptions(InputFieldKind.TEXT), imeAction = ImeAction.Default, handle = handle,
                textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = {})
            Button(enabled = active != null && s.busy.isEmpty() && "comment" !in s.unknown && s.draft.isNotBlank() && !s.inputDisabled && s.commentsLoaded && !s.commentsLoading && s.commentsError == null,
                onClick = { action { controller.post(it); app.inputController.hide() } }) { Text(if (s.replyTarget == null) "发表评论" else "发送回复") }
          }
        }
      }
    }
  }
}
