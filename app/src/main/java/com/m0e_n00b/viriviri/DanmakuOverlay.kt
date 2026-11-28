package com.m0e_n00b.viriviri

import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val DANMAKU_FRAME_INTERVAL_MS = 33L
private const val DANMAKU_HEALTH_INTERVAL_MS = 1_000L

@Composable
internal fun StageBackdrop(alpha: Float = WorkbenchLayoutConfig.DEFAULT.stageBackdropAlpha) {
  val background = LocalWorkbenchTheme.current.mediaBackground
  Canvas(modifier = Modifier.fillMaxSize()) {
    drawRect(background.copy(alpha = alpha))
  }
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
    if (request == null) return@LaunchedEffect
    var stream: DanmakuStreamSource? = null
    var runtime: DanmakuCanvasRuntime? = null
    var lastHealthCheckMs = Long.MIN_VALUE
    val flightClock = DanmakuFlightClock()
    while (frames.owns(owner)) {
      val playing = currentProps.isPlaying()
      val nowMs = SystemClock.elapsedRealtime()
      val flightTime = flightClock.sample(nowMs, playing)
      if (currentVisible) {
        val source = stream?.takeUnless { it.isClosed } ?: currentProps.streamSourceFor(request)?.takeUnless { it.isClosed }
        if (source == null) {
          frames.publish(owner, null)
          delay(DANMAKU_HEALTH_INTERVAL_MS)
          continue
        }
        if (source !== stream) {
          stream = source
          runtime = DanmakuCanvasRuntime(source)
        }
        val activeRuntime = checkNotNull(runtime)
        val position = currentProps.playerPositionMs().coerceAtLeast(0L)
        activeRuntime.advance(position, flightTime, frames.mode)
        if (playing && lastHealthCheckMs <= nowMs - DANMAKU_HEALTH_INTERVAL_MS) {
          source.recoverCurrentWindow(position)
          lastHealthCheckMs = nowMs
        }
        // The runtime recycles active entries after retirement; readers need a stable frame.
        frames.publish(owner, DanmakuFrame(flightTime, activeRuntime.config, activeRuntime.active.map { item ->
          DanmakuFrameItem(item.event.text, item.metrics, item.lane, item.family, item.startTickMs)
        }))
      } else {
        frames.publish(owner, null)
      }
      delay(if (playing) DANMAKU_FRAME_INTERVAL_MS else 100L)
    }
  }
  DanmakuFrameCanvas(
      output = CockpitDanmakuOutput.STAGE,
      mode = { frames.mode },
      frame = { if (visible) frames.forStage(owner) else null },
  )
}

