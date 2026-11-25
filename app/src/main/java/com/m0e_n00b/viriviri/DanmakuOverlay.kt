package com.m0e_n00b.viriviri

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val DANMAKU_FRAME_INTERVAL_MS = 33L

@Composable
internal fun StageBackdrop(alpha: Float = WorkbenchLayoutConfig.DEFAULT.stageBackdropAlpha) {
  Canvas(modifier = Modifier.fillMaxSize()) { drawRect(Color.Black.copy(alpha = alpha)) }
}

/** Request-bound source and time information owned by the playback host. */
internal data class DanmakuOverlayProps(
    val playbackRequest: ContentPlaybackRequest?,
    val streamSourceFor: (ContentPlaybackRequest) -> DanmakuStreamSource?,
    val playerPositionMs: () -> Long,
    val isPlaying: () -> Boolean,
)

@Composable
internal fun DanmakuOverlay(
    props: DanmakuOverlayProps,
    visible: Boolean = true,
    cockpitFrames: CockpitDanmakuFrames? = null,
) {
  val frames = cockpitFrames ?: remember { CockpitDanmakuFrames() }
  val request = props.playbackRequest
  val owner = remember(frames, request) { Any() }
  val currentProps by rememberUpdatedState(props)
  val currentVisible by rememberUpdatedState(visible)
  DisposableEffect(frames, owner) {
    frames.attach(owner)
    onDispose { frames.detach(owner) }
  }
  LaunchedEffect(frames, owner) {
    val source = request?.let(currentProps.streamSourceFor) ?: return@LaunchedEffect
    val runtime = DanmakuCanvasRuntime(source)
    while (frames.owns(owner)) {
      if (currentVisible) {
        val position = currentProps.playerPositionMs().coerceAtLeast(0L)
        runtime.advance(position, distributeScrollingLanes = frames.sideRailsEnabled)
        // The canvas runtime recycles active entries after retirement; readers need a stable frame.
        frames.publish(owner, DanmakuFrame(position, runtime.config, runtime.active.map { item ->
          DanmakuFrameItem(item.event.text, item.metrics, item.lane, item.family, item.startTickMs)
        }))
      } else {
        frames.publish(owner, null)
      }
      delay(if (currentProps.isPlaying()) DANMAKU_FRAME_INTERVAL_MS else 100L)
    }
  }
  DanmakuFrameCanvas(
      side = null,
      sideRailsEnabled = { frames.sideRailsEnabled },
      frame = { if (visible) frames.forStage(owner) else null },
  )
}

@Composable
internal fun DanmakuFrameCanvas(
    side: CockpitDanmakuSide?,
    sideRailsEnabled: () -> Boolean,
    frame: () -> DanmakuFrame?,
) {
  val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
  val outlinePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
  val fontMetrics = remember { Paint.FontMetrics() }
  Canvas(Modifier.fillMaxSize()) {
    val currentFrame = frame() ?: return@Canvas
    val config = currentFrame.config
    val renderConfig = if (side == null) config else {
      config.copy(scrollingLaneCount = (config.scrollingLaneCount + 1) / 2)
    }
    val drawableHeight = size.height * renderConfig.showArea
    if (drawableHeight <= 0f) return@Canvas
    val routeToSides = sideRailsEnabled()
    val glyphScale = if (side == null) 1f else minOf(size.width / 960f, size.height / 540f)
    clipRect(bottom = drawableHeight) {
      drawIntoCanvas { canvas ->
        for (item in currentFrame.items) {
          if (!danmakuBelongsToOutput(item.family, item.lane, routeToSides, side)) continue
          val scrolling = item.family == DanmakuLaneFamily.SCROLLING
          val duration = if (scrolling) config.scrollingDurationMs else config.fixedDurationMs
          val progress = (currentFrame.positionMs - item.startTickMs).coerceIn(0L, duration).toFloat() / duration
          val metrics = item.metrics
          fillPaint.textSize = DANMAKU_TEXT_SIZE_PX * metrics.fontScale * glyphScale
          outlinePaint.textSize = fillPaint.textSize
          outlinePaint.strokeWidth = metrics.outlineWidthPx * glyphScale
          fillPaint.color = metrics.textColorArgb
          outlinePaint.color = android.graphics.Color.BLACK
          if (side != null) {
            // Bring each phrase in gently and let it fade before reaching the far edge.
            val opacity = minOf(1f, progress / .13f, (1f - progress) / .25f)
            fillPaint.alpha = (fillPaint.alpha * opacity).roundToInt()
            outlinePaint.alpha = (outlinePaint.alpha * opacity).roundToInt()
          }
          val textWidth = metrics.textWidthPx * glyphScale
          val x = if (scrolling) {
            scrollingDanmakuX(size.width, textWidth, progress, side)
          } else {
            (size.width - textWidth) / 2f
          }
          val lane = if (side == null) item.lane else item.lane / 2
          fillPaint.getFontMetrics(fontMetrics)
          val baseline = danmakuBaseline(item.family, lane, renderConfig, size.height,
              fontMetrics.top, fontMetrics.bottom, outlinePaint.strokeWidth)
          canvas.nativeCanvas.drawText(item.text, x, baseline, outlinePaint)
          canvas.nativeCanvas.drawText(item.text, x, baseline, fillPaint)
        }
      }
    }
  }
}
