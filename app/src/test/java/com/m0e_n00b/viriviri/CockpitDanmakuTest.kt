package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CockpitDanmakuTest {
  private val outputs = listOf(null, CockpitDanmakuSide.LEFT, CockpitDanmakuSide.RIGHT)

  @Test
  fun cockpitScrollingItemsReachExactlyOneSideAndFixedItemsStayOnStage() {
    for (family in DanmakuLaneFamily.entries) {
      for (lane in 0 until 12) {
        val expected = when {
          family != DanmakuLaneFamily.SCROLLING -> null
          lane % 2 == 0 -> CockpitDanmakuSide.LEFT
          else -> CockpitDanmakuSide.RIGHT
        }
        assertEquals(listOf(expected), outputs.filter {
          danmakuBelongsToOutput(family, lane, sideRailsEnabled = true, side = it)
        })
        assertEquals(listOf(null), outputs.filter {
          danmakuBelongsToOutput(family, lane, sideRailsEnabled = false, side = it)
        })
      }
    }
  }

  @Test
  fun inwardFacingTracksUseOppositeLocalDirections() {
    val width = 100f
    val textWidth = 20f
    assertEquals(-20f, scrollingDanmakuX(width, textWidth, 0f, CockpitDanmakuSide.LEFT), 0f)
    assertEquals(100f, scrollingDanmakuX(width, textWidth, 1f, CockpitDanmakuSide.LEFT), 0f)
    assertEquals(100f, scrollingDanmakuX(width, textWidth, 0f, CockpitDanmakuSide.RIGHT), 0f)
    assertEquals(-20f, scrollingDanmakuX(width, textWidth, 1f, CockpitDanmakuSide.RIGHT), 0f)
    assertEquals(40f, scrollingDanmakuX(width, textWidth, .5f, CockpitDanmakuSide.RIGHT), 0f)
    assertEquals(40f, scrollingDanmakuX(width, textWidth, .5f, null), 0f)
  }

  @Test
  fun staleProducerCannotRepopulateOrClearAReplacementTimeline() {
    val frames = CockpitDanmakuFrames()
    val earlier = Any()
    val current = Any()
    val oldFrame = DanmakuFrame(20_000L, DanmakuRenderConfig.DEFAULT, emptyList())
    val newFrame = DanmakuFrame(1_000L, DanmakuRenderConfig.DEFAULT, emptyList())

    frames.setSideRailsEnabled(true)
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

    frames.setSideRailsEnabled(false)
    assertNull(frames.forSide())
    assertSame(newFrame, frames.forStage(current))
    frames.detach(current)
    assertNull(frames.forStage(current))
  }
}
