package com.m0e_n00b.viriviri

import android.content.Context
import android.graphics.Color
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.runtime.AlphaMode
import com.meta.spatial.runtime.Scene
import com.meta.spatial.runtime.SceneMaterial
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
  private val textures = mutableMapOf<ImmersiveEnvironment, SceneTexture>()
  private val material = SceneMaterial(
      textureFor(environment), AlphaMode.OPAQUE, SceneMaterial.TEXTURED_UNLIT_SHADER,
  ).apply { setUnlit(true) }
  // Use the same geometry and radius as the toolkit's mesh://skybox creator.
  private val mesh = SceneMesh.skybox(950f, material)
  private val entity = Entity.create(listOf(Transform(Pose()), Visible(false)))
  private val sky = SceneObject(scene, mesh, "Environment sky", entity)
  private var brightness = 1f

  init {
    objects.addSceneObject(entity, CompletableFuture.completedFuture<SceneObject>(sky))
  }

  fun select(next: ImmersiveEnvironment) {
    if (next == environment) return
    material.setAlbedoTexture(textureFor(next))
    environment = next
  }

  fun setVisible(visible: Boolean) {
    entity.setComponent(Visible(visible))
  }

  fun setBrightness(level: Float) {
    if (brightness == level) return
    material.setAlbedoColor(Color.valueOf(level, level, level, 1f))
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
}
