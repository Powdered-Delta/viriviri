package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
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
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPage
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPageHeader
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

@Composable
private fun ImageViewerFeedback.displayText(): String =
    httpCode?.let { stringResource(messageRes, it) } ?: stringResource(messageRes)

/** Shared visual component. Its host launches native sharing; it owns no scene or video output. */
@Composable
internal fun ImageViewerPanel(controller: ImageViewerController, onShare: (Intent) -> Boolean,
    palette: CinemaPalette = LocalWorkbenchTheme.current.palette, modifier: Modifier = Modifier,
    hostKey: Any? = null, hostActive: Boolean = true) {
  val state by controller.state.collectAsState()
  if (state.source == null) return
  val token = state.token
  val style = LocalWorkbenchTheme.current.panelFor(palette)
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
  val animationDescription = stringResource(R.string.image_original_animated_comment)
  WorkbenchPage(modifier, style) {
    WorkbenchPageHeader(stringResource(R.string.image_viewer_title), style) {
      PanelIconButton(Icons.Default.Download, stringResource(R.string.image_save_original), style, enabled = state.image != null && !state.exporting) {
        action(controller::save)
      }
      PanelIconButton(Icons.Default.Share, stringResource(R.string.image_share_original), style, enabled = state.image != null && !state.exporting) {
        action { controller.share(it) { intent -> currentShare(intent) } }
      }
      PanelIconButton(Icons.Default.Close, stringResource(R.string.image_close), style) { action(controller::close) }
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
          } }, modifier = visual, update = { view ->
              view.contentDescription = animationDescription
              controller.bind(activeLease, view)
            },
              onRelease = { view -> controller.unbind(activeLease, view) })
        }
      } else if (image != null) Image(image.bitmap.asImageBitmap(), stringResource(R.string.image_original_comment), visual, contentScale = ContentScale.Fit)
      else if (state.loading) CircularProgressIndicator(color = style.accent)
      else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(state.error?.displayText() ?: stringResource(R.string.image_load_failed), color = style.text)
        TextButton(onClick = { action(controller::retry) }) { Text(stringResource(R.string.retry), color = style.highlightText) }
      }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
      if (state.image?.animation != null) {
        PanelIconButton(if (state.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (state.playing) stringResource(R.string.image_pause_animation) else stringResource(R.string.image_play_animation), style) { action(controller::togglePlayback) }
        Text(if (state.playing) stringResource(R.string.image_anim_playing) else stringResource(R.string.image_anim_paused), color = style.secondaryText)
      }
      PanelIconButton(Icons.Default.ZoomOut, stringResource(R.string.image_zoom_out), style, enabled = state.image != null && scale > 1f) { transform(1f / 1.5f, Offset.Zero) }
      Text(stringResource(R.string.nav_percentage, (scale * 100).toInt()), color = style.secondaryText)
      PanelIconButton(Icons.Default.ZoomIn, stringResource(R.string.image_zoom_in), style, enabled = state.image != null && scale < 8f) { transform(1.5f, Offset.Zero) }
      PanelIconButton(Icons.Default.FitScreen, stringResource(R.string.image_fit), style) { scale = 1f; offset = Offset.Zero }
    }
    state.image?.let { Text(stringResource(R.string.image_original_size, it.width, it.height, it.bytes.size / 1024), color = style.secondaryText) }
    state.image?.animation?.let { animation ->
      val format = if (animation.format == "WebP") stringResource(R.string.image_animated_webp) else animation.format
      Text(stringResource(R.string.image_anim_frame, format), color = style.secondaryText)
    }
    if (state.image?.animation?.restartsOnResume == true) Text(stringResource(R.string.image_anim_restart), color = style.secondaryText)
    state.image?.animationNoticeRes?.let { Text(stringResource(it), color = style.secondaryText) }
    if (state.exporting) Text(stringResource(R.string.image_exporting), color = style.secondaryText)
    state.message?.let { Text(it.displayText(), color = style.text) }
  }
}
