package com.m0e_n00b.viriviri

import com.meta.spatial.runtime.AlphaMode
import com.meta.spatial.runtime.LayerConfig
import com.meta.spatial.runtime.PanelShapeConfig
import com.meta.spatial.runtime.PanelShapeLayerBlendType
import com.meta.spatial.runtime.PanelShapeType
import com.meta.spatial.toolkit.PanelRenderMode
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStageOverlayGeometryTest {
  @Test fun screenDanmakuUsesATransparentSceneTextureWithoutACompositorLayer() {
    assertTrue(stageDanmakuRenderOptions().renderMode is PanelRenderMode.Mesh)
    // Mesh.applyTo clears the default layer; PanelConfigOptions requires Android Build.BOARD.
    val config = PanelShapeConfig().apply { layerConfig = null }
    configureStageDanmakuPanel(config)
    assertNull(config.layerConfig)
    assertTrue(config.forceSceneTexture)
    assertTrue(config.enableTransparent)
    assertFalse(config.includeGlass)
    assertEquals(AlphaMode.PREMULTIPLIED, config.alphaMode)
    assertNotNull(config.sceneMeshCreator)
  }

  @Test fun backdropTextAndWorkbenchAreOrderedBeforeTheNativeCursor() {
    val backdrop = PlaybackStageTransparency.BACKDROP.renderOrder
    val text = PlaybackStageTransparency.TEXT.renderOrder
    val workbench = PlaybackStageTransparency.WORKBENCH.renderOrder
    assertTrue(backdrop < text && text < workbench)
    assertTrue("Stay inside the SDK range", backdrop >= -3)
    assertTrue("Draw before the SDK cursor's default offset", workbench < 0)
  }

  @Test fun orderingAnAlphaApertureKeepsSdkTextureLayerAndShape() {
    val layer = LayerConfig(zIndex = 4)
    val config = PanelShapeConfig().apply {
      layerConfig = layer
      layerBlendType = PanelShapeLayerBlendType.ALPHA_BLEND
      enableLayerFeatheredEdge = true
      panelShapeType = PanelShapeType.CYLINDER
      width = 1.6f
      height = .5f
      radiusForCylinderOrSphere = 1.5f
    }
    PlaybackStageTransparency.WORKBENCH.orderPanelAperture(config)

    assertSame(layer, config.layerConfig)
    assertEquals(4, layer.zIndex)
    assertEquals(AlphaMode.TRANSLUCENT_HOLE_PUNCH, config.alphaMode)
    assertTrue(config.forceSceneTexture)
    assertTrue(config.enableLayerFeatheredEdge)
    assertEquals(PanelShapeType.CYLINDER, config.panelShapeType)
    assertEquals(1.6f, config.width, 0f)
    assertEquals(.5f, config.height, 0f)
    assertEquals(1.5f, config.radiusForCylinderOrSphere, 0f)
    assertNotNull(config.sceneMeshCreator)
    assertSame(config.sceneMeshCreator, config.generateSceneMeshCreator())
  }

  @Test fun orderingAnAlphaApertureDoesNotTouchOpaqueVideoOrSceneMeshes() {
    val opaque = PanelShapeConfig().apply {
      layerConfig = LayerConfig(zIndex = 1)
      layerBlendType = PanelShapeLayerBlendType.OPAQUE
    }
    val mesh = PanelShapeConfig().apply {
      layerConfig = null
      layerBlendType = PanelShapeLayerBlendType.ALPHA_BLEND
    }
    for (config in listOf(opaque, mesh)) {
      PlaybackStageTransparency.BACKDROP.orderPanelAperture(config)
      assertNull(config.sceneMeshCreator)
    }
  }

  @Test fun portraitTextKeepsTheFullViewportAndSurfaceOriginAcrossShapeChanges() {
    val panels = PlaybackStageLayer.entries.associateWith { Any() }
    val commits = mutableListOf<PlaybackStageLayout>()
    val stage = PlaybackStageController(2.4f, 1.35f, panels::get) { layout, _ ->
      commits += layout
      true
    }
    stage.setVideoSize(1080, 1920, 1f)
    val flat = PlaybackStageParameters(1f, curvature = PlaybackStageCurvature.Flat)
    val tight = PlaybackStageParameters(.7f, curvature = PlaybackStageCurvature.Cylinder(1.5f))
    val cases = listOf(
        tight, // A curved start uses the same geometry writer as later updates.
        flat,
        flat.copy(curvature = PlaybackStageCurvature.Cylinder(8f)),
        tight,
        tight.copy(scale = 1.2f),
        flat,
    )
    val baseline = stageDanmakuGeometry(2.4f, 1.35f, null)
    for (parameters in cases) {
      stage.setParameters(parameters)
      stage.flush()
      val layout = commits.last()
      val video = layout.videoLayer
      val text = layout.layers.first { it.role == PlaybackStageLayer.DANMAKU }
      val radius = parameters.curvature.radiusOrNull()?.times(parameters.scale)
      val width = text.content.widthMeters
      val height = text.content.heightMeters
      val mesh = stageDanmakuGeometry(width, height, text.curvature.radiusOrNull())
      assertArrayEquals(baseline.indices, mesh.indices)
      assertArrayEquals(baseline.uvs, mesh.uvs, 0f)
      assertEquals(mesh.positions.size, mesh.normals.size)
      val vertexCount = mesh.positions.size / 3
      assertTrue(mesh.indices.all { it in 0 until vertexCount })
      assertEquals(0f, mesh.uvs[0], 0f)
      assertEquals(0f, mesh.uvs[1], 0f)
      assertEquals(1f, mesh.uvs[mesh.uvs.lastIndex - 1], 0f)
      assertEquals(1f, mesh.uvs.last(), 0f)
      val center = (vertexCount / 2 - 1) * 3
      val right = mesh.positions.size - 6
      assertEquals(0f, mesh.positions[center], 0f)
      assertEquals(0f, mesh.positions[center + 2], 0f)
      assertEquals(text.baseLocalZ, text.localPose().t.z + mesh.positions[center + 2], 0f)
      assertEquals(video.baseLocalZ, video.localPose().t.z + (radius ?: 0f), .0001f)
      assertEquals(height, mesh.positions[1] - mesh.positions[4], .0001f)
      assertEquals(2.4f * parameters.scale, width, .0001f)
      assertEquals(1.35f * parameters.scale, height, .0001f)
      assertEquals(height * 9f / 16f, video.content.widthMeters, .0001f)
      assertEquals(-mesh.positions[0], mesh.positions[right], .0001f)
      assertEquals(mesh.positions[2], mesh.positions[right + 2], .0001f)
      if (radius == null) {
        assertEquals(width / 2f, mesh.positions[right], .0001f)
        assertTrue((0 until vertexCount).all { mesh.positions[it * 3 + 2] == 0f })
      } else {
        assertEquals(width / 2f, radius * asin(mesh.positions[right] / radius), .0001f)
        assertTrue(mesh.positions[2] < 0f)
        assertTrue(mesh.positions[right] > video.content.widthMeters / 2f)
        for (vertex in 0 until vertexCount) {
          val i = vertex * 3
          assertEquals(radius, hypot(mesh.positions[i], mesh.positions[i + 2] + radius), .0001f)
        }
        val videoEdge = video.content.halfWidth
        val edgeOnVideo = video.localPose().t.z + radius * cos(videoEdge / radius)
        val edgeOnText = text.localPose().t.z + radius * (cos(videoEdge / radius) - 1f)
        assertEquals(text.baseLocalZ - video.baseLocalZ, edgeOnText - edgeOnVideo, .0001f)
      }
    }
    assertEquals(cases.size, commits.size)
    assertArrayEquals(baseline.positions, stageDanmakuGeometry(2.4f, 1.35f, null).positions, 0f)
  }

  @Test fun videoPresentationsUseFinalGeometryWithoutReplacingTheOutput() {
    val surface = Any()
    val opaqueApertures = mutableListOf<PanelShapeConfig>()
    val retired = mutableListOf<Any>()
    val video = RetainedStageVideoOutput(
        output = surface,
        createPresentation = { output, geometry ->
          assertSame(surface, output)
          opaqueApertures += PanelShapeConfig().also {
            PlaybackStagePanelShapeOptions(
                geometry.content.widthMeters, geometry.content.heightMeters, geometry.curvature,
            ).applyGeometryTo(it)
          }
          Any()
        },
        destroyPresentation = retired::add,
    )
    val stage = PlaybackStageController(2.4f, 1.35f, { Unit }) { _, _ -> true }
    val flat = PlaybackStageParameters(1f)
    val curved = flat.copy(curvature = PlaybackStageCurvature.Cylinder(1.5f))
    val cases = listOf(
        flat to (1920 to 1080),
        curved to (1920 to 1080),
        curved.copy(scale = .7f) to (1920 to 1080),
        curved.copy(scale = .7f) to (1080 to 1920),
        flat to (1080 to 1920),
    )
    for ((parameters, frameSize) in cases) {
      stage.setParameters(parameters)
      stage.setVideoSize(frameSize.first, frameSize.second, 1f)
      val geometry = stage.layout.videoLayer
      val old = video.presentation
      video.updateGeometry(geometry)
      if (old != null) assertSame(old, retired.last())
      val live = video.presentation
      video.updateGeometry(geometry)
      assertSame(live, video.presentation)
      val config = opaqueApertures.last()
      val radius = geometry.curvature.radiusOrNull()
      assertEquals(geometry.content.widthMeters, config.width, 0f)
      assertEquals(geometry.content.heightMeters, config.height, 0f)
      assertEquals(if (radius == null) PanelShapeType.QUAD else PanelShapeType.CYLINDER, config.panelShapeType)
      if (radius != null) assertEquals(radius, config.radiusForCylinderOrSphere, 0f)
      assertEquals(geometry.baseLocalZ, geometry.localPose().t.z + (radius ?: 0f), .0001f)
    }
    assertEquals(cases.size, opaqueApertures.size)
    video.clearPresentation()
    assertEquals(cases.size, retired.size)
    assertNull(video.presentation)
    assertSame(surface, video.output)
  }

  @Test fun failedPresentationCanRetryOnTheSameOutput() {
    val surface = Any()
    val destroyed = mutableListOf<Any>()
    var fail = false
    val video = RetainedStageVideoOutput(surface, { output, _ ->
      assertSame(surface, output)
      check(!fail)
      Any()
    }, destroyed::add)
    val stage = PlaybackStageController(2.4f, 1.35f, { Unit }) { _, _ -> true }
    video.updateGeometry(stage.layout.videoLayer)
    val first = video.presentation
    stage.setParameters(PlaybackStageParameters(.7f, curvature = PlaybackStageCurvature.Cylinder(1.5f)))
    fail = true
    assertTrue(runCatching { video.updateGeometry(stage.layout.videoLayer) }.isFailure)
    assertNull(video.presentation)
    assertSame(first, destroyed.single())
    fail = false
    video.updateGeometry(stage.layout.videoLayer)
    assertSame(surface, video.output)
    assertNotNull(video.presentation)
    assertEquals(1, destroyed.size)
  }
}
