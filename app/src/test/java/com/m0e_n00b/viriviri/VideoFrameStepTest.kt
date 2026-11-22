package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoFrameStepTest {
  @Test
  fun frameAmountsCountActualSamplesAndClampOnlyAtKnownMediaBoundaries() {
    val timesUs = List(43) { it * 40_000L + it % 2 * 1_000 }
    val complete = FrameWindow(timesUs, startsAtBeginning = true, endsAtEnd = true)
    val partial = complete.copy(startsAtBeginning = false, endsAtEnd = false)

    assertEquals(FrameStepTarget(timesUs[35], 30), complete.target(5, 30))
    assertEquals(FrameStepTarget(timesUs[20], -15), complete.target(35, -15))
    assertEquals(FrameStepTarget(timesUs.last(), 7), complete.target(35, 30))
    assertEquals(FrameStepTarget(timesUs.first(), -5), complete.target(5, -30))
    assertNull(partial.target(35, 30))
    assertNull(partial.target(5, -30))
  }

  @Test
  fun parsesIntegerAndRationalTrackFrameRates() {
    assertEquals(24f, parseVideoFrameRate("24"))
    assertEquals(24_000f / 1_001f, parseVideoFrameRate("24000/1001"))
    assertNull(parseVideoFrameRate("24000/0"))
    assertNull(parseVideoFrameRate(""))
  }

  @Test
  fun pausedFrameReloadSeeksToTheFrameBoundaryWithoutRoundingPastIt() {
    assertEquals(0L, videoFrameSeekPositionMs(0))
    assertEquals(41L, videoFrameSeekPositionMs(41_708))
    assertEquals(124L, videoFrameSeekPositionMs(125_000))
  }

  @Test
  fun stepsByAdjacentPresentationTimesAcrossUnevenFrameIntervals() {
    val timesUs = listOf(0L, 41_708L, 62_562L, 125_125L)

    assertEquals(62_562L, adjacentVideoFrame(timesUs, 41_708L, 1))
    assertEquals(41_708L, adjacentVideoFrame(timesUs, 62_562L, -1))
    assertNull(adjacentVideoFrame(timesUs, 60_000L, 1))
    assertNull(adjacentVideoFrame(timesUs, 0L, -1))
    assertNull(adjacentVideoFrame(timesUs, 125_125L, 1))
  }

  @Test
  fun consecutiveStepsAndASecondBasedJumpUseTheLatestPresentedFrame() {
    val timesUs = listOf(0L, 41_708L, 62_562L, 1_042_000L, 1_083_708L, 1_104_562L)
    val first = checkNotNull(adjacentVideoFrame(timesUs, 0L, 1))
    val second = checkNotNull(adjacentVideoFrame(timesUs, first, 1))
    assertEquals(41_708L, first)
    assertEquals(62_562L, second)
    assertEquals(first, adjacentVideoFrame(timesUs, second, -1))
    assertEquals(1_083_708L, adjacentVideoFrame(timesUs, 1_042_000L, 1))
  }

  @Test
  fun acceptsTimescaleRoundingWithoutTreatingTheNearestFrameAsAnExactMatch() {
    val timesUs = listOf(0L, 33_366L, 66_733L, 100_100L)

    assertEquals(66_733L, adjacentVideoFrame(timesUs, 33_367L, 1))
    assertEquals(33_366L, adjacentVideoFrame(timesUs, 66_732L, -1))
    assertNull(adjacentVideoFrame(timesUs, 33_370L, 1))
  }
}
