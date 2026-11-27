package com.m0e_n00b.viriviri

import android.util.Log
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Vector3
import com.meta.spatial.runtime.PanelConfigOptions
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.runtime.PanelShape
import com.meta.spatial.runtime.PanelShapeConfig
import com.meta.spatial.runtime.PanelShapeLayerBlendType
import com.meta.spatial.runtime.PanelShapeType
import com.meta.spatial.runtime.PanelSurface
import com.meta.spatial.runtime.Scene
import com.meta.spatial.runtime.SceneObject
import com.meta.spatial.runtime.StereoMode
import com.meta.spatial.toolkit.MediaPanelRenderOptions
import com.meta.spatial.toolkit.MediaPanelSettings
import com.meta.spatial.toolkit.MediaPanelShapeOptions
import com.meta.spatial.toolkit.PanelInputOptions
import com.meta.spatial.toolkit.PixelDisplayOptions
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.UIPanelShapeOptions
import com.meta.spatial.toolkit.Visible

internal class PlaybackStagePanelShapeOptions(
    private val width: Float,
    private val height: Float,
    private val curvature: PlaybackStageCurvature,
) : MediaPanelShapeOptions, UIPanelShapeOptions {
  override fun applyTo(config: PanelConfigOptions) = applyGeometryTo(config)

  // Same shape fields as SDK 0.13.2's QuadShapeOptions / CylinderShapeOptions.
  fun applyGeometryTo(shape: PanelShapeConfig) {
    shape.includeGlass = false
    shape.width = width
    shape.height = height
    when (curvature) {
      is PlaybackStageCurvature.Cylinder -> {
        shape.panelShapeType = PanelShapeType.CYLINDER
        shape.radiusForCylinderOrSphere = curvature.radiusMeters
      }
      PlaybackStageCurvature.Flat -> shape.panelShapeType = PanelShapeType.QUAD
    }
  }
}

internal fun stageVideoPanelConfig(geometry: PlaybackStageLayerGeometry, zIndex: Int): PanelConfigOptions =
    MediaPanelSettings(
        shape = PlaybackStagePanelShapeOptions(geometry.content.widthMeters, geometry.content.heightMeters, geometry.curvature),
        display = PixelDisplayOptions(width = IMMERSIVE_VIDEO_OUTPUT_WIDTH, height = IMMERSIVE_VIDEO_OUTPUT_HEIGHT),
        rendering = MediaPanelRenderOptions(stereoMode = StereoMode.None, zIndex = zIndex),
        input = PanelInputOptions(0),
    ).toPanelConfigOptions().apply {
      layerConfig?.zIndex = zIndex
      // The default SDK builder uses this blend mode to make the aspect-fitted video aperture.
      layerBlendType = PanelShapeLayerBlendType.OPAQUE
    }

/** Geometry can retire a presentation, but cannot replace or release the decoder output. */
internal class RetainedStageVideoOutput<Output : Any, Presentation : Any>(
    val output: Output,
    private val createPresentation: (Output, PlaybackStageLayerGeometry) -> Presentation,
    private val destroyPresentation: (Presentation) -> Unit,
) {
  var presentation: Presentation? = null
    private set
  private var geometry: PlaybackStageLayerGeometry? = null

  fun updateGeometry(next: PlaybackStageLayerGeometry) {
    if (presentation != null && geometry == next) return
    clearPresentation()
    presentation = createPresentation(output, next)
    geometry = next
  }

  fun clearPresentation() {
    presentation?.let(destroyPresentation)
    presentation = null
    geometry = null
  }
}

internal class PlaybackStageVideoPresentation(val sceneObject: SceneObject, val shape: PanelShape) {
  fun destroy() {
    val mesh = sceneObject.mesh
    shape.destroy()
    sceneObject.destroy()
    mesh?.destroy()
  }
}