@Composable
internal fun DanmakuFrameCanvas(
    output: CockpitDanmakuOutput,
    mode: () -> CockpitDanmakuMode,
    frame: () -> DanmakuFrame?,
) {
  val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
  val outlinePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
  val fontMetrics = remember { Paint.FontMetrics() }
  val textBounds = remember { Rect() }
  Canvas(Modifier.fillMaxSize()) {
    val currentFrame = frame() ?: return@Canvas
    val config = currentFrame.config
    val side = output.side
    val headset = output == CockpitDanmakuOutput.HEADSET
    val renderConfig = if (side == null) config else {
      config.copy(scrollingLaneCount = (config.scrollingLaneCount + 1) / 2)
    }
    val paddingX = if (headset) size.width * .055f else 0f
    val paddingY = if (headset) size.height * .045f else 0f
    val trackWidth = size.width - 2f * paddingX
    val trackHeight = size.height - 2f * paddingY
    val drawableHeight = trackHeight * renderConfig.showArea
    if (trackWidth <= 0f || drawableHeight <= 0f) return@Canvas
    val activeMode = mode()
    val widthScale = trackWidth / DANMAKU_SCROLLING_TRACK_WIDTH_PX
    val baseGlyphScale = when {
      headset -> minOf(widthScale, trackHeight / 540f) * .78f
      side != null -> minOf(widthScale, trackHeight / 540f)
      else -> 1f
    }
    // A narrow 2D canvas must keep the same minimum track width relative to scrolling glyphs.
    val scrollingGlyphScale = minOf(baseGlyphScale, widthScale)
    clipRect(left = paddingX, top = paddingY, right = paddingX + trackWidth, bottom = paddingY + drawableHeight) {
      drawIntoCanvas { canvas ->
        for (item in currentFrame.items) {
          if (danmakuOutput(item.family, item.lane, activeMode) != output) continue
          val scrolling = item.family == DanmakuLaneFamily.SCROLLING
          val glyphScale = if (scrolling) scrollingGlyphScale else baseGlyphScale
          val duration = if (scrolling) config.scrollingDurationMs else config.fixedDurationMs
          val progress = (currentFrame.flightTimeMs - item.startTickMs).coerceIn(0L, duration).toFloat() / duration
          val metrics = item.metrics
          val opacity = if (side == null) 1f else sideDanmakuOpacity(progress)
          if (opacity <= 0f) continue

          fillPaint.reset()
          fillPaint.isAntiAlias = true
          fillPaint.textSize = DANMAKU_TEXT_SIZE_PX * metrics.fontScale * glyphScale
          fillPaint.color = metrics.textColorArgb
          fillPaint.alpha = (fillPaint.alpha * opacity * if (headset) .64f else 1f).roundToInt()
          if (fillPaint.alpha == 0) continue

          // Fixed lines are fitted to the canvas before measuring their fallback-font ink bounds.
          val fixedWidth = (trackWidth - 8f).coerceAtLeast(1f)
          val advance = fillPaint.measureText(item.text)
          val fit = if (!scrolling && advance > fixedWidth) fixedWidth / advance else 1f
          fillPaint.textSize *= fit

          outlinePaint.set(fillPaint)
          outlinePaint.style = Paint.Style.STROKE
          outlinePaint.strokeJoin = Paint.Join.ROUND
          outlinePaint.strokeCap = Paint.Cap.ROUND
          outlinePaint.strokeWidth = metrics.outlineWidthPx * glyphScale * fit
          outlinePaint.color = android.graphics.Color.BLACK
          outlinePaint.alpha = (fillPaint.alpha * if (headset) .58f else 1f).roundToInt()

          fillPaint.getTextBounds(item.text, 0, item.text.length, textBounds)
          fillPaint.getFontMetrics(fontMetrics)
          val inkWidth = danmakuInkWidth(advance * fit, textBounds.left, textBounds.right)
          val inkLeft = minOf(0f, textBounds.left.toFloat())
          val margin = outlinePaint.strokeWidth / 2f + 2f
          val x = if (scrolling) {
            scrollingDanmakuX(trackWidth, inkWidth, progress, side, margin)
          } else {
            (trackWidth - inkWidth) / 2f
          } - inkLeft + paddingX
          val lane = if (side == null) item.lane else item.lane / 2
          val gridBaseline = danmakuBaseline(
              item.family, lane, renderConfig, trackHeight,
              fontMetrics.top, fontMetrics.bottom, outlinePaint.strokeWidth,
          )
          // Android fallback glyphs can extend beyond the primary typeface's normal font metrics.
          val safeBaseline = danmakuInkBaseline(
              gridBaseline, minOf(fontMetrics.top, textBounds.top.toFloat()),
              maxOf(fontMetrics.bottom, textBounds.bottom.toFloat()), drawableHeight, margin,
          ) ?: continue
          val y = paddingY + safeBaseline
          val native = canvas.nativeCanvas
          if (outlinePaint.strokeWidth > 0f) native.drawText(item.text, x, y, outlinePaint)
          native.drawText(item.text, x, y, fillPaint)
        }
      }
    }
  }
}

internal fun danmakuInkBaseline(
    gridBaseline: Float,
    inkTop: Float,
    inkBottom: Float,
    height: Float,
    margin: Float,
): Float? {
  val minBaseline = margin - inkTop
  val maxBaseline = height - margin - inkBottom
  return if (minBaseline <= maxBaseline) gridBaseline.coerceIn(minBaseline, maxBaseline) else null
}
