package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersivePlaybackControlStateTest {
  @Test
  fun iconFollowsPlaybackIntentWhileFadeFollowsActualPlayback() {
    val bufferingWithPlayIntent = immersivePlaybackControlState(playWhenReady = true, isPlaying = false)
    val paused = immersivePlaybackControlState(playWhenReady = false, isPlaying = false)
    val playing = immersivePlaybackControlState(playWhenReady = true, isPlaying = true)

    assertTrue(bufferingWithPlayIntent.showPauseIcon)
    assertFalse(bufferingWithPlayIntent.isActuallyPlaying)
    assertFalse(paused.showPauseIcon)
    assertFalse(paused.isActuallyPlaying)
    assertTrue(playing.showPauseIcon)
    assertTrue(playing.isActuallyPlaying)
  }

  @Test
  fun seekDragRestoresPreviousPlayIntentAndDoesNotInventResume() {
    val policy = SeekDragPlaybackPolicy()

    assertTrue(policy.start(true))
    assertEquals(true, policy.finish())
    assertNull(policy.finish())

    assertFalse(policy.start(false))
    assertEquals(false, policy.finish())
  }

  @Test
  fun frameAndSeekTakeTransportOutOfHitTestingButMenusAndPreviewDoNot() {
    assertEquals(
        listOf(ImmersiveTool.SEEK, ImmersiveTool.FRAME, ImmersiveTool.FRAME_HIDDEN),
        ImmersiveTool.entries.filter { it.suppressesTransport },
    )
  }

  @Test
  fun onlyFrameAndTemporarilyHiddenFrameIsolateTheStage() {
    assertEquals(
        listOf(ImmersiveTool.FRAME, ImmersiveTool.FRAME_HIDDEN),
        ImmersiveTool.entries.filter { it.isolatesPlaybackStage },
    )
  }

  @Test
  fun sharedPanelUsesCompactScaleOnlyForFrameTools() {
    assertEquals(0.86f, ImmersiveTool.FRAME.panelScale, 0f)
    assertEquals(ImmersiveTool.FRAME.panelScale, ImmersiveTool.FRAME_HIDDEN.panelScale, 0f)
    for (tool in listOf(ImmersiveTool.PREVIEW, ImmersiveTool.SEEK, ImmersiveTool.TRANSPORT_OPTIONS, ImmersiveTool.CAPTIONS)) {
      assertEquals(tool.name, 1f, tool.panelScale, 0f)
    }
  }

  @Test
  fun stickScrollUsesAndroidAxisDirectionAndIgnoresInvalidDeltas() {
    assertEquals(6f, immersiveMenuScrollPixels(-.1f, 60f), 0.001f)
    assertEquals(-6f, immersiveMenuScrollPixels(.1f, 60f), 0.001f)
    assertEquals(0f, immersiveMenuScrollPixels(0f, 60f), 0f)
    assertEquals(0f, immersiveMenuScrollPixels(Float.NaN, 60f), 0f)
  }
}