/** Owns native shape and pose writes; the host only manages the video output lifecycle. */
internal class PlaybackStagePanelRenderer(
    private val videoZIndex: Int,
    private val backdropConfig: (PlaybackStageLayerGeometry) -> PanelConfigOptions,
    private val prepareStage: (PlaybackStageGeometry) -> Unit,
    private val stageWorldPose: () -> Pose?,
    private val updateVideo: (PlaybackStageLayerGeometry) -> Unit,
) {
  fun createVideoOutput(scene: Scene, geometry: PlaybackStageLayerGeometry): PanelSurface {
    val config = stageVideoPanelConfig(geometry, videoZIndex)
    // Same output options as a media PanelSceneObject, but the swapchain outlives its presentation.
    return PanelSurface(scene, config.calcLayoutWidthInPx(), config.calcLayoutHeightInPx(),
        config.mips, config.samplerConfig, true, config.forceSceneTexture, config.effectShader,
        checkNotNull(config.layerConfig).secure)
  }

  fun createVideoPresentation(
      scene: Scene,
      entity: Entity,
      output: PanelSurface,
      geometry: PlaybackStageLayerGeometry,
  ): PlaybackStageVideoPresentation {
    entity.setComponent(Transform(geometry.localPose()))
    val objectToDraw = SceneObject(scene, entity)
    try {
      // Build the SDK aperture and compositor layer together from the final shape on a fresh
      // object. Do not reshape an existing video object or bind a new Surface for geometry.
      val shape = PanelShape(scene, stageVideoPanelConfig(geometry, videoZIndex), output, objectToDraw)
      return PlaybackStageVideoPresentation(objectToDraw, shape)
    } catch (error: Exception) {
      val mesh = objectToDraw.mesh
      objectToDraw.destroy()
      mesh?.destroy()
      throw error
    }
  }

  fun apply(layout: PlaybackStageLayout, panels: Map<PlaybackStageLayer, SceneObject>): Boolean {
    // No partial acknowledgement if the ECS hierarchy has not been initialized yet.
    val entities = panels.mapValues { (_, panel) ->
      val entity = panel.entity ?: return false
      if (entity.tryGetComponent<Transform>() == null) return false
      entity
    }
    if (stageWorldPose() == null) return false
    val backdrop = panels[PlaybackStageLayer.BACKDROP] as? PanelSceneObject ?: return false
    val text = panels[PlaybackStageLayer.DANMAKU] as? PanelSceneObject ?: return false
    prepareStage(layout.geometry)
    if (stageWorldPose() == null) return false
    updateVideo(layout.videoLayer)
    for (layer in layout.layers) {
      when (layer.role) {
        PlaybackStageLayer.VIDEO -> Unit
        PlaybackStageLayer.BACKDROP -> {
          val surface = backdrop.surface
          val display = backdrop.display
          backdrop.reshape(backdropConfig(layer))
          check(backdrop.surface === surface && backdrop.display === display) { "Backdrop output changed during reshape" }
          backdrop.clearCrop()
          backdrop.setScale(Vector3(1f, 1f, 1f))
        }
        PlaybackStageLayer.DANMAKU -> updateStageDanmakuMesh(text, layer)
      }
      // Fresh absolute local pose: never retain a world rotation propagated during reparenting.
      val localPose = layer.localPose()
      if (layer.role != PlaybackStageLayer.VIDEO) {
        entities.getValue(layer.role).setComponent(Transform(localPose))
      }
      if (BuildConfig.DEBUG) {
        Log.i("ViriViriStage", "batch ${layer.role} content=${layer.content.widthMeters}x${layer.content.heightMeters} " +
            "scale=${layout.scale} radius=${layer.curvature.radiusOrNull()} baseZ=${layer.baseLocalZ} " +
            "carrierZ=${localPose.t.z}")
      }
    }
    entities.getValue(PlaybackStageLayer.DANMAKU).setComponent(Visible(true))
    return true
  }
}
