package com.m0e_n00b.viriviri

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Vector3
import com.meta.spatial.isdk.IsdkBoxCollider
import com.meta.spatial.toolkit.PanelDimensions
import com.meta.spatial.toolkit.Scale
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.TransformParent
import kotlin.math.atan2
import kotlin.math.sqrt

/** Outer behavior of the input group. Computes layout; only the pipeline invokes its commit. */
internal class InputPanelDeformer(
    private val root: Entity,
    private val keyboard: Entity,
    private val handle: Entity,
    private val headWorldPose: () -> Pose?,
) : SpatialPoseModifier {
  private val keyboardLocal = keyboard.getComponent<Transform>().transform
  private val handleLocal = handle.getComponent<Transform>().transform
  private val handleSize = handle.getComponent<PanelDimensions>().dimensions
  private var appliedScale = Float.NaN
  private var lastYaw = 0f

  init {
    val keyboardSize = keyboard.getComponent<PanelDimensions>().dimensions
    require(keyboardSize.x > 0f && keyboardSize.y > 0f && handleSize.x > 0f && handleSize.y > 0f)
    // Authored offsets belong to this independent group, never MediaStage.
    for ((child, local) in listOf(keyboard to keyboardLocal, handle to handleLocal)) {
      child.setComponent(TransformParent(root))
      child.setComponent(Transform(local))
    }
  }

  override fun modify(proposed: Pose, phase: ManipulationPhase): ManipulationResult? {
    val head = headWorldPose()?.takeIf(ManipulationTransform::finite) ?: return null
    if (!ManipulationTransform.finite(proposed)) return null
    val dx = proposed.t.x - head.t.x
    val dz = proposed.t.z - head.t.z
    val distance = sqrt(dx * dx + dz * dz)
    if (!distance.isFinite()) return null
    val yaw = if (distance > 0.01f) Math.toDegrees(atan2(dx, dz).toDouble()).toFloat() else lastYaw
    val geometry = InputPanelDistanceProfile.at(distance)
    val pose = Pose(proposed.t, Quaternion(geometry.sdkPitchDegrees, yaw, 0f))
    return ManipulationResult(pose) {
      lastYaw = yaw
      applyGeometry(geometry.scale)
    }
  }

  private fun applyGeometry(scale: Float) {
    if (appliedScale == scale) return
    for ((child, local) in listOf(keyboard to keyboardLocal, handle to handleLocal)) {
      child.setComponent(Scale(Vector3(scale, scale, scale)))
      child.setComponent(Transform(Pose(local.t * scale, local.q)))
    }
    // Left circle only: the reset button on the right never becomes a drag target.
    root.setComponent(IsdkBoxCollider(
        size = Vector3(handleSize.y * scale, handleSize.y * scale, handleSize.y * scale / 2f),
        offset = Vector3(handleLocal.t.x - (handleSize.x - handleSize.y) / 2f,
            handleLocal.t.y, handleLocal.t.z) * scale,
    ))
    appliedScale = scale
  }
}
