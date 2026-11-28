package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily

internal const val DANMAKU_SCROLLING_TRACK_WIDTH_PX = 960f
private const val DANMAKU_SCROLLING_GAP_PX = 8.0

/**
 * Selects a group before picking its first usable track. Side groups partition the logical tracks;
 * stage and headset show the whole set. Keeping those track IDs across a mode switch preserves the
 * active comments, their progress, and the spacing already reserved for them.
 */
internal class DanmakuGroupDispatcher(private val config: DanmakuRenderConfig) {
  private val scrollingStart = LongArray(config.scrollingLaneCount) { Long.MIN_VALUE }
  private val scrollingWidth = FloatArray(config.scrollingLaneCount)
  private val topFreeAt = LongArray(config.fixedLaneCount)
  private val bottomFreeAt = LongArray(config.fixedLaneCount)
  private var nextRail = CockpitDanmakuOutput.LEFT_RAIL

  fun reset() {
    scrollingStart.fill(Long.MIN_VALUE)
    topFreeAt.fill(0L)
    bottomFreeAt.fill(0L)
    nextRail = CockpitDanmakuOutput.LEFT_RAIL
  }

  fun assign(
      family: DanmakuLaneFamily,
      metrics: DanmakuRenderMetrics,
      nowMs: Long,
      mode: CockpitDanmakuMode,
  ): Int? = when (family) {
    DanmakuLaneFamily.SCROLLING -> assignScrolling(metrics.textWidthPx + metrics.outlineWidthPx, nowMs, mode)
    DanmakuLaneFamily.TOP_FIXED -> assignFixed(topFreeAt, nowMs)
    DanmakuLaneFamily.BOTTOM_FIXED -> assignFixed(bottomFreeAt, nowMs)
  }

  private fun assignScrolling(widthPx: Float, nowMs: Long, mode: CockpitDanmakuMode): Int? {
    val sideMode = mode == CockpitDanmakuMode.SIDE
    val primary = if (sideMode) nextRail else scrollingOutput(0, mode)
    val lane = firstScrollingTrack(primary, widthPx, nowMs, mode)
        ?: (if (sideMode) firstScrollingTrack(otherRail(primary), widthPx, nowMs, mode) else null)
        ?: (if (config.rejectWhenNoFreeLane) null else scrollingStart.indices.minByOrNull { scrollingStart[it] })
        ?: return null

    scrollingStart[lane] = nowMs
    scrollingWidth[lane] = widthPx
    if (sideMode) nextRail = otherRail(scrollingOutput(lane, mode))
    return lane
  }

  private fun firstScrollingTrack(
      output: CockpitDanmakuOutput,
      widthPx: Float,
      nowMs: Long,
      mode: CockpitDanmakuMode,
  ): Int? = scrollingStart.indices.firstOrNull { lane ->
    scrollingOutput(lane, mode) == output && canFollow(lane, widthPx, nowMs)
  }

  private fun canFollow(lane: Int, widthPx: Float, nowMs: Long): Boolean {
    val startMs = scrollingStart[lane]
    if (startMs == Long.MIN_VALUE) return true
    val elapsedMs = nowMs - startMs
    if (elapsedMs >= config.scrollingDurationMs) return true

    // Like canvas_danmaku, check both entry clearance and catch-up before the tail leaves.
    // With linear motion and equal crossing durations, the wider item gives the tighter endpoint
    // constraint. Use the minimum track width in glyph units and ignore extra offscreen travel,
    // so an accepted pair still fits when projected to another output or resized.
    val widest = maxOf(scrollingWidth[lane], widthPx)
    val progress = elapsedMs.toDouble() / config.scrollingDurationMs
    return (DANMAKU_SCROLLING_TRACK_WIDTH_PX + widest) * progress >= widest + DANMAKU_SCROLLING_GAP_PX
  }

  private fun assignFixed(freeAt: LongArray, nowMs: Long): Int? {
    val lane = freeAt.indices.firstOrNull { freeAt[it] <= nowMs }
        ?: (if (config.rejectWhenNoFreeLane) null else freeAt.indices.minByOrNull { freeAt[it] })
        ?: return null
    freeAt[lane] = nowMs + config.fixedDurationMs
    return lane
  }

  private fun scrollingOutput(lane: Int, mode: CockpitDanmakuMode): CockpitDanmakuOutput =
      danmakuOutput(DanmakuLaneFamily.SCROLLING, lane, mode)

  private fun otherRail(output: CockpitDanmakuOutput): CockpitDanmakuOutput =
      if (output == CockpitDanmakuOutput.LEFT_RAIL) CockpitDanmakuOutput.RIGHT_RAIL else CockpitDanmakuOutput.LEFT_RAIL
}
