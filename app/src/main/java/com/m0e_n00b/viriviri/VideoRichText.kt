package com.m0e_n00b.viriviri

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Shared description/comment renderer; callbacks carry the displayed media request, never a player. */
@Composable
internal fun VideoRichText(text: String, app: ViriViriAppState, palette: CinemaPalette, identity: MediaIdentity?,
    modifier: Modifier = Modifier, emotes: List<CommentEmote> = emptyList(), maxLines: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {}, onOpen: (() -> Unit)? = null) {
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val target = app.textPlaybackTarget(identity)
  val times = remember(text) { videoTimeLinks(text) }
  val rendered = remember(text, emotes, times, style.accent) {
    buildAnnotatedString {
      val pattern = emotes.takeIf { it.isNotEmpty() }?.joinToString("|") { Regex.escape(it.token) }?.let(::Regex)
      val matches = pattern?.findAll(text)?.toList().orEmpty()
      var offset = 0
      val timesAt = times.associateBy { it.start }
      // Build links per original source range so inline images cannot shift time offsets.
      fun appendSegment(end: Int) {
        while (offset < end) {
          val time = timesAt[offset]?.takeIf { it.end <= end }
          if (time != null) {
            pushStringAnnotation("video-time", "${time.seconds}")
            pushStyle(SpanStyle(color = style.highlightText, textDecoration = TextDecoration.Underline))
            append(text.substring(time.start, time.end)); pop(); pop(); offset = time.end
          } else { append(text[offset]); offset++ }
        }
      }
      for (match in matches) {
        appendSegment(match.range.first)
        appendInlineContent(match.value, match.value)
        offset = match.range.last + 1
      }
      appendSegment(text.length)
    }
  }
  var layout by remember(rendered, maxLines) { mutableStateOf<TextLayoutResult?>(null) }
  var feedback by remember(target, text) { mutableStateOf<String?>(null) }
  fun seek(seconds: Long): Boolean {
    val okay = target != null && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && app.seekText(target, seconds)
    feedback = if (okay) null else "该时间超出视频范围，或视频尚未就绪"
    return okay
  }
  val inline = emotes.associate { emote -> emote.token to InlineTextContent(
      Placeholder(24.sp, 24.sp, PlaceholderVerticalAlign.Center)) {
    ContentImage(app, emote.url, emote.token, palette, Modifier.fillMaxSize(), emote.token)
  } }
  Column(modifier) {
    Text(rendered, color = style.secondaryText, maxLines = maxLines, overflow = TextOverflow.Ellipsis,
        inlineContent = inline, onTextLayout = { layout = it; onTextLayout(it) },
        modifier = Modifier.fillMaxWidth().pointerInput(rendered, target, maxLines, onOpen) {
          detectTapGestures { position ->
            val measured = layout ?: return@detectTapGestures
            val line = measured.getLineForVerticalPosition(position.y)
            if (measured.isLineEllipsized(line) && position.x >= measured.getLineRight(line)) return@detectTapGestures
            val offset = measured.getOffsetForPosition(position)
            if (offset >= rendered.length || !measured.getBoundingBox(offset).contains(position) ||
                offset >= measured.getLineEnd(line, visibleEnd = true)) return@detectTapGestures
            val seconds = rendered.getStringAnnotations("video-time", offset, offset).firstOrNull()?.item?.toLongOrNull()
            if (seconds != null) seek(seconds) else onOpen?.invoke()
          }
        }.semantics {
          customActions = listOfNotNull(onOpen?.let { open -> CustomAccessibilityAction("查看楼中楼") { open(); true } }) + times.take(20).map { link ->
            CustomAccessibilityAction("跳转至 ${text.substring(link.start, link.end)}") { seek(link.seconds) }
          }
        })
    feedback?.let { Text(it, color = style.secondaryText) }
  }
}

/** Images share existing sampled decoding and a separate 24-entry, ref-counted cache. */
@Composable
private fun ContentImage(app: ViriViriAppState, url: String, label: String, palette: CinemaPalette,
    modifier: Modifier, fallback: String = "图片加载失败，点击重试", onOpen: (() -> Unit)? = null) {
  val states by app.commentImages.states.collectAsState()
  val normalized = normalizedThumbnailUrl(url)
  val state = states[normalized]
  val style = LocalWorkbenchTheme.current.panelFor(palette)
  var attempt by remember(normalized) { mutableStateOf(0) }
  DisposableEffect(normalized, attempt) {
    val release = app.commentImages.acquire(normalized)
    onDispose { release() }
  }
  Box(modifier.background(style.surfaceStrong).clickable(enabled = onOpen != null || state == ThumbnailState.Failed) {
    if (onOpen != null) onOpen() else { app.commentImages.retry(normalized); attempt++ }
  }, contentAlignment = Alignment.Center) {
    when (state) {
      is ThumbnailState.Ready -> Image(state.bitmap.asImageBitmap(), label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
      ThumbnailState.Failed -> Text(fallback, color = style.secondaryText, fontSize = 12.sp)
      else -> Text(if (fallback.startsWith("[")) fallback else "图片加载中…", color = style.secondaryText, fontSize = 12.sp)
    }
  }
}

@Composable
internal fun CommentBody(comment: VideoComment, app: ViriViriAppState, palette: CinemaPalette, identity: MediaIdentity?,
    onOpenImage: (CommentPicture) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    VideoRichText(comment.text, app, palette, identity, emotes = comment.emotes)
    comment.pictures.forEachIndexed { index, picture ->
      val ratio = if (picture.width != null && picture.height != null) picture.width.toFloat() / picture.height else 16f / 9f
      Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
          val height = (maxWidth / ratio.coerceIn(0.1f, 10f)).coerceIn(48.dp, 160.dp)
          ContentImage(app, picture.url, "查看评论原图 ${index + 1}", palette, Modifier.fillMaxWidth().height(height),
              fallback = "缩略图加载失败，点击查看原图", onOpen = { onOpenImage(picture) })
        }
      }
    }
  }
}
