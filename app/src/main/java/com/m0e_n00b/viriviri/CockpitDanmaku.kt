package com.m0e_n00b.viriviri

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily

internal enum class CockpitDanmakuMode { SIDE, STAGE, HEADSET }
internal enum class CockpitDanmakuSide { LEFT, RIGHT }

internal enum class CockpitDanmakuOutput(val side: CockpitDanmakuSide? = null) {
  STAGE,
  LEFT_RAIL(CockpitDanmakuSide.LEFT),
  RIGHT_RAIL(CockpitDanmakuSide.RIGHT),
  HEADSET,
}

internal data class DanmakuFrameItem(
    val text: String,
    val metrics: DanmakuRenderMetrics,
    val lane: Int,
    val family: DanmakuLaneFamily,
    val startTickMs: Long,
)

internal data class DanmakuFrame(
    val flightTimeMs: Long,
    val config: DanmakuRenderConfig,
    val items: List<DanmakuFrameItem>,
)

/** The stage panel is the only producer. Every output reads the same flight-clock snapshot. */
internal class CockpitDanmakuFrames {
  private var producer: Any? by mutableStateOf(null)
  private var frame: DanmakuFrame? by mutableStateOf(null)
  private var selectedMode by mutableStateOf(CockpitDanmakuMode.STAGE)
  val mode: CockpitDanmakuMode get() = selectedMode

  fun setMode(mode: CockpitDanmakuMode) {
    selectedMode = mode
  }

  fun attach(owner: Any) {
    producer = owner
    frame = null
  }

  fun owns(owner: Any): Boolean = producer === owner

  fun publish(owner: Any, value: DanmakuFrame?) {
    if (owns(owner)) frame = value
  }

  fun detach(owner: Any) {
    if (!owns(owner)) return
    producer = null
    frame = null
  }

  fun forStage(owner: Any): DanmakuFrame? =
      if (owns(owner) && mode != CockpitDanmakuMode.HEADSET) frame else null

  fun forSide(): DanmakuFrame? = if (mode == CockpitDanmakuMode.SIDE) frame else null

  fun forHeadset(): DanmakuFrame? = if (mode == CockpitDanmakuMode.HEADSET) frame else null
}

internal fun danmakuOutput(
    family: DanmakuLaneFamily,
    lane: Int,
    mode: CockpitDanmakuMode,
): CockpitDanmakuOutput = when (mode) {
  CockpitDanmakuMode.STAGE -> CockpitDanmakuOutput.STAGE
  CockpitDanmakuMode.HEADSET -> CockpitDanmakuOutput.HEADSET
  CockpitDanmakuMode.SIDE -> when {
    family != DanmakuLaneFamily.SCROLLING -> CockpitDanmakuOutput.STAGE
    lane % 2 == 0 -> CockpitDanmakuOutput.LEFT_RAIL
    else -> CockpitDanmakuOutput.RIGHT_RAIL
  }
}

internal fun scrollingDanmakuX(
    width: Float,
    textWidth: Float,
    progress: Float,
    side: CockpitDanmakuSide?,
    edgeMargin: Float = 0f,
): Float {
  val left = -textWidth - edgeMargin
  val right = width + edgeMargin
  return if (side == CockpitDanmakuSide.LEFT) left + progress * (right - left)
  else right - progress * (right - left)
}

internal fun sideDanmakuOpacity(progress: Float): Float {
  val ramp = minOf(progress / .10f, (1f - progress) / .15f).coerceIn(0f, 1f)
  return ramp * ramp * (3f - 2f * ramp)
}

@Composable
internal fun CockpitSideDanmaku(
    frames: CockpitDanmakuFrames,
    side: CockpitDanmakuSide,
) {
  DanmakuFrameCanvas(
      output = when (side) {
        CockpitDanmakuSide.LEFT -> CockpitDanmakuOutput.LEFT_RAIL
        CockpitDanmakuSide.RIGHT -> CockpitDanmakuOutput.RIGHT_RAIL
      },
      mode = { frames.mode },
      frame = frames::forSide,
  )
}

@Composable
internal fun CockpitHeadsetDanmaku(frames: CockpitDanmakuFrames) {
  DanmakuFrameCanvas(
      output = CockpitDanmakuOutput.HEADSET,
      mode = { frames.mode },
      frame = frames::forHeadset,
  )
}
