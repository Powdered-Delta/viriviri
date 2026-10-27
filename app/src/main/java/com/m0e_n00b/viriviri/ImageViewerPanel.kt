package com.m0e_n00b.viriviri

import android.content.Intent
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Shared visual component. Its host launches native sharing; it owns no scene or video output. */
@Composable
internal fun ImageViewerPanel(controller: ImageViewerController, onShare: (Intent) -> Boolean,
    palette: CinemaPalette = CinemaPalette.DARK, modifier: Modifier = Modifier,
    hostKey: Any? = null, hostActive: Boolean = true) {
  val state by controller.state.collectAsState()
  if (state.source == null) return
  val token = state.token
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val hostOwner = hostKey ?: LocalContext.current
  var lease by remember(token, lifecycle) { mutableStateOf<ImageViewerLease?>(null) }
  DisposableEffect(token, lifecycle, hostOwner, hostActive) {
    fun sync() {
      if (hostActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
        if (lease == null) lease = controller.claim(token, hostOwner) { hostActive && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
      } else { lease?.let(controller::release); lease = null }
    }
    val observer = LifecycleEventObserver { _, _ -> sync() }
    lifecycle.addObserver(observer); sync()
    onDispose { lifecycle.removeObserver(observer); lease?.let(controller::release); lease = null }
  }
  val currentShare by rememberUpdatedState(onShare)
  fun action(block: (ImageViewerLease) -> Unit) { lease?.takeIf(controller::valid)?.let(block) }
  HostBackHandler { action(controller::close) }
  var scale by remember(token) { mutableFloatStateOf(1f) }
  var offset by remember(token) { mutableStateOf(Offset.Zero) }
  var viewport by remember(token) { mutableStateOf(IntSize.Zero) }
  fun transform(zoom: Float, pan: Offset) {
    scale = (scale * zoom).coerceIn(1f, 8f)
    val image = state.image
    val fit = if (image != null && viewport.width > 0 && viewport.height > 0)
      minOf(viewport.width.toFloat() / image.bitmap.width, viewport.height.toFloat() / image.bitmap.height) else 0f
    val maximumX = ((image?.bitmap?.width ?: 0) * fit * scale - viewport.width).coerceAtLeast(0f) / 2f
    val maximumY = ((image?.bitmap?.height ?: 0) * fit * scale - viewport.height).coerceAtLeast(0f) / 2f
    offset = Offset((offset.x + pan.x).coerceIn(-maximumX, maximumX), (offset.y + pan.y).coerceIn(-maximumY, maximumY))
  }
  Surface(color = style.surface, modifier = modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("图片", color = style.text, modifier = Modifier.weight(1f))
        IconButton(enabled = state.image != null && !state.exporting, onClick = { action(controller::save) }) {
          Icon(Icons.Default.Download, "保存原图到本地", tint = style.text)
        }
        IconButton(enabled = state.image != null && !state.exporting, onClick = { action { controller.share(it) { intent -> currentShare(intent) } } }) {
          Icon(Icons.Default.Share, "分享原图", tint = style.text)
        }
        IconButton(onClick = { action(controller::close) }) { Icon(Icons.Default.Close, "关闭图片", tint = style.text) }
      }
      Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().background(style.surfaceStrong)
          .onSizeChanged { viewport = it; transform(1f, Offset.Zero) }
          .pointerInput(token, state.image) { detectTransformGestures { _, pan, zoom, _ -> transform(zoom, pan) } },
          contentAlignment = Alignment.Center) {
        val image = state.image
        val visual = Modifier.fillMaxSize().graphicsLayer {
          scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        }
        val activeLease = lease?.takeIf { it.host == state.activeHost && controller.valid(it) }
        if (image?.animation != null && activeLease != null) {
          key(token, activeLease.host) {
            AndroidView(factory = { context -> ImageView(context).apply {
              scaleType = ImageView.ScaleType.FIT_CENTER
              contentDescription = "评论原始动图"
            } }, modifier = visual, update = { view -> controller.bind(activeLease, view) },
                onRelease = { view -> controller.unbind(activeLease, view) })
          }
        } else if (image != null) Image(image.bitmap.asImageBitmap(), "评论原图", visual, contentScale = ContentScale.Fit)
        else if (state.loading) CircularProgressIndicator(color = style.accent)
        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
          Text(state.error ?: "图片加载失败", color = style.text)
          TextButton(onClick = { action(controller::retry) }) { Text("重试", color = style.accent) }
        }
      }
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (state.image?.animation != null) {
          IconButton(onClick = { action(controller::togglePlayback) }) {
            Icon(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (state.playing) "暂停动图" else "播放动图", tint = style.text)
          }
          Text(if (state.playing) "播放中" else "已暂停", color = style.secondaryText)
        }
        IconButton(enabled = state.image != null && scale > 1f, onClick = { transform(1f / 1.5f, Offset.Zero) }) { Icon(Icons.Default.ZoomOut, "缩小", tint = style.text) }
        Text("${(scale * 100).toInt()}%", color = style.secondaryText)
        IconButton(enabled = state.image != null && scale < 8f, onClick = { transform(1.5f, Offset.Zero) }) { Icon(Icons.Default.ZoomIn, "放大", tint = style.text) }
        IconButton(onClick = { scale = 1f; offset = Offset.Zero }) { Icon(Icons.Default.FitScreen, "适应窗口", tint = style.text) }
      }
      state.image?.let { Text("${it.width} × ${it.height} · 原始文件 ${(it.bytes.size / 1024)} KB", color = style.secondaryText) }
      state.image?.animation?.let { Text("${it.format} · 暂停保留当前帧", color = style.secondaryText) }
      if (state.image?.animation?.format in setOf("GIF", "动态 WebP")) Text("继续播放将从头开始", color = style.secondaryText)
      state.image?.animationNotice?.let { Text(it, color = style.secondaryText) }
      if (state.exporting) Text("正在处理原图…", color = style.secondaryText)
      state.message?.let { Text(it, color = style.text) }
    }
  }
}
