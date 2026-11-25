package com.m0e_n00b.viriviri

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import kotlinx.coroutines.delay

/**
 * Overlay-only render cadence (ms).
 *
 * Lane counts and durations are deliberately NOT declared here: the renderer reads them from the
 * canvas runtime's [DanmakuRenderConfig]. Keeping a second copy in the overlay let the renderer
 * silently diverge from the scheduler that admitted items into those lanes.
 */
private const val DANMAKU_FRAME_INTERVAL_MS = 33L

@Composable
internal fun StageBackdrop(alpha: Float = WorkbenchLayoutConfig.DEFAULT.stageBackdropAlpha) {
  val background = LocalWorkbenchTheme.current.mediaBackground
  Canvas(modifier = Modifier.fillMaxSize()) {
    drawRect(background.copy(alpha = alpha))
  }
}

/**
 * Everything the overlay needs from its host.
 *
 * It used to read `ViriViriApplication.appState` directly — both the selected video and, inside a
 * polling loop, `playerSession.player`. That made it impossible to render without the app singleton
 * (and therefore impossible to preview, test, or re-host), so the three facts it actually depends on
 * are now parameters. The function types are deliberate: the overlay needs the *current* clock value
 * each frame, not a snapshot taken at composition.
 */
internal data class DanmakuOverlayProps(
    /** Only an applied source request supplies a timeline; null loads and draws nothing. */
    val playbackRequest: ContentPlaybackRequest?,
    /** A stale request cannot create or rebind the current shared stream. */
    val streamSourceFor: (ContentPlaybackRequest) -> DanmakuStreamSource?,
    /** Playback position in ms, read once per frame. */
    val playerPositionMs: () -> Long,
    /** Whether playback is running, which selects the frame cadence. */
    val isPlaying: () -> Boolean,
)

@Composable
internal fun DanmakuOverlay(props: DanmakuOverlayProps, visible: Boolean = true) {
  // An applied request changes on media/part/retry/quality commits, not on each lambda allocation.
  // Reset the frame clock as well as the canvas: the previous video's position is not this timeline.
  var frameTick by remember(props.playbackRequest) { mutableLongStateOf(props.playerPositionMs()) }
  val currentProps by rememberUpdatedState(props)
  LaunchedEffect(props.playbackRequest) {
    if (props.playbackRequest == null) return@LaunchedEffect
    while (true) {
      frameTick = currentProps.playerPositionMs()
      // UX: danmaku uses a bounded animation cadence; video playback remains on Media3's clock.
      delay(if (currentProps.isPlaying()) DANMAKU_FRAME_INTERVAL_MS else 100L)
    }
  }
  val runtime = remember(props.playbackRequest) {
    val request = props.playbackRequest ?: return@remember null
    val source = props.streamSourceFor(request) ?: return@remember null
    DanmakuCanvasRuntime(source)
  }
  val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = DANMAKU_TEXT_SIZE_PX } }
  val outlinePaint = remember {
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      textSize = DANMAKU_TEXT_SIZE_PX
      style = Paint.Style.STROKE
      strokeWidth = DANMAKU_OUTLINE_WIDTH_PX
      color = android.graphics.Color.BLACK
    }
  }
  val fontMetrics = remember { Paint.FontMetrics() }
  Canvas(modifier = Modifier.fillMaxSize()) {
    if (!visible) return@Canvas
    val activeRuntime = runtime ?: return@Canvas
    activeRuntime.advance(frameTick)
    // UX: lane counts and durations come from the runtime's [DanmakuRenderConfig] instead of
    // overlay-local copies, so the renderer cannot drift from the scheduler that placed these
    // items into their lanes.
    val config = activeRuntime.config
    val drawableHeight = size.height * config.showArea
    if (drawableHeight <= 0f) return@Canvas
    clipRect(bottom = drawableHeight) {
      drawIntoCanvas { canvas ->
        for (item in activeRuntime.active) {
          val duration =
              if (item.family == DanmakuLaneFamily.SCROLLING) config.scrollingDurationMs
              else config.fixedDurationMs
          val metrics = item.metrics
          fillPaint.textSize = DANMAKU_TEXT_SIZE_PX * metrics.fontScale
          outlinePaint.textSize = DANMAKU_TEXT_SIZE_PX * metrics.fontScale
          outlinePaint.strokeWidth = metrics.outlineWidthPx
          fillPaint.color = metrics.textColorArgb
          val elapsed = (frameTick - item.startTickMs).coerceIn(0L, duration).toFloat() / duration
          val x = when (item.family) {
            DanmakuLaneFamily.SCROLLING -> size.width - elapsed * (size.width + metrics.textWidthPx)
            DanmakuLaneFamily.TOP_FIXED, DanmakuLaneFamily.BOTTOM_FIXED -> (size.width - metrics.textWidthPx) / 2f
          }
          fillPaint.getFontMetrics(fontMetrics)
          val baseline = danmakuBaseline(item.family, item.lane, config, size.height,
              fontMetrics.top, fontMetrics.bottom, metrics.outlineWidthPx)
          canvas.nativeCanvas.drawText(item.event.text, x, baseline, outlinePaint)
          canvas.nativeCanvas.drawText(item.event.text, x, baseline, fillPaint)
        }
      }
    }
  }
}
