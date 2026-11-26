package com.m0e_n00b.viriviri

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

@Composable
internal fun EngagementScreen(app: ViriViriAppState, palette: CinemaPalette, inline: Boolean = false) {
  val controller = app.engagement
  if (!app.supports(PlatformFeature.LEGACY_INTERACTIONS) || controller == null) {
    Text(stringResource(R.string.comments_interactions_unavailable))
    return
  }
  val s by controller.state.collectAsState()
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val id = s.identity
  val ui by app.state.collectAsState()
  val mediaIdentity = ui.selected?.identity
  key(id, mediaIdentity, s.window, s.mode) {
    val window = s.window
    val list = rememberLazyListState()
    var lease by remember { mutableStateOf<EngagementView?>(null) }
    var restored by remember { mutableStateOf(false) }
    var deletion by remember { mutableStateOf<VideoComment?>(null) }
    val handle = remember { InputFieldHandle() }
    var composerExpanded by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf(TextFieldValue(s.draft)) }
    LaunchedEffect(s.draft) { if (input.text != s.draft) input = TextFieldValue(s.draft) }
    DisposableEffect(id, mediaIdentity, window, lifecycle) {
      fun release() {
        handle.dismiss()
        input = input.copy(composition = null)
        composerExpanded = false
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
                mediaIdentity != null && app.currentLegacyMedia(id.videoId) == mediaIdentity && !app.state.value.accountOpen && !app.state.value.profileOpen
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
    LaunchedEffect(composerExpanded, active) {
      if (composerExpanded && active != null) {
        withFrameNanos { }
        handle.internal()
      }
    }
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
        if (id == null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) app.closeUnavailableEngagement(mediaIdentity)
        action { value ->
          controller.saveScroll(value, window, ListScrollPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset))
          handle.dismiss()
          if (s.root != null) controller.thread(value, null) else app.closeEngagement(value)
        }
      }
    }
    // Consume Back while restoring too, so the retained Viewer cannot navigate underneath the overlay.
    if (!inline || s.root != null || app.imageViewer.state.collectAsState().value.source != null) HostBackHandler(onBack = close)
    WorkbenchPage(style = style) {
      WorkbenchPageHeader(if (s.root != null) stringResource(R.string.comments_thread) else stringResource(R.string.detail_comments), style, leading = {
        if (!inline || s.root != null) PanelIconButton(Icons.AutoMirrored.Filled.ArrowBack, if (s.root != null) stringResource(R.string.comments_back_all) else stringResource(R.string.comments_back_details), style, onClick = close)
      }) {
        PanelIconButton(Icons.Filled.Refresh, stringResource(R.string.comments_refresh), style, enabled = active != null && s.busy.isEmpty(),
            onClick = { action { handle.dismiss(); composerExpanded = false; controller.refresh(it) } })
      }
      LazyColumn(state = list, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "status") {
          Column {
            if (id == null) Text(stringResource(R.string.comments_missing_video), color = style.text)
            if (id != null && id.uid == null) TextButton(onClick = { action { app.openEngagementLogin(it) } }) { Text(stringResource(R.string.comments_sign_in), color = style.text) }
            if (s.busy.any { it in setOf("comment", "delete") }) Text(stringResource(R.string.comments_submitting), color = style.secondaryText)
            s.commentMessage?.let { Text(it, color = style.text) }
            if (s.unknown.any { it in setOf("comment", "delete") }) Text(stringResource(R.string.comments_unconfirmed), color = style.text)
          }
        }
        when (s.mode) {
          EngagementMode.OVERVIEW, EngagementMode.COINS, EngagementMode.FAVORITES -> Unit
          EngagementMode.COMMENTS -> {
            item(key = "thread-header") {
              Column {
                s.root?.let { root ->
                  Text(root.name, color = style.text)
                  CommentBody(root, app, palette, mediaIdentity?.takeIf { it.videoId == id?.videoId }) { picture -> action { app.openCommentImage(it, root, picture) } }
                  CommentActions(root, s, active != null, style,
                      onLike = { action { controller.likeComment(it, root) } },
                      onReply = { action { controller.reply(it, root); composerExpanded = true } },
                      onRetry = { action { controller.retryCommentVote(it, root) } })
                }
                if (s.commentsLoaded && s.comments.isEmpty()) Text(stringResource(R.string.comments_empty), color = style.text)
              }
            }
            items(s.comments, key = { "reply-${it.id}" }) { comment ->
              Column(Modifier.fillMaxWidth().border(1.dp, style.border, MaterialTheme.shapes.medium)
                  .padding(LocalWorkbenchTheme.current.cardInset)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  UserAvatar(app, comment.avatar, comment.name, palette, Modifier.size(36.dp))
                  Column {
                    Text(comment.name, color = style.text)
                    comment.created?.let { created -> Text(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(created * 1000)), color = style.secondaryText) }
                  }
                }
                CommentBody(comment, app, palette, mediaIdentity?.takeIf { it.videoId == id?.videoId }) { picture -> action { app.openCommentImage(it, comment, picture) } }
                CommentActions(comment, s, active != null, style,
                    onLike = { action { controller.likeComment(it, comment) } },
                    onReply = { action { controller.reply(it, comment); composerExpanded = true } },
                    onRetry = { action { controller.retryCommentVote(it, comment) } })
                if (s.root == null) {
                  for (child in comment.previews) key(comment.id, child.id) {
                    Column(Modifier.fillMaxWidth().background(style.surfaceStrong).padding(horizontal = 8.dp)) {
                      val parent = if (child.parent == comment.id) comment
                        else comment.previews.firstOrNull { it.id == child.parent }
                      TextButton(enabled = active != null, onClick = { action { controller.thread(it, comment) } }) {
                        Text(if (parent != null) stringResource(R.string.comments_reply_attribution, child.name, parent.name) else child.name, color = style.text)
                      }
                      VideoRichText(child.text, app, palette, mediaIdentity?.takeIf { it.videoId == id?.videoId }, emotes = child.emotes, maxLines = 2,
                          onOpen = { action { controller.thread(it, comment) } })
                      if (child.pictures.isNotEmpty()) Text(stringResource(R.string.comments_thread_images), color = style.secondaryText)
                    }
                  }
                  if (comment.previews.isNotEmpty() || comment.replies != 0) TextButton(enabled = active != null,
                      onClick = { action { controller.thread(it, comment) } }) {
                    Text(comment.replies?.let { pluralStringResource(R.plurals.comments_all_replies, it, it) } ?: stringResource(R.string.comments_view_replies), color = style.text)
                  }
                }
                Row {
                  if (comment.uid == id?.uid) TextButton(enabled = active != null && s.busy.isEmpty() && "delete" !in s.unknown,
                      onClick = { action { deletion = comment } }) { Text(stringResource(R.string.common_delete), color = style.text) }
                }
                if (deletion == comment) Row {
                  TextButton(onClick = { action { controller.delete(it, comment) }; deletion = null }) { Text(stringResource(R.string.comments_confirm_delete), color = style.text) }
                  TextButton(onClick = { deletion = null }) { Text(stringResource(R.string.common_cancel), color = style.text) }
                }
              }
            }
            item(key = "comment-page") {
              Column {
                if (s.commentsLoading) Text(stringResource(R.string.cockpit_comments_loading), color = style.text)
                s.commentsError?.let { Text(it, color = style.text) }
                if (s.commentSignInRequired) Text(stringResource(R.string.guest_mode_comments_limit), color = style.secondaryText)
                if (!s.commentsLoading) {
                  if (id?.uid != null && (s.commentSignInRequired || (s.commentAccountPages && (s.more || s.commentsError != null)))) {
                    TextButton(enabled = active != null && s.busy.isEmpty(), onClick = { action(controller::pageWithAccount) }) {
                      Text(stringResource(if (s.commentSignInRequired || s.commentsError != null)
                        R.string.guest_mode_comments_retry else R.string.guest_mode_comments_more), color = style.text)
                    }
                  } else if (!s.commentSignInRequired && !s.commentAccountPages && (s.more || s.commentsError != null)) {
                    TextButton(onClick = { action(controller::page) }) {
                      Text(stringResource(if (s.commentsError != null) R.string.comments_retry_page else R.string.list_loading_more), color = style.text)
                    }
                  }
                }
                if (s.comments.size >= 100) Text(stringResource(R.string.comments_window), color = style.secondaryText)
                if (("comment" in s.unknown || "delete" in s.unknown) && s.unknown.filter { it == "comment" || it == "delete" }.all { it in s.reconciled } && s.commentsLoaded && !s.commentsLoading && s.commentsError == null) {
                  Text(stringResource(R.string.comments_verify_official), color = style.text)
                  TextButton(onClick = { action(controller::acknowledgeComment) }) { Text(stringResource(R.string.comments_acknowledge), color = style.text) }
                }
              }
            }
          }
        }
      }
      if (s.mode == EngagementMode.COMMENTS) {
        Column(Modifier.fillMaxWidth()) {
          if (s.guestMode && id?.uid != null) IncognitoInteractionNotice(style)
          if (!composerExpanded) {
            TextButton(enabled = active != null && !s.inputDisabled, modifier = Modifier.fillMaxWidth(),
                onClick = { action { composerExpanded = true } }) {
              Icon(Icons.Filled.Edit, stringResource(R.string.comments_expand_reply), tint = style.secondaryText)
              Spacer(Modifier.width(8.dp))
              Text(s.draft.ifBlank { s.replyTarget?.let { stringResource(R.string.comments_reply_to, it.name) } ?: s.inputHint ?: stringResource(R.string.comments_write) },
                  color = style.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            if (s.inputDisabled) Text(stringResource(R.string.comments_disabled), color = style.secondaryText)
          } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
              Text(s.replyTarget?.let { stringResource(R.string.comments_reply_to, it.name) } ?: stringResource(R.string.comments_post), color = style.text,
                  maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
              if (s.replyTarget != null && s.replyTarget != s.root) PanelIconButton(Icons.Filled.Close, stringResource(R.string.comments_cancel_recipient), style,
                  onClick = { action { controller.reply(it, null) } })
              PanelIconButton(Icons.Filled.Keyboard, stringResource(handle.alternateKeyboardLabelRes), style, enabled = active != null,
                  onClick = { action { handle.switchKeyboard() } })
              PanelIconButton(Icons.Filled.ExpandMore, stringResource(R.string.comments_collapse_reply), style,
                  onClick = { handle.dismiss(); composerExpanded = false })
              PanelIconButton(Icons.AutoMirrored.Filled.Send, if (s.replyTarget == null) stringResource(R.string.comments_post) else stringResource(R.string.comments_send_reply), style,
                  busy = "comment" in s.busy,
                  enabled = active != null && s.busy.isEmpty() && "comment" !in s.unknown && s.draft.isNotBlank() &&
                      !s.inputDisabled && s.commentsLoaded && !s.commentsLoading && s.commentsError == null,
                  onClick = { action { handle.dismiss(); controller.post(it) } })
            }
            s.inputHint?.let { Text(it, color = style.secondaryText, style = MaterialTheme.typography.caption) }
            if (s.inputDisabled) Text(stringResource(R.string.comments_disabled), color = style.text)
            AppInputField("comment-${id?.generation}", input, { value -> action {
                  controller.draft(it, value.text)
                  val accepted = controller.state.value.draft
                  input = if (accepted == value.text) value else TextFieldValue(accepted, androidx.compose.ui.text.TextRange(accepted.length))
                } },
                app.inputController, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp, max = 90.dp).border(1.dp, style.border, MaterialTheme.shapes.small)
                    .padding(LocalWorkbenchTheme.current.fieldInset),
                options = InputFieldOptions(InputFieldKind.TEXT, singleLine = false), imeAction = ImeAction.None, handle = handle,
                readoutLabel = s.replyTarget?.let { stringResource(R.string.comments_reply_to, it.name) } ?: stringResource(R.string.comments_post),
                admitted = { lease?.let { restored && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && controller.valid(it) } == true },
                textStyle = TextStyle(color = style.text), cursorColor = style.text, onEditorAction = {})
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
  val reading = state.readingCommentVote == comment.id
  val count = vote.count?.toString() ?: "—"
  val action = stringResource(if (vote.liked == true) R.string.comments_unlike else R.string.comments_like)
  val description = vote.count?.let { stringResource(R.string.comments_like_description, action, it) }
      ?: stringResource(R.string.comments_like_unknown, action)
  Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton(enabled = active && state.busy.isEmpty() && !vote.uncertain && state.readingCommentVote == null &&
          (anonymous || vote.liked != null || state.guestMode), onClick = onLike,
          modifier = Modifier.heightIn(min = 48.dp).semantics {
            contentDescription = description
          }) {
        if (vote.pending || reading) CircularProgressIndicator(Modifier.size(20.dp), color = style.accent, strokeWidth = 2.dp)
        else Icon(if (vote.liked == true) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
            contentDescription = null, tint = if (vote.liked == true) style.highlightText else style.secondaryText,
            modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(count, color = if (vote.liked == true) style.text else style.secondaryText)
      }
      PanelIconButton(Icons.AutoMirrored.Outlined.Reply, stringResource(R.string.comments_reply_to, comment.name), style,
          enabled = active && !state.inputDisabled, onClick = onReply)
      if (!anonymous && vote.liked == null && !vote.uncertain &&
          (!state.guestMode || state.unavailableCommentVote == comment.id)) {
        Text(stringResource(R.string.comments_vote_unavailable), color = style.secondaryText,
            style = MaterialTheme.typography.caption)
      }
    }
    vote.message?.let { Text(it, color = style.secondaryText, style = MaterialTheme.typography.caption) }
    if (vote.uncertain) TextButton(enabled = active && state.busy.isEmpty() && !vote.reading, onClick = onRetry) {
      Text(if (vote.reading) stringResource(R.string.comments_vote_loading) else stringResource(R.string.comments_vote_retry), color = style.text)
    }
  }
}
