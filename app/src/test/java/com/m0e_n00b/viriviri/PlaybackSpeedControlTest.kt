package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSpeedControlTest {
  @Test
  fun defaultSpeedsAreOrdered() {
    assertEquals(listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f), PlaybackSpeedControl.supportedSpeeds)
  }

  @Test
  fun labelsPreserveCustomSpeedAndFallBackForInvalidValues() {
    assertEquals("0.75x", PlaybackSpeedControl.label(0.75f))
    assertEquals("1x", PlaybackSpeedControl.label(1f))
    assertEquals("1.25x", PlaybackSpeedControl.label(1.25f))
    assertEquals("1.1x", PlaybackSpeedControl.label(1.1f))
    assertEquals("1x", PlaybackSpeedControl.label(Float.NaN))
    assertTrue(PlaybackSpeedControl.normalizedForDisplay(2f) in PlaybackSpeedControl.supportedSpeeds)
  }
  @Test
  fun savedListsAlwaysRetainOneAndRecoverMissingDefaults() {
    val saved = PlaybackPreferences(speeds = listOf(1.15f, 3f, 1.15f), speed = 2f, seekSeconds = 15,
        autoplay = false, resume = false, preferHardware = false, tryGuest1080p = false,
        quality = PlaybackQuality.P720, ratio = PlaybackDisplayRatio.WIDESCREEN_16_9)
    val restored = PlaybackPreferences.decode(saved.encode())
    assertEquals(saved.copy(speeds = listOf(1f, 1.15f, 3f), speed = 1f), restored)
    assertEquals(listOf(1f), PlaybackPreferences(speeds = emptyList()).normalized().speeds)
    assertEquals(PlaybackPreferences(), PlaybackPreferences.decode("unreadable"))
  }
}
