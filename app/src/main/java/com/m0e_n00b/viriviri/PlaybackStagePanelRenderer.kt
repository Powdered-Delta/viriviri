package com.m0e_n00b.viriviri

import android.util.Log
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Vector3
import com.meta.spatial.runtime.AlphaMode
import com.meta.spatial.runtime.DepthWrite
import com.meta.spatial.runtime.PanelConfigOptions
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.runtime.PanelShapeLayerBlendType
import com.meta.spatial.toolkit.PanelRenderMode
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.UIPanelRenderOptions
import com.meta.spatial.toolkit.Visible

// SceneMaterial color channels are R=1, G=2, B=4, A=8.
private const val DANMAKU_ALPHA_WRITE_MASK = 8
private const val DANMAKU_RGBA_WRITE_MASK = 15

internal fun stageDanmakuRenderOptions(cockpit: Boolean): UIPanelRenderOptions =
    UIPanelRenderOptions(
        if (cockpit) PanelRenderMode.Mesh()
        else PanelRenderMode.Layer(layerBlendType = PanelShapeLayerBlendType.ALPHA_BLEND),
    )

internal fun configureStageDanmakuPanel(config: PanelConfigOptions, zIndex: Int) {
  config.enableTransparent = true
  config.includeGlass = false
  val layer = config.layerConfig
  if (layer == null) {
    config.forceSceneTexture = true
    // Android's Compose surface is premultiplied. Draw it as scene color without a layer aperture.
    config.alphaMode = AlphaMode.PREMULTIPLIED
    config.sceneMeshCreator = ::createCockpitStageDanmakuMesh
  } else {
    layer.zIndex = zIndex
  }
}

/** One complete geometry commit for video and retained UI outputs. */
internal class PlaybackStagePanelRenderer(
    private val config: (PlaybackStageLayout, PlaybackStageLayerGeometry) -> PanelConfigOptions,
    private val prepareStage: (PlaybackStageGeometry) -> Unit,
    private val stageWorldPose: () -> Pose?,
    private val updateVideo: (PlaybackStageLayout) -> PanelSceneObject,
) {
  fun apply(layout: PlaybackStageLayout, panels: Map<PlaybackStageLayer, PanelSceneObject>): Boolean {
    // No partial acknowledgement if the ECS hierarchy has not been initialized yet.
    val entities = panels.mapValues { (_, panel) ->
      val entity = panel.entity ?: return false
      if (entity.tryGetComponent<Transform>() == null) return false
      entity
    }
    if (stageWorldPose() == null) return false
    prepareStage(layout.geometry)
    if (stageWorldPose() == null) return false
    val currentPanels = panels.toMutableMap()
    currentPanels[PlaybackStageLayer.VIDEO] = updateVideo(layout)
    for (layer in layout.layers) {
      if (layer.role == PlaybackStageLayer.VIDEO) continue // Never reshape video: device regression.
      val panel = currentPanels.getValue(layer.role)
      val uiSurface = panel.surface
      val uiDisplay = panel.display
      val shapeConfig = config(layout, layer)
      panel.reshape(shapeConfig)
      check(panel.surface === uiSurface && panel.display === uiDisplay) { "Stage UI output changed during reshape" }
      panel.clearCrop()
      panel.setScale(Vector3(1f, 1f, 1f))
      if (layer.role == PlaybackStageLayer.DANMAKU) {
        val drawsDanmakuAsMesh = shapeConfig.layerConfig == null
        val materials = checkNotNull(panel.materials) { "Danmaku scene material unavailable after reshape" }
        check(materials.isNotEmpty()) { "Danmaku scene material unavailable after reshape" }
        for (material in materials) {
          // With a compositor layer, the mesh opens alpha and the layer supplies glyph RGB.
          // In the cockpit the curved mesh itself supplies the only glyph sample.
          material.setColorWrite(
              if (drawsDanmakuAsMesh) DANMAKU_RGBA_WRITE_MASK else DANMAKU_ALPHA_WRITE_MASK,
          )
          material.setDepthWrite(DepthWrite.DISABLE)
        }
      }
    }
    for (layer in layout.layers) {
      // Fresh absolute local pose: never retain a world rotation propagated during reparenting.
      val localPose = layer.localPose()
      entities.getValue(layer.role).setComponent(Transform(localPose))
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
