package com.m0e_n00b.viriviri

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@Composable
internal fun EngagementScreen(app: ViriViriAppState, palette: CinemaPalette) {
  val s by app.engagement.state.collectAsState()
  val controller = app.engagement
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val id = s.identity
  val ui by app.state.collectAsState()
  val selectedVideoId = ui.selected?.videoId
  key(id, s.window, s.mode) {
    val window = s.window
    val list = rememberLazyListState()
    var lease by remember { mutableStateOf<EngagementView?>(null) }
    var restored by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf<VideoComment?>(null) }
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
          if (lease == null && id != null) lease = controller.claim(id) {
            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && app.state.value.engagementOpen &&
                app.state.value.selected?.videoId == id.videoId && !app.state.value.accountOpen && !app.state.value.profileOpen
          }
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
      if (app.imageViewer.state.value.source != null) {
        action { app.closeImageViewer() }
      } else {
        if (id == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) app.closeUnavailableEngagement(selectedVideoId)
        action { value ->
          controller.saveScroll(value, window, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
          if (s.root != null) controller.thread(value, null) else app.closeEngagement(value)
        }
      }
    }
    // Consume Back while restoring too, so the retained Viewer cannot navigate underneath the overlay.
    HostBackHandler(onBack = close)
    Surface(color = style.surface, modifier = Modifier.fillMaxSize()) {
      Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          TextButton(onClick = close) { Text(if (s.root != null) "返回全部评论" else "返回详情", color = style.text) }
          TextButton(enabled = active != null && s.busy.isEmpty(), onClick = { action(controller::refresh) }) { Text("刷新评论", color = style.text) }
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          item(key = "status") {
            Column {
              if (id == null) Text("视频标识尚未加载，请返回并重试视频详情。", color = style.text)
              if (id != null && id.uid == null) TextButton(onClick = { action { app.openEngagementLogin(it) } }) { Text("登录后发表评论", color = style.text) }
              if (s.busy.any { it in setOf("comment", "delete") }) Text("正在提交评论操作…", color = style.secondaryText)
              s.commentMessage?.let { Text(it, color = style.text) }
              if (s.unknown.any { it in setOf("comment", "delete") }) Text("有评论操作结果未确认，正在读取列表；不会直接重发。", color = style.text)
            }
          }
          when (s.mode) {
            EngagementMode.OVERVIEW, EngagementMode.COINS, EngagementMode.FAVORITES -> Unit
            EngagementMode.COMMENTS -> {
              item(key = "thread-header") {
                Column {
                  s.root?.let { root ->
                    Text(root.name, color = style.text)
                    CommentBody(root, app, palette, id?.videoId) { picture -> action { app.openCommentImage(it, root, picture) } }
                    CommentActions(root, s, active != null, style,
                        onLike = { action { controller.likeComment(it, root) } },
                        onReply = { action { controller.reply(it, root) } },
                        onRetry = { action { controller.retryCommentVote(it, root) } })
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
                  CommentBody(comment, app, palette, id?.videoId) { picture -> action { app.openCommentImage(it, comment, picture) } }
                  CommentActions(comment, s, active != null, style,
                      onLike = { action { controller.likeComment(it, comment) } },
                      onReply = { action { controller.reply(it, comment) } },
                      onRetry = { action { controller.retryCommentVote(it, comment) } })
                  if (s.root == null) {
                    for (child in comment.previews) {
                      Column(Modifier.fillMaxWidth().background(style.surfaceStrong).padding(horizontal = 8.dp)) {
                        val parent = if (child.parent == comment.id) comment
                          else comment.previews.firstOrNull { it.id == child.parent }
                        TextButton(enabled = active != null, onClick = { action { controller.thread(it, comment) } }) {
                          Text(if (parent != null) "${child.name} 回复 ${parent.name}" else child.name, color = style.text)
                        }
                        VideoRichText(child.text, app, palette, id?.videoId, emotes = child.emotes, maxLines = 2,
                            onOpen = { action { controller.thread(it, comment) } })
                        if (child.pictures.isNotEmpty()) Text("含图片 · 进入楼中楼查看", color = style.secondaryText)
                      }
                    }
                    if (comment.previews.isNotEmpty() || comment.replies != 0) TextButton(enabled = active != null,
                        onClick = { action { controller.thread(it, comment) } }) {
                      Text(comment.replies?.let { "查看全部 $it 条回复" } ?: "查看回复", color = style.text)
                    }
                  }
                  Row {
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

/** The same controls project one controller-owned vote in parent and full-thread rows. */
@Composable
private fun CommentActions(comment: VideoComment, state: EngagementState, active: Boolean,
    style: WorkbenchPanelStyle, onLike: () -> Unit, onReply: () -> Unit, onRetry: () -> Unit) {
  val vote = state.commentVotes[comment.id] ?: CommentVote(comment.likeCount, comment.liked)
  val anonymous = state.identity?.uid == null
  val count = vote.count?.toString() ?: "—"
  Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton(enabled = active && state.busy.isEmpty() && !vote.uncertain &&
          (anonymous || vote.liked != null), onClick = onLike,
          modifier = Modifier.heightIn(min = 48.dp).semantics {
            contentDescription = (if (vote.liked == true) "取消评论点赞" else "点赞评论") +
                (vote.count?.let { "，$it 个赞" } ?: "，点赞数未知")
          }) {
        if (vote.pending) CircularProgressIndicator(Modifier.size(20.dp), color = style.accent, strokeWidth = 2.dp)
        else Icon(if (vote.liked == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
            contentDescription = null, tint = if (vote.liked == true) style.accent else style.secondaryText,
            modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(count, color = if (vote.liked == true) style.accent else style.secondaryText)
      }
      IconButton(enabled = active && !state.inputDisabled, onClick = onReply) {
        Icon(Icons.AutoMirrored.Outlined.Reply, "回复 ${comment.name}", tint = style.secondaryText)
      }
      if (!anonymous && vote.liked == null && !vote.uncertain) Text("点赞状态暂不可用", color = style.secondaryText,
          style = MaterialTheme.typography.caption)
    }
    vote.message?.let { Text(it, color = style.secondaryText, style = MaterialTheme.typography.caption) }
    if (vote.uncertain) TextButton(enabled = active && state.busy.isEmpty() && !vote.reading, onClick = onRetry) {
      Text(if (vote.reading) "正在读取点赞状态…" else "重试读取点赞状态", color = style.text)
    }
  }
}
