package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CockpitEnvironmentTest {
  @Test fun openingEitherRightViewPreservesIndependentDockEntries() {
    val independent = setOf(CockpitDockAction.VIDEO_LIST, CockpitDockAction.DETAILS, CockpitDockAction.PLAYBACK)
    val playlistOpen = independent + CockpitDockAction.PLAYLIST
    val commentsOpen = cockpitDockSelectionAfter(playlistOpen, CockpitDockAction.COMMENTS, true)
    assertEquals(independent + CockpitDockAction.COMMENTS, commentsOpen)
    assertEquals(playlistOpen, cockpitDockSelectionAfter(commentsOpen, CockpitDockAction.PLAYLIST, true))
    assertEquals(independent, cockpitDockSelectionAfter(commentsOpen, CockpitDockAction.COMMENTS, false))
  }

  @Test fun adjustmentKeepsFlatAndBoundsCylinderAndScale() {
    assertEquals(PlaybackStageCurvature.Flat, CockpitStageLimits.constrainCurvature(PlaybackStageCurvature.Flat))
    assertEquals(PlaybackStageCurvature.Cylinder(2.2f),
        CockpitStageLimits.constrainCurvature(PlaybackStageCurvature.Cylinder(1.5f)))
    assertEquals(PlaybackStageCurvature.Cylinder(4f),
        CockpitStageLimits.constrainCurvature(PlaybackStageCurvature.Cylinder(4f)))
    assertEquals(1.13f, CockpitStageLimits.constrainScale(2f))
  }

  @Test fun barBoundsKeepStageInsideVerticalLimitsAtAllAllowedScales() {
    val halfHeight = .45f
    val gap = .08f
    val limits = CockpitStageLimits
    val y = limits.grabY(halfHeight, gap)
    for (size in listOf(limits.scale.start, limits.scale.endInclusive)) {
      val offset = halfHeight * size + gap
      assertTrue(y.start + offset >= limits.stageY.start - .0001f)
      assertTrue(y.endInclusive + offset <= limits.stageY.endInclusive + .0001f)
    }
  }
}
