package com.m0e_n00b.viriviri

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.view.PixelCopy
import android.view.Surface
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ImmersiveTool(val isolatesPlaybackStage: Boolean = false) {
  PREVIEW, SEEK, FRAME(isolatesPlaybackStage = true),
  FRAME_HIDDEN(isolatesPlaybackStage = true), TRANSPORT_OPTIONS, CAPTIONS;

  val panelScale: Float get() = when (this) {
    FRAME, FRAME_HIDDEN -> 0.86f
    else -> 1f
  }

  val suppressesTransport: Boolean get() = this == SEEK || isolatesPlaybackStage
}

@Composable
internal fun ImmersivePlaybackTools(
    app: ViriViriAppState,
    tool: ImmersiveTool,
    position: Long,
    duration: Long,
    subtitles: Boolean,
    danmaku: Boolean,
    onSubtitles: () -> Unit,
    onDanmaku: () -> Unit,
    onSeek: (Long) -> Unit,
    onConfirm: () -> Unit,
    onHide: () -> Unit,
    onClose: () -> Unit,
    stickInput: ((Int, Int) -> Unit) -> (() -> Unit),
    capture: suspend () -> Bitmap,
) {
  val player = app.playerSession.player
  val ui by app.state.collectAsState()
  val captionMenu by app.playerSession.captions.menu.collectAsState()
  val context = LocalContext.current
  val source by app.playerSession.frameSource.collectAsState()
  val displayed by app.playerSession.renderedFrame.collectAsState()
  val generation = ui.appliedPlaybackGeneration
  val frame = displayed?.takeIf { it.generation == generation && !ui.isResolvingPlayback }
  val index = remember(source, generation) { source?.let { VideoFrameIndex(context.applicationContext, it) } }
  var step by remember(ui.selected?.identity) { mutableStateOf(FrameStep()) }
  var status by remember(ui.selected?.identity) { mutableStateOf<String?>(null) }
  var busy by remember(ui.selected?.identity) { mutableStateOf(false) }
  val scope = rememberCoroutineScope()
  fun canStep() = !player.playWhenReady && player.isCurrentMediaItemSeekable &&
      (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_ENDED)
  var playerReady by remember(player) { mutableStateOf(canStep()) }
  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) {
        playerReady = canStep()
      }
    }
    player.addListener(listener)
    playerReady = canStep()
    onDispose { player.removeListener(listener) }
  }
  val ready = frame != null && playerReady
  fun runAction(action: suspend () -> Unit) {
    if (busy) return
    busy = true
    status = null
    scope.launch {
      try {
        action()
      } catch (cancel: CancellationException) {
        throw cancel
      } catch (error: IOException) {
        status = (error as? ImageViewerFailure)?.feedback?.text(context.resources) ?: error.message
      } catch (_: RuntimeException) {
        status = "操作失败，请重试"
      } finally {
        busy = false
      }
    }
  }

  Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
    when (tool) {
      ImmersiveTool.PREVIEW -> PancakeSeekThumbnail(app, source, position, duration,
          Modifier.fillMaxWidth().padding(bottom = 10.dp))
      ImmersiveTool.SEEK -> PancakeSeekEditor(position, duration, duration > 0 && player.isCurrentMediaItemSeekable,
          onSeek, { onSeek(position + it) }, onClose, onConfirm, Modifier.padding(6.dp), stickInput)
      ImmersiveTool.FRAME -> {
        val size = player.videoSize
        val rate = frame?.frameRate ?: source?.frameRate
        val format = if (frame == null || size.width <= 0) null else {
          val suffix = rate?.let { "@" + String.format(Locale.ROOT, "%.3f", it).trimEnd('0').trimEnd('.') + "fps" }.orEmpty()
          "${size.width}×${size.height}$suffix"
        }
        PancakeFramePanel(frame?.presentationTimeUs, format, null, step, { step = it },
            ready && !busy && (step.unit == FrameStepUnit.SECONDS || index != null),
            onStep = { direction ->
              val current = frame
              if (ready && current != null) runAction {
                stepImmersiveFrame(app, current, index, step, direction)
              }
            },
            quality = ui.playbackQuality, qualityEnabled = ready && !busy,
            onQuality = { quality ->
              status = null
              frame?.let { app.reloadPausedFrameAtQuality(quality, it) }
            },
            subtitles = subtitles, onSubtitles = onSubtitles.takeIf { captionMenu.selected != null }, danmaku = danmaku,
            onDanmaku = onDanmaku.takeIf { app.supports(PlatformFeature.DANMAKU) },
            exportEnabled = ready && !busy,
            onExport = { share ->
              runAction {
                val bitmap = capture()
                try {
                  val chooser = withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream()
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes)) throw IOException("截图编码失败")
                    val image = ViewerImage(bytes.toByteArray(), bitmap, "image/png", "png", bitmap.width, bitmap.height)
                    if (share) viewerShareIntent(context, image) else { saveViewerImage(context, image); null }
                  }
                  if (chooser != null) context.startActivity(chooser)
                  else status = "截图已保存"
                } finally {
                  bitmap.recycle()
                }
              }
            },
            status = when {
              busy -> "处理中…"
              ui.isResolvingPlayback -> "正在切换清晰度…"
              ui.error != null -> ui.error
              status != null -> status
              frame == null -> "等待当前清晰度的画面…"
              index == null && step.unit == FrameStepUnit.FRAMES -> "当前片源不支持帧步进"
              else -> null
            },
            onHide = onHide, onExit = onClose, modifier = Modifier.padding(6.dp))
      }
      ImmersiveTool.FRAME_HIDDEN, ImmersiveTool.TRANSPORT_OPTIONS, ImmersiveTool.CAPTIONS -> Unit
    }
  }
}

