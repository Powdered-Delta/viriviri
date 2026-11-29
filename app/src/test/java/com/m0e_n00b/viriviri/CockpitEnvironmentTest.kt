package com.m0e_n00b.viriviri

import com.meta.spatial.core.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    assertEquals(PlaybackStageCurvature.Cylinder(1.5f),
        CockpitStageLimits.constrainCurvature(PlaybackStageCurvature.Cylinder(1.5f)))
    assertEquals(PlaybackStageCurvature.Cylinder(4f),
        CockpitStageLimits.constrainCurvature(PlaybackStageCurvature.Cylinder(4f)))
    assertEquals(1.65f, CockpitStageLimits.constrainScale(2f))
  }

  @Test fun dragLimitsKeepScreenEdgesAtTheSameWorldCoordinatesAcrossSizes() {
    val limits = CockpitStageLimits
    val gap = .08f
    for (curve in listOf(PlaybackStageCurvature.Flat, PlaybackStageCurvature.Cylinder(2f))) {
      val maxSize = limits.scale.endInclusive
      val maxGeometry = playbackStageGeometry(1.6f * maxSize, .9f * maxSize, 16f / 9f, null, curve.scaledBy(maxSize))
      val maxHalfWidth = curve.radiusOrNull()?.let { it * kotlin.math.sin(.8f / it) }?.times(maxSize) ?: .8f * maxSize
      for (size in listOf(limits.scale.start, 1f, maxSize)) {
        val geometry = playbackStageGeometry(1.6f * size, .9f * size, 16f / 9f, null, curve.scaledBy(size))
        val offset = geometry.viewport.halfHeight + gap
        val drag = limits.dragLimits(PlaybackStageLayout(geometry, 0f, size), offset)
        val x = checkNotNull(drag.x)
        val y = checkNotNull(drag.y)
        val halfWidth = maxHalfWidth * size / maxSize
        assertEquals(limits.x.start - maxHalfWidth, x.start - halfWidth, .0001f)
        assertEquals(limits.x.endInclusive + maxHalfWidth, x.endInclusive + halfWidth, .0001f)
        assertEquals(limits.stageY.start - maxGeometry.viewport.halfHeight, y.start + offset - geometry.viewport.halfHeight, .0001f)
        assertEquals(limits.stageY.endInclusive + maxGeometry.viewport.halfHeight, y.endInclusive + offset + geometry.viewport.halfHeight, .0001f)
        assertEquals(limits.z, drag.z)
      }
    }
  }

  @Test fun zoomMovesGrabBarWithoutMovingStageCentre() {
    val limits = CockpitStageLimits
    val oldOffset = .40f
    val newOffset = .83f
    val barY = 1.02f // A valid position at a small size, below the old fixed centre limit.
    assertEquals(barY + oldOffset, limits.preserveStageY(barY, oldOffset, newOffset) + newOffset, .0001f)
    assertEquals(1.94f, limits.DEFAULT_Z)
    assertEquals(PlaybackCanvasSize.LARGE.scale, limits.constrainScale(PlaybackCanvasSize.LARGE.scale))
  }

  @Test fun onlyTheUpperConsoleTargetOpensTheResetCover() {
    fun intersectsAt(x: Float, y: Float) = hitsCockpitResetRegion(Vector3(x, y, -1f), Vector3(x, y, 1f))
    assertTrue(intersectsAt(0f, .08f))
    assertFalse(intersectsAt(0f, 0f))
    assertFalse(intersectsAt(0f, -.08f))
    assertFalse(intersectsAt(.10f, .08f))
    assertFalse(hitsCockpitResetRegion(Vector3(0f, .08f, 1f), Vector3(0f, .08f, 2f)))
  }

  @Test fun passthroughRetainsSceneBrightnessAndStageSettings() {
    val before = ImmersiveEnvironmentUi(environment = ImmersiveEnvironment.COCKPIT, brightness = .45f,
        cockpitStageScale = 1.18f, cockpitStageCurvature = PlaybackStageCurvature.Cylinder(4f))
    val enabled = before.copy(passthrough = true)
    assertEquals(before, enabled.copy(passthrough = false))
    assertFalse(enabled.lightsOff)
    assertTrue(enabled.copy(brightness = 0f).lightsOff)
  }

  @Test fun lightSwitchRestoresTheSameSceneBrightnessSetByTheSlider() {
    val dimmedBySlider = ImmersiveEnvironmentUi(videoBrightness = .8f).withSceneBrightness(.45f)
    val offBySwitch = dimmedBySlider.withSceneBrightness(checkNotNull(dimmedBySlider.sceneLightsTarget))
    val offBySlider = dimmedBySlider.withSceneBrightness(0f)

    assertTrue(offBySwitch.lightsOff)
    assertEquals(offBySlider, offBySwitch)
    assertEquals(dimmedBySlider, offBySwitch.withSceneBrightness(checkNotNull(offBySwitch.sceneLightsTarget)))
    assertNull(offBySwitch.copy(passthrough = true).sceneLightsTarget)
  }
}
