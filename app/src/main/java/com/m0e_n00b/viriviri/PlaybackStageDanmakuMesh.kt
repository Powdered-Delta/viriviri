package com.m0e_n00b.viriviri

import android.graphics.Color
import com.meta.spatial.runtime.AlphaMode
import com.meta.spatial.runtime.DepthWrite
import com.meta.spatial.runtime.MaterialSidedness
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.runtime.PanelShapeConfig
import com.meta.spatial.runtime.PanelShapeType
import com.meta.spatial.runtime.SceneMaterial
import com.meta.spatial.runtime.SceneMesh
import com.meta.spatial.runtime.SceneTexture
import com.meta.spatial.runtime.TriangleMesh
import com.meta.spatial.toolkit.PanelRenderMode
import com.meta.spatial.toolkit.UIPanelRenderOptions
import kotlin.math.cos
import kotlin.math.sin

internal fun stageDanmakuRenderOptions(): UIPanelRenderOptions =
    UIPanelRenderOptions(PanelRenderMode.Mesh())

internal fun configureStageDanmakuPanel(config: PanelShapeConfig) {
  check(config.layerConfig == null) { "Stage text must not depend on a compositor aperture" }
  config.enableTransparent = true
  config.includeGlass = false
  config.forceSceneTexture = true
  config.alphaMode = AlphaMode.PREMULTIPLIED
  config.sceneMeshCreator = ::createStageDanmakuMesh
}

private fun createStageDanmakuMesh(config: PanelShapeConfig, texture: SceneTexture): SceneMesh {
  // Draw the Compose texture directly, including outside a portrait video's aperture. The SDK
  // default panel mesh adds a backing surface; text uses one transparent color pass, no depth write.
  val material = SceneMaterial(texture, config.alphaMode, config.panelShader).apply {
    setUnlit(config.unlit)
    setStereoMode(config.stereoMode)
    setSidedness(MaterialSidedness.DOUBLE_SIDED)
    setColorWrite(0b1111)
    setDepthWrite(DepthWrite.DISABLE)
    PlaybackStageTransparency.TEXT.applyTo(this)
  }
  val radius = config.radiusForCylinderOrSphere.takeIf { config.panelShapeType == PanelShapeType.CYLINDER }
  return withDanmakuTriangles(stageDanmakuGeometry(config.width, config.height, radius), material) {
    SceneMesh.fromTriangleMesh(it, false)
  }
}

internal fun updateStageDanmakuMesh(panel: PanelSceneObject, geometry: PlaybackStageLayerGeometry) {
  val surface = panel.surface
  val display = panel.display
  val mesh = checkNotNull(panel.mesh)
  val vertices = stageDanmakuGeometry(
      geometry.content.widthMeters,
      geometry.content.heightMeters,
      geometry.curvature.radiusOrNull(),
  )
  // Keep the mesh installed. reshape() swaps the SceneMesh on the live panel and must not be used
  // on this overlay. updateSceneMesh uploads into the original mesh and marks the object dirty.
  panel.updateSceneMesh {
    val material = checkNotNull(getMaterial(0)) { "Stage text mesh has no color material" }
    withDanmakuTriangles(vertices, material) {
      updateWithTriangleMesh(it)
    }
  }
  check(panel.mesh === mesh && panel.surface === surface && panel.display === display) {
    "Stage text render resources changed"
  }
}

internal data class StageDanmakuMeshData(
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray,
    val indices: IntArray,
)

// Identical topology for flat and curved. An even segment count puts an actual vertex at x=0.
private const val DANMAKU_SEGMENTS = 48
private const val DANMAKU_VERTICES = (DANMAKU_SEGMENTS + 1) * 2

internal fun stageDanmakuGeometry(width: Float, height: Float, radius: Float?): StageDanmakuMeshData {
  val positions = FloatArray(DANMAKU_VERTICES * 3)
  val normals = FloatArray(DANMAKU_VERTICES * 3)
  val uvs = FloatArray(DANMAKU_VERTICES * 2)
  val indices = IntArray(DANMAKU_SEGMENTS * 6)
  for (column in 0..DANMAKU_SEGMENTS) {
    val u = column.toFloat() / DANMAKU_SEGMENTS
    val arcX = width * (u - 0.5f)
    val angle = if (radius == null) 0f else arcX / radius
    val x = if (radius == null) arcX else radius * sin(angle)
    // Same arc as the SDK cylinder, expressed relative to the surface rather than its axis.
    val z = if (radius == null) 0f else radius * (cos(angle) - 1f)
    for (row in 0..1) {
      val vertex = column * 2 + row
      positions[vertex * 3] = x
      positions[vertex * 3 + 1] = height * (0.5f - row)
      positions[vertex * 3 + 2] = z
      normals[vertex * 3] = sin(angle)
      normals[vertex * 3 + 2] = -cos(angle)
      uvs[vertex * 2] = u
      uvs[vertex * 2 + 1] = row.toFloat()
    }
    if (column < DANMAKU_SEGMENTS) {
      val top = column * 2
      val i = column * 6
      indices[i] = top
      indices[i + 1] = top + 2
      indices[i + 2] = top + 1
      indices[i + 3] = top + 2
      indices[i + 4] = top + 3
      indices[i + 5] = top + 1
    }
  }
  return StageDanmakuMeshData(positions, normals, uvs, indices)
}

private inline fun <T> withDanmakuTriangles(
    data: StageDanmakuMeshData,
    material: SceneMaterial,
    use: (TriangleMesh) -> T,
): T {
  val triangles = TriangleMesh(DANMAKU_VERTICES, data.indices.size,
      intArrayOf(0, data.indices.size), arrayOf(material))
  try {
    triangles.updateGeometry(0, data.positions, data.normals, data.uvs, IntArray(DANMAKU_VERTICES) { Color.WHITE })
    triangles.updatePrimitives(0, data.indices)
    return use(triangles)
  } finally {
    triangles.destroy()
  }
}
