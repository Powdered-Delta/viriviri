package com.m0e_n00b.viriviri

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Query
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector4
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.runtime.SceneLayer
import com.meta.spatial.toolkit.Panel
import com.meta.spatial.toolkit.SceneObjectSystem

/** One compositor color owner preserves panel fades while applying immersive brightness. */
class PanelLayerAlphaSystem(private val sceneObjectSystem: SceneObjectSystem) : SystemBase() {
  private data class Applied(val layer: SceneLayer, val brightness: Float, val alpha: Float)
  private val applied = mutableMapOf<Entity, Applied>()

  override fun execute() {
    val panels = Query.where { has(Panel.id) }.eval()
    applied.keys.retainAll(panels.toSet())
    val brightness = immersiveEnvironmentUi.value.videoBrightness
    for (entity in panels) {
      val panel = sceneObjectSystem.getSceneObject(entity)?.getNow(null) as? PanelSceneObject
      val layer = panel?.layer ?: continue
      val alpha = entity.tryGetComponent<PanelLayerAlpha>()?.layerAlpha?.coerceIn(0f, 1f) ?: 1f
      val previous = applied[entity]
      if (previous == null && brightness == 1f && alpha == 1f &&
          entity.tryGetComponent<PanelLayerAlpha>() == null) continue
      if (previous?.layer === layer && previous.brightness == brightness && previous.alpha == alpha) continue
      layer.setColorScaleBias(Vector4(brightness, brightness, brightness, alpha), Vector4(0f))
      applied[entity] = Applied(layer, brightness, alpha)
    }
  }
}
