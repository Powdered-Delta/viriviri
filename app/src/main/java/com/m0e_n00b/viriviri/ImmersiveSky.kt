package com.m0e_n00b.viriviri

import android.content.Context
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Vector4
import com.meta.spatial.runtime.Scene
import com.meta.spatial.runtime.SceneMaterial
import com.meta.spatial.runtime.SceneMaterialAttribute
import com.meta.spatial.runtime.SceneMaterialDataType
import com.meta.spatial.runtime.SceneMesh
import com.meta.spatial.runtime.SceneObject
import com.meta.spatial.runtime.SceneTexture
import com.meta.spatial.toolkit.SceneObjectSystem
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.Visible
import java.util.concurrent.CompletableFuture

/** Owns one SDK sky mesh and material whose texture remains bound during brightness updates. */
internal class ImmersiveSky(
    private val context: Context,
    scene: Scene,
    private val objects: SceneObjectSystem,
) : AutoCloseable {
  private var environment = ImmersiveEnvironment.MEDIA_ROOM
  private var brightness = 1f
  private val textures = mutableMapOf<ImmersiveEnvironment, SceneTexture>()
  private val material = SceneMaterial.custom(
      "viriviriSky",
      arrayOf(
          SceneMaterialAttribute(SKY_PANORAMA, SceneMaterialDataType.Texture2D),
          SceneMaterialAttribute(SKY_BRIGHTNESS, SceneMaterialDataType.Vector4),
      ),
  ).apply {
    setTexture(SKY_PANORAMA, textureFor(environment))
    setAttribute(SKY_BRIGHTNESS, Vector4(brightness))
  }
  // Use the same geometry and radius as the toolkit's mesh://skybox creator.
  private val mesh = SceneMesh.skybox(950f, material)
  private val entity = Entity.create(listOf(Transform(Pose()), Visible(false)))
  private val sky = SceneObject(scene, mesh, "Environment sky", entity)

  init {
    objects.addSceneObject(entity, CompletableFuture.completedFuture<SceneObject>(sky))
  }

  fun select(next: ImmersiveEnvironment) {
    if (next == environment) return
    material.setTexture(SKY_PANORAMA, textureFor(next))
    environment = next
  }

  fun setVisible(visible: Boolean) {
    entity.setComponent(Visible(visible))
  }

  fun setBrightness(level: Float) {
    if (brightness == level) return
    // SDK 0.13.2 replaces the albedo texture in setAlbedoColor; dim only the shader uniform.
    material.setAttribute(SKY_BRIGHTNESS, Vector4(level))
    brightness = level
  }

  private fun textureFor(environment: ImmersiveEnvironment): SceneTexture =
      textures.getOrPut(environment) {
        SceneTexture.fromResource(context, when (environment) {
          ImmersiveEnvironment.MEDIA_ROOM -> R.drawable.skydome
          ImmersiveEnvironment.COCKPIT -> R.drawable.cockpit_starfield
        })
      }

  override fun close() {
    objects.removeSceneObject(entity)
    sky.destroy()
    entity.destroy()
    mesh.destroy()
    material.destroy()
    textures.values.forEach { it.destroy() }
  }

  private companion object {
    const val SKY_BRIGHTNESS = "skyBrightness"
    const val SKY_PANORAMA = "skyPanorama"
  }
}
