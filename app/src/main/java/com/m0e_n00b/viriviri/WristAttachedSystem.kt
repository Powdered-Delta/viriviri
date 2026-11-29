package com.m0e_n00b.viriviri

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Query
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.AvatarBody
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.ControllerType
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.Visible

internal class WristAttachedSystem(
    private val panel: () -> Entity?,
    private val enabled: () -> Boolean,
    private val worldPoseOf: (Entity) -> Pose?,
    private val onInputSourceChanged: (Long?) -> Unit,
) : SystemBase() {
  override fun execute() {
    val entity = panel() ?: return
    if (!enabled()) {
      hide(entity)
      return
    }

    val avatarBody = Query.where { has(AvatarBody.id) }.eval()
        .firstOrNull { it.isLocal() && it.getComponent<AvatarBody>().isPlayerControlled }
        ?.getComponent<AvatarBody>() ?: return hide(entity)
    val input = avatarBody.leftHand.takeUnless { it == Entity.nullEntity() } ?: return hide(entity)
    val controller = input.tryGetComponent<Controller>()?.takeIf { it.isActive } ?: return hide(entity)
    val head = worldPoseOf(avatarBody.head) ?: return hide(entity)
    val inputPose = worldPoseOf(input) ?: return hide(entity)
    val offset = WristWatchPlacement.dorsalOffset(controller.type) ?: return hide(entity)

    val attached = entity.getComponent<WristAttached>()
    val watch = inputPose * (offset + attached.position)
    val center = WristWatchPlacement.centerTowardViewer(watch, head.t) ?: return hide(entity)
    val wasVisible = entity.tryGetComponent<Visible>()?.isVisible == true
    if (!WristWatchPlacement.isInRange(head, center, wasVisible)) {
      hide(entity)
      return
    }

    val facing = if (attached.faceUser) head.q else inputPose.q
    val rotation = attached.rotation
    entity.setComponent(Transform(Pose(center, facing * Quaternion(rotation.x, rotation.y, rotation.z))))
    if (!wasVisible) entity.setComponent(Visible(true))
    onInputSourceChanged(input.id)
  }

  private fun hide(entity: Entity) {
    onInputSourceChanged(null)
    if (entity.tryGetComponent<Visible>()?.isVisible != false) entity.setComponent(Visible(false))
  }
}

internal object WristWatchPlacement {
  private const val VIEWER_CLEARANCE_METERS = .07f

  // AvatarBody exposes active input transforms, not anatomical joints. The offsets (metres)
  // move back from each input origin onto the dorsal wrist. Calibrate both with the headset.
  fun dorsalOffset(type: ControllerType): Vector3? = when (type) {
    ControllerType.CONTROLLER -> Vector3(-0.035f, -0.045f, -0.095f)
    ControllerType.HAND -> Vector3(-0.055f, -0.090f, -0.045f)
    ControllerType.EYES -> null
  }

  fun centerTowardViewer(watch: Vector3, viewer: Vector3): Vector3? {
    val towardViewer = viewer - watch
    val distance = towardViewer.length()
    if (!distance.isFinite() || distance <= VIEWER_CLEARANCE_METERS) return null
    return watch + towardViewer * (VIEWER_CLEARANCE_METERS / distance)
  }

  fun isInRange(head: Pose, panelCenter: Vector3, wasVisible: Boolean): Boolean {
    val headToPanel = panelCenter - head.t
    val distance = headToPanel.length()
    // Hysteresis avoids chattering at the edge of the near-field cone.
    val near = if (wasVisible) 0.18f else 0.22f
    val far = if (wasVisible) 0.85f else 0.75f
    val front = if (wasVisible) 0.58f else 0.70f
    return distance in near..far && head.forward().dot(headToPanel / distance) >= front
  }
}
