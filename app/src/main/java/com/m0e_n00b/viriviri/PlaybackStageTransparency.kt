package com.m0e_n00b.viriviri

import com.meta.spatial.core.SpatialSDKExperimentalAPI
import com.meta.spatial.runtime.PanelShapeConfig
import com.meta.spatial.runtime.PanelShapeLayerBlendType
import com.meta.spatial.runtime.SceneMaterial
import com.meta.spatial.runtime.SortOrder

/** Back-to-front order in the eye buffer; compositor layer indices cannot order a color mesh. */
internal enum class PlaybackStageTransparency(val renderOrder: Int) {
  // Both SDK 0.13.2 cursor meshes use translucent order 0. Keep the apertures before
  // them; a later alpha hole-punch can erase an otherwise valid native hit dot.
  BACKDROP(-3),
  TEXT(-2),
  WORKBENCH(-1);

  @OptIn(SpatialSDKExperimentalAPI::class)
  fun applyTo(material: SceneMaterial) {
    material.setSortOrder(SortOrder.TRANSLUCENT)
    material.setRenderOrder(renderOrder)
  }

  fun orderPanelAperture(config: PanelShapeConfig) {
    if (config.layerConfig == null || config.layerBlendType != PanelShapeLayerBlendType.ALPHA_BLEND) return
    // Resolve the SDK's alpha shader and texture requirements before installing the wrapper.
    // Keep its aperture geometry, blend and depth state; only order it against stage text.
    val sdkCreator = config.generateSceneMeshCreator()
    config.sceneMeshCreator = { texture ->
      sdkCreator(this, texture).also { mesh -> mesh.materials?.forEach(::applyTo) }
    }
  }
}
