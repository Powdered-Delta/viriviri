package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CockpitDanmakuTest {
  @Test
  fun cockpitScrollingItemsRouteToOneOutputAndFixedItemsStayOnStageInSideMode() {
    for (family in DanmakuLaneFamily.entries) {
      for (lane in 0 until 12) {
        val expected = when {
          family != DanmakuLaneFamily.SCROLLING -> CockpitDanmakuOutput.STAGE
          lane % 2 == 0 -> CockpitDanmakuOutput.LEFT_RAIL
          else -> CockpitDanmakuOutput.RIGHT_RAIL
        }
        assertEquals(expected, danmakuOutput(family, lane, CockpitDanmakuMode.SIDE))
        assertEquals(CockpitDanmakuOutput.STAGE, danmakuOutput(family, lane, CockpitDanmakuMode.STAGE))
        assertEquals(CockpitDanmakuOutput.HEADSET, danmakuOutput(family, lane, CockpitDanmakuMode.HEADSET))
      }
    }
  }

  @Test
  fun inwardFacingTracksTravelPastOppositeEdgesAndFadeOut() {
    val width = 100f
    val textWidth = 20f
    val edgeMargin = 3f
    assertEquals(-23f, scrollingDanmakuX(width, textWidth, 0f, CockpitDanmakuSide.LEFT, edgeMargin), 0f)
    assertEquals(103f, scrollingDanmakuX(width, textWidth, 1f, CockpitDanmakuSide.LEFT, edgeMargin), 0f)
    assertEquals(103f, scrollingDanmakuX(width, textWidth, 0f, CockpitDanmakuSide.RIGHT, edgeMargin), 0f)
    assertEquals(-23f, scrollingDanmakuX(width, textWidth, 1f, CockpitDanmakuSide.RIGHT, edgeMargin), 0f)
    assertEquals(40f, scrollingDanmakuX(width, textWidth, .5f, null), 0f)
    assertEquals(0f, sideDanmakuOpacity(0f), 0f)
    assertEquals(1f, sideDanmakuOpacity(.5f), 0f)
    assertTrue(sideDanmakuOpacity(.94f) in .01f.. .99f)
    assertEquals(0f, sideDanmakuOpacity(1f), 0f)
  }

  @Test
  fun fixedGlyphBoundsIncludeStrokeMarginAtTopAndBottom() {
    assertEquals(39f, danmakuInkBaseline(20f, -35f, 8f, 120f, 4f)!!, 0f)
    assertEquals(108f, danmakuInkBaseline(115f, -35f, 8f, 120f, 4f)!!, 0f)
    assertNull(danmakuInkBaseline(20f, -35f, 8f, 45f, 4f))
  }

  @Test
  fun staleProducerCannotRepopulateOrClearAReplacementTimeline() {
    val frames = CockpitDanmakuFrames()
    val earlier = Any()
    val current = Any()
    val oldFrame = DanmakuFrame(20_000L, DanmakuRenderConfig.DEFAULT, emptyList())
    val newFrame = DanmakuFrame(1_000L, DanmakuRenderConfig.DEFAULT, emptyList())

    frames.setMode(CockpitDanmakuMode.SIDE)
    frames.attach(earlier)
    frames.publish(earlier, oldFrame)
    assertSame(oldFrame, frames.forSide())

    frames.attach(current)
    assertNull(frames.forSide())
    frames.publish(current, newFrame)
    frames.publish(earlier, oldFrame)
    frames.detach(earlier)
    assertNull(frames.forStage(earlier))
    assertSame(newFrame, frames.forStage(current))
    assertSame(newFrame, frames.forSide())

    frames.setMode(CockpitDanmakuMode.HEADSET)
    assertNull(frames.forSide())
    assertNull(frames.forStage(current))
    assertSame(newFrame, frames.forHeadset())

    frames.setMode(CockpitDanmakuMode.STAGE)
    assertNull(frames.forSide())
    assertNull(frames.forHeadset())
    assertSame(newFrame, frames.forStage(current))
    frames.detach(current)
    assertNull(frames.forStage(current))
  }
}
