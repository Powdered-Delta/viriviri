package com.m0e_n00b.viriviri

import com.meta.spatial.runtime.MaterialSidedness
import com.meta.spatial.runtime.PanelShapeConfig
import com.meta.spatial.runtime.PanelShapeType
import com.meta.spatial.runtime.SceneMaterial
import com.meta.spatial.runtime.SceneMesh
import com.meta.spatial.runtime.SceneTexture
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The SDK supplies the retained Compose texture. Draw it exactly once with no glass material. */
internal fun createCockpitStageDanmakuMesh(shape: PanelShapeConfig, texture: SceneTexture): SceneMesh {
  val material = SceneMaterial(texture, shape.alphaMode, shape.panelShader).apply {
    setUnlit(shape.unlit)
    setStereoMode(shape.stereoMode)
    setSidedness(MaterialSidedness.FRONT_SIDED)
  }
  if (shape.panelShapeType == PanelShapeType.CYLINDER) {
    // Match PanelShapeConfig's native video cylinder, including its axis origin and arc width.
    val fullCircle = (2 * PI).toFloat()
    val radius = maxOf(shape.radiusForCylinderOrSphere, shape.width / fullCircle)
    return SceneMesh.cylinderSurface(radius, shape.height, shape.width / (radius * fullCircle), material)
  }
  return SceneMesh.singleSidedQuad(shape.width, shape.height, material)
}
