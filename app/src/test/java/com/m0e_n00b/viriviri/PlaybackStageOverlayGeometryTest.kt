package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStageOverlayGeometryTest {
  @Test fun uniformZoomRetainsVideoGeometryWhileCurveOrAspectChangesReplaceIt() {
    val original = PlaybackStageLayerGeometry(
        PlaybackStageLayer.VIDEO,
        SpatialVideoContentQuad(.8f, .45f),
        PlaybackStageCurvature.Cylinder(2f),
        0f,
    )
    val smaller = original.copy(
        content = SpatialVideoContentQuad(.4f, .225f),
        curvature = PlaybackStageCurvature.Cylinder(1f),
    )
    assertEquals(.5f, checkNotNull(original.uniformScaleTo(smaller)), .0001f)
    assertEquals(2f, checkNotNull(smaller.uniformScaleTo(original)), .0001f)
    assertNull(original.uniformScaleTo(smaller.copy(curvature = original.curvature)))
    assertNull(original.uniformScaleTo(smaller.copy(curvature = PlaybackStageCurvature.Flat)))
    assertNull(original.uniformScaleTo(smaller.copy(content = SpatialVideoContentQuad(.4f, .3f))))
    val flat = original.copy(curvature = PlaybackStageCurvature.Flat)
    assertEquals(.5f, checkNotNull(flat.uniformScaleTo(smaller.copy(curvature = flat.curvature))), .0001f)
  }

  @Test fun fullWidthDanmakuCommitsTheVideoRadiusAndAxisAcrossShapeChanges() {
    val panels = PlaybackStageLayer.entries.associateWith { Any() }
    val commits = mutableListOf<PlaybackStageLayout>()
    val stage = PlaybackStageController(2.4f, 1.35f, panels::get) { layout, _ ->
      commits += layout
      true
    }
    stage.setVideoSize(1080, 1920, 1f)
    val cases = listOf(
        PlaybackStageParameters(1f, curvature = PlaybackStageCurvature.Flat),
        PlaybackStageParameters(1f, curvature = PlaybackStageCurvature.Cylinder(8f)),
        PlaybackStageParameters(0.7f, curvature = PlaybackStageCurvature.Cylinder(2f)),
        PlaybackStageParameters(1.2f, curvature = PlaybackStageCurvature.Cylinder(2f)),
        PlaybackStageParameters(1.2f, curvature = PlaybackStageCurvature.Flat),
    )
    for (parameters in cases) {
      stage.setParameters(parameters)
      stage.flush()
      val layout = commits.last()
      val video = layout.layers.first { it.role == PlaybackStageLayer.VIDEO }
      val text = layout.layers.first { it.role == PlaybackStageLayer.DANMAKU }
      val expectedRadius = parameters.curvature.radiusOrNull()?.times(parameters.scale)
      assertEquals(expectedRadius, video.curvature.radiusOrNull())
      assertEquals(video.curvature, text.curvature)
      assertTrue(text.content.widthMeters > video.content.widthMeters)
      assertEquals(text.baseLocalZ - video.baseLocalZ, text.localPose().t.z - video.localPose().t.z, .0001f)
    }
    assertEquals(cases.size, commits.size)
  }
}
