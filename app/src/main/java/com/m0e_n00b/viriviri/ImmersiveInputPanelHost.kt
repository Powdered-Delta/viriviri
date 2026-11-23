package com.m0e_n00b.viriviri

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.SystemDependencies
import com.meta.spatial.core.SystemDependencyConfig
import com.meta.spatial.core.Vector3
import com.meta.spatial.isdk.IsdkGrabConstraints
import com.meta.spatial.isdk.IsdkGrabbable
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.Visible
import kotlin.math.sqrt

/** Lifecycle, opening requests and admission only; the manipulation pipeline commits geometry. */
internal class ImmersiveInputPanelHost(
    private val placement: InputPanelPlacementSession,
    private val inputEligible: () -> Boolean,
    private val headWorldPose: () -> Pose?,
    private val manipulationGrabbed: (Entity) -> Boolean,
) : SystemBase() {
  private var anchor: Entity? = null
  private var keyboard: Entity? = null
  private var bar: Entity? = null
  private var deformer: InputPanelDeformer? = null
  private var foreground = false
  private var displayed = false
  private var visibilityGeneration by mutableStateOf(0L)
  private var openingGeneration = -1L
  private var pendingPlacement: ManipulationPlacement? = null

  // SDK 0.13.2 lists systems that run after this host in mustRunAfter.
  override fun getDependencies() = SystemDependencies(
      mustRunAfter = mutableSetOf(SystemDependencyConfig(SpatialManipulationSystem::class)),
  )

  @Synchronized fun bind(root: Entity, panel: Entity, handle: Entity) {
    check(anchor == null) { "Input group already bound" }
    anchor = root
    keyboard = panel
    bar = handle
    deformer = InputPanelDeformer(root, panel, handle, headWorldPose)
    // Native hands supply translation. Manual controller axes are configured on the binding.
    root.setComponent(IsdkGrabConstraints(lockFlagsValue =
        IsdkGrabConstraints.LockFlags.ROTATION.or(IsdkGrabConstraints.LockFlags.SCALE).value))
    root.setComponent(IsdkGrabbable(enabled = false))
    listOf(root, panel, handle).forEach { it.setComponent(Visible(false)) }
  }

  @Synchronized fun setForeground(active: Boolean) {
    if (foreground == active) return
    foreground = active
    if (active) placement.claim(this)
    else {
      hide()
      placement.release(this)
    }
  }

  @Synchronized override fun execute() {
    if (anchor == null) return
    if (!foreground || !placement.owns(this) || !inputEligible()) {
      hide()
      return
    }
    val requestedOpening = placement.openingGeneration()
    if ((displayed || pendingPlacement != null) && openingGeneration != requestedOpening) hide()
    if (displayed || pendingPlacement != null) return
    val head = headWorldPose()?.takeIf(ManipulationTransform::finite) ?: return
    val forward = head.q * Vector3(0f, 0f, 1f)
    val horizontalLength = sqrt(forward.x * forward.x + forward.z * forward.z)
    if (!horizontalLength.isFinite() || horizontalLength < 0.1f) return
    val distance = InputPanelDistanceProfile.OPENING_DISTANCE
    val y = placement.openingHeight(this, head.t.y - InputPanelDistanceProfile.BELOW_HEAD)
    val position = Vector3(head.t.x + forward.x / horizontalLength * distance, y,
        head.t.z + forward.z / horizontalLength * distance)
    visibilityGeneration++
    openingGeneration = requestedOpening
    pendingPlacement = ManipulationPlacement(visibilityGeneration, Pose(position))
  }

  @Synchronized fun manipulationBinding(): SpatialManipulationBinding? {
    if (!foreground || !placement.owns(this) || !inputEligible() ||
        (!displayed && pendingPlacement == null)) return null
    val root = anchor ?: return null
    val handle = bar ?: return null
    val modifier = deformer ?: return null
    val generation = visibilityGeneration
    fun admitted() = synchronized(this) {
      generation == visibilityGeneration && foreground && placement.owns(this) && inputEligible() &&
          (displayed || pendingPlacement != null)
    }
    return SpatialManipulationBinding(
        root = root,
        handle = handle,
        generation = generation,
        config = INPUT_MANIPULATION,
        admitted = ::admitted,
        radialCenter = { headWorldPose()?.takeIf(ManipulationTransform::finite)?.t },
        modifier = modifier,
        placement = pendingPlacement,
        onApplied = { phase -> synchronized(this) {
          if (admitted() && phase == ManipulationPhase.OPEN) {
            pendingPlacement = null
            displayed = true
            listOfNotNull(anchor, keyboard, bar).forEach { it.setComponent(Visible(true)) }
          }
        } },
        onEnded = { cancelled -> synchronized(this) {
          if (!cancelled && admitted() && displayed) retainHeight(root)
        } },
    )
  }

  /** Queued input actions keep the exact visible-host lease that admitted them. */
  @Synchronized fun captureInputAdmission(): () -> Boolean {
    val generation = visibilityGeneration
    return { synchronized(this) {
      generation == visibilityGeneration && displayed && foreground && placement.owns(this) && inputEligible()
    } }
  }

  @Synchronized fun resetToDefault() {
    if (!foreground || !placement.owns(this) || !inputEligible()) return
    hide()
    placement.reset(this)
  }

  private fun retainHeight(root: Entity) {
    placement.retainHeight(this, root.getComponent<Transform>().transform.t.y)
  }

  private fun hide() {
    val root = anchor ?: return
    if (displayed || pendingPlacement != null) {
      visibilityGeneration++
      if (displayed && manipulationGrabbed(root)) retainHeight(root)
      root.setComponent(IsdkGrabbable(enabled = false))
      listOfNotNull(anchor, keyboard, bar).forEach { it.setComponent(Visible(false)) }
    }
    displayed = false
    pendingPlacement = null
  }

  @Synchronized fun close() {
    hide()
    placement.release(this)
    foreground = false
    // Nodes stay owned by the loaded scene.
    anchor = null
    keyboard = null
    bar = null
    deformer = null
  }

  private companion object {
    val INPUT_MANIPULATION = ManipulationConfig(
        axes = ManipulationAxes.TRANSLATION,
        limits = ManipulationLimits(horizontalRadius = 0f..InputPanelDistanceProfile.MAXIMUM_DRAG_DISTANCE),
    )
  }
}