private suspend fun stepImmersiveFrame(
    app: ViriViriAppState, current: PlayerSession.RenderedFrame,
    index: VideoFrameIndex?, step: FrameStep, direction: Int,
) {
  val player = app.playerSession.player
  val session = app.playerSession
  val frameSignal = session.renderedFrame
  val generation = current.generation
  val target = if (step.unit == FrameStepUnit.FRAMES) {
    withTimeoutOrNull(8_000) {
      index?.step(current.presentationTimeUs, step.amount * direction)
          ?: throw IOException(if (direction < 0) "已经到第一帧" else "已经到最后一帧")
    } ?: throw IOException("读取帧索引超时，请重试")
  } else null
  fun active() = app.state.value.let {
    it.appliedPlaybackGeneration == generation && !it.isResolvingPlayback && !player.playWhenReady
  }
  if (!active()) throw IOException("播放状态已变更，请重试")
  val before = frameSignal.value
  val targetMs = target?.let { videoFrameSeekPositionMs(it.timeUs) } ?: run {
    val position = player.currentPosition
    (position + direction * step.amount * 1_000L).coerceIn(0L, player.duration).also {
      if (it == position) throw IOException("已到视频边界")
    }
  }
  suspend fun awaitFrame(previous: PlayerSession.RenderedFrame?, timeout: Long) =
      withTimeoutOrNull(timeout) {
        frameSignal.first { next ->
          next != null && next !== previous && next.generation == generation &&
              (target == null || sameVideoFrameTime(next.presentationTimeUs, target.timeUs))
        }
      }

  // Requests within the current millisecond can be coalesced by Media3.
  val samePosition = target != null && targetMs == player.currentPosition && player.playbackState == Player.STATE_READY
  if (!samePosition) {
    val seekParameters = player.seekParameters
    player.setSeekParameters(SeekParameters.EXACT)
    try {
      player.seekTo(targetMs)
    } finally {
      player.setSeekParameters(seekParameters)
    }
    if (awaitFrame(before, if (target == null) 5_000L else 1_500L) != null) return
  }
  if (target != null && active()) {
    val previous = frameSignal.value
    if (previous?.generation == generation && sameVideoFrameTime(previous.presentationTimeUs, target.timeUs)) return
    if (session.repreparePausedSource(targetMs) && awaitFrame(previous, 5_000L) != null) return
  }
  throw IOException("未能显示目标画面，请重试")
}

internal suspend fun copyImmersiveVideoFrame(
    surface: Surface, handler: Handler, width: Int, height: Int,
): Bitmap = suspendCancellableCoroutine { continuation ->
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  try {
    PixelCopy.request(surface, bitmap, { result ->
      if (result == PixelCopy.SUCCESS && continuation.isActive) {
        continuation.resume(bitmap) { _, abandoned, _ -> abandoned.recycle() }
      } else {
        bitmap.recycle()
        if (continuation.isActive) continuation.resumeWithException(IOException("无法读取当前画面（$result）"))
      }
    }, handler)
  } catch (error: IllegalArgumentException) {
    bitmap.recycle()
    continuation.resumeWithException(IOException("当前画面尚未准备好", error))
  }
}

internal fun compositeImmersiveOverlay(bitmap: Bitmap, layer: Bitmap, geometry: PlaybackStageGeometry) {
  val viewport = geometry.danmakuContent
  val video = geometry.videoContent
  val scale = minOf(bitmap.width / video.widthMeters, bitmap.height / video.heightMeters)
  val halfWidth = viewport.halfWidth * scale
  val halfHeight = viewport.halfHeight * scale
  Canvas(bitmap).apply {
    translate(bitmap.width / 2f, bitmap.height / 2f)
    drawBitmap(layer, null, RectF(-halfWidth, -halfHeight, halfWidth, halfHeight), Paint(Paint.FILTER_BITMAP_FLAG))
  }
}
