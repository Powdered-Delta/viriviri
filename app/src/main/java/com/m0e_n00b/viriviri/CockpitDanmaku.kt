package com.m0e_n00b.viriviri

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily

internal enum class CockpitDanmakuSide { LEFT, RIGHT }

internal data class DanmakuFrameItem(
    val text: String,
    val metrics: DanmakuRenderMetrics,
    val lane: Int,
    val family: DanmakuLaneFamily,
    val startTickMs: Long,
)

internal data class DanmakuFrame(
    val positionMs: Long,
    val config: DanmakuRenderConfig,
    val items: List<DanmakuFrameItem>,
)

/** The stage panel produces frames. Side panels read snapshots and own neither source nor clock. */
internal class CockpitDanmakuFrames {
  private var producer: Any? by mutableStateOf(null)
  private var frame: DanmakuFrame? by mutableStateOf(null)
  private var railsEnabled by mutableStateOf(false)
  val sideRailsEnabled: Boolean get() = railsEnabled

  fun setSideRailsEnabled(enabled: Boolean) {
    railsEnabled = enabled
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

  fun forStage(owner: Any): DanmakuFrame? = if (owns(owner)) frame else null

  fun forSide(): DanmakuFrame? = if (sideRailsEnabled) frame else null
}

internal fun danmakuBelongsToOutput(
    family: DanmakuLaneFamily,
    lane: Int,
    sideRailsEnabled: Boolean,
    side: CockpitDanmakuSide?,
): Boolean = when {
  !sideRailsEnabled || family != DanmakuLaneFamily.SCROLLING -> side == null
  lane % 2 == 0 -> side == CockpitDanmakuSide.LEFT
  else -> side == CockpitDanmakuSide.RIGHT
}

internal fun scrollingDanmakuX(
    width: Float,
    textWidth: Float,
    progress: Float,
    side: CockpitDanmakuSide?,
): Float = if (side == CockpitDanmakuSide.LEFT) {
  -textWidth + progress * (width + textWidth)
} else {
  width - progress * (width + textWidth)
}

@Composable
internal fun CockpitSideDanmaku(
    frames: CockpitDanmakuFrames,
    side: CockpitDanmakuSide,
) {
  DanmakuFrameCanvas(
      side = side,
      sideRailsEnabled = { frames.sideRailsEnabled },
      frame = frames::forSide,
  )
}
