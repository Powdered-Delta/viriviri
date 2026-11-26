package com.m0e_n00b.viriviri

import android.util.Log
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Query
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.SystemDependencies
import com.meta.spatial.core.SystemDependencyConfig
import com.meta.spatial.core.Vector3
import com.meta.spatial.isdk.IsdkBoxCollider
import com.meta.spatial.isdk.IsdkGrabState
import com.meta.spatial.isdk.IsdkGrabbable
import com.meta.spatial.isdk.IsdkSystem
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.ControllerType
import com.meta.spatial.toolkit.Scale
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.TransformParent
import com.meta.spatial.toolkit.Visible
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal enum class ManipulationPhase { OPEN, UPDATE, RELEASE }

internal data class ManipulationResult(val pose: Pose, val commitGeometry: () -> Unit = {})

/** Produces a candidate layout; its closure runs only after final validation. Never writes root pose. */
internal fun interface SpatialPoseModifier {
  fun modify(proposed: Pose, phase: ManipulationPhase): ManipulationResult?
}

internal data class ManipulationPlacement(val id: Long, val pose: Pose)

/** One visible hit region controls one entity/group root; descendants inherit that transform once. */
internal data class SpatialManipulationBinding(
    val root: Entity,
    val handle: Entity,
    val generation: Long = 0L,
    val config: ManipulationConfig = ManipulationConfig(),
    val admitted: () -> Boolean = { true },
    val referencePose: () -> Pose? = { null },
    val radialCenter: () -> Vector3? = { null },
    val modifier: SpatialPoseModifier? = null,
    val placement: ManipulationPlacement? = null,
    val onApplied: (ManipulationPhase) -> Unit = {},
    val onEnded: (Boolean) -> Unit = {},
)

/**
 * Sole application-side commit owner for configured spatial manipulations.
 *
 * Controller trigger/grip share raw input, capture, offset and pose composition. A disabled native
 * grabbable may still report Grabbed: that observation NEVER rejects or cancels controller movement.
 * Native hand motion is an upstream adapter only in hand mode; modifiers/limits use this same commit.
 * Binding roots and their parent chain must have unit scale. UI callbacks request cancellation without
 * taking the frame lock; published ownership is an immutable snapshot.
 */
internal class SpatialManipulationSystem(
    private val bindings: () -> List<SpatialManipulationBinding>,
    private val worldPoseOf: (Entity) -> Pose?,
) : SystemBase() {
  private data class Capture(
      val binding: SpatialManipulationBinding,
      val start: Pose,
      val relative: Pose,
      var depthOffset: Float = 0f,
  )
  private data class NativeCapture(val binding: SpatialManipulationBinding, val start: Pose)
  private data class PlacementKey(val generation: Long, val id: Long)
  private data class IdlePose(val generation: Long, val pose: Pose)

  private val captures = mutableMapOf<Entity, Capture>()
  private val nativeCaptures = mutableMapOf<Entity, NativeCapture>()
  private val heldPreviously = mutableMapOf<Entity, Int>()
  private val quarantinedControllers = mutableSetOf<Entity>()
  private val depthStickNeedsCenter = mutableSetOf<Entity>()
  private val appliedPlacements = mutableMapOf<Entity, PlacementKey>()
  private val idlePoses = mutableMapOf<Entity, IdlePose>()
  private val acceptedPoses = mutableMapOf<Entity, IdlePose>()
  private val nativeArmed = mutableSetOf<Entity>()
  private val loggedRejections = mutableSetOf<Entity>()
  private val cancelRequested = AtomicBoolean(false)
  private var controllerMode: Boolean? = null
  private var lastFrameNanos = System.nanoTime()
  @Volatile private var depthStickConsumers: Set<Entity> = emptySet()
  @Volatile private var grabbedRoots: Set<Entity> = emptySet()
  @Volatile private var consumedControllers: Set<Entity> = emptySet()

  val isDragging: Boolean get() = grabbedRoots.isNotEmpty()
  fun isGrabbed(root: Entity): Boolean = root in grabbedRoots
  fun isConsumed(controller: Entity): Boolean = controller in consumedControllers
  fun isDepthStickConsumed(controller: Entity): Boolean = controller in depthStickConsumers
  fun hasActiveControllers(): Boolean = activeInputs(ControllerType.CONTROLLER).isNotEmpty()

  /** Safe to call while holding a host lifecycle lock; frame callbacks do not take this lock. */
  fun cancel() {
    cancelRequested.set(true)
    grabbedRoots = emptySet()
    consumedControllers = emptySet()
  }

  // SDK 0.13.2 lists prerequisites in mustRunBefore: ISDK EARLY precedes this NORMAL system.
  override fun getDependencies() = SystemDependencies(
      mustRunBefore = mutableSetOf(SystemDependencyConfig(IsdkSystem::class)),
  )

  @Synchronized override fun execute() {
    val now = System.nanoTime()
    val elapsedSeconds = (now - lastFrameNanos).coerceIn(0L, 50_000_000L) / 1_000_000_000f
    lastFrameNanos = now
    if (cancelRequested.getAndSet(false)) {
      quarantinedControllers.addAll(captures.keys)
      quarantinedControllers.addAll(heldPreviously.filterValues { it != 0 }.keys)
      captures.values.toList().forEach { end(it.binding, true, "host cancellation") }
      nativeCaptures.values.toList().forEach { end(it.binding, true, "host cancellation") }
      captures.clear()
      nativeCaptures.clear()
      heldPreviously.clear()
      nativeArmed.clear()
    }
    val controllers = activeInputs(ControllerType.CONTROLLER)
    val usingControllers = controllers.isNotEmpty()
    val usingHands = !usingControllers && activeInputs(ControllerType.HAND).isNotEmpty()
    if (controllerMode != usingControllers) {
      controllerMode = usingControllers
      nativeArmed.clear()
    }
    val candidates = bindings().filter { it.admitted() && unitScaleChain(it.root) }
        .groupBy { it.root }.values.filter { it.size == 1 }.map { it.single() }
    val candidateRoots = candidates.mapTo(mutableSetOf()) { it.root }
    val available = candidates.filter { !hasBoundAncestor(it.root, candidateRoots) }
    val byRoot = available.associateBy { it.root }
    val visible = available.filter(::visible)
    val controllerEntities = controllers.toSet()
    val committed = mutableSetOf<Entity>()
    val consumed = mutableSetOf<Entity>()
    appliedPlacements.keys.retainAll(byRoot.keys)
    idlePoses.keys.retainAll(byRoot.keys)
    acceptedPoses.keys.retainAll(byRoot.keys)
    nativeArmed.retainAll(byRoot.keys)
    heldPreviously.keys.retainAll(controllerEntities)
    depthStickNeedsCenter.retainAll(controllerEntities)
    depthStickNeedsCenter.removeAll { it.getComponent<Controller>().buttonState and STICK_DIRECTION_MASK == 0 }
    quarantinedControllers.retainAll(Query.where { has(Controller.id, Transform.id) }.eval()
        .filter { it.isLocal() }.toSet())

    // Only these bound roots change native ownership. Other panels/ISDK input remain untouched.
    for (binding in available) {
      val grabbable = binding.root.tryGetComponent<IsdkGrabbable>() ?: continue
      val allowed = usingHands && visible(binding)
      if (grabbable.enabled != allowed) {
        grabbable.enabled = allowed
        binding.root.setComponent(grabbable)
      }
    }
    val controllerIterator = captures.iterator()
    while (controllerIterator.hasNext()) {
      val (controller, capture) = controllerIterator.next()
      val current = byRoot[capture.binding.root]
      if (controller !in controllerEntities || current == null || !sameSession(current, capture.binding) ||
          !visible(current) || current.placement != null &&
          appliedPlacements[current.root] != PlacementKey(current.generation, current.placement.id)) {
        controllerIterator.remove()
        consumed.add(controller)
        quarantinedControllers.add(controller)
        end(capture.binding, true, "binding/tracking changed")
      }
    }
    val nativeIterator = nativeCaptures.iterator()
    while (nativeIterator.hasNext()) {
      val (_, capture) = nativeIterator.next()
      val current = byRoot[capture.binding.root]
      if (!usingHands || current == null || !sameSession(current, capture.binding) || !visible(current) ||
          current.placement != null && appliedPlacements[current.root] !=
          PlacementKey(current.generation, current.placement.id)) {
        nativeIterator.remove()
        nativeArmed.remove(capture.binding.root)
        end(capture.binding, true, "binding/input mode changed")
      }
    }

    // Opening/reset uses the same constraints/modifier/commit, before any capture can acquire.
    for (binding in available) {
      val placement = binding.placement ?: continue
      val key = PlacementKey(binding.generation, placement.id)
      if (appliedPlacements[binding.root] == key) continue
      if (commit(binding, placement.pose, placement.pose, ManipulationPhase.OPEN, committed)) {
        appliedPlacements[binding.root] = key
        idlePoses[binding.root] = IdlePose(binding.generation, worldPoseOf(binding.root) ?: placement.pose)
      }
    }

    for (controller in controllers) {
      val data = controller.getComponent<Controller>()
      val buttons = data.buttonState and ALL_GRAB_BUTTONS
      val previous = heldPreviously.put(controller, buttons) ?: buttons
      if (controller in quarantinedControllers) {
        consumed.add(controller)
        if (buttons == 0) quarantinedControllers.remove(controller)
        continue
      }
      val pose = worldPoseOf(controller)?.takeIf(ManipulationTransform::finite)
      val capture = captures[controller]
      if (capture != null) {
        val binding = byRoot[capture.binding.root] ?: continue
        consumed.add(controller)
        if (pose == null) {
          captures.remove(controller)
          quarantinedControllers.add(controller)
          end(binding, true, "invalid controller pose")
          continue
        }
        val released = buttons and mask(binding.config) == 0
        val phase = if (released) ManipulationPhase.RELEASE else ManipulationPhase.UPDATE
        var proposed = pose * capture.relative
        if (binding.config.depthFromThumbstick) {
          val position = proposed.t
          val delta = if (released) 0f else depthStickDirection(data.buttonState) * elapsedSeconds * DEPTH_METERS_PER_SECOND
          capture.depthOffset = nudgeGrabDepthOffset(position.z, capture.depthOffset, delta, checkNotNull(binding.config.limits.z))
          proposed = Pose(Vector3(position.x, position.y, position.z + capture.depthOffset), proposed.q)
        }
        val applied = commit(binding, proposed, capture.start, phase, committed)
        if (released || !applied) {
          captures.remove(controller)
          if (!applied) quarantinedControllers.add(controller)
          end(binding, !applied, if (applied) "buttons released" else "pose rejected")
        }
        continue
      }
      if (pose == null || cancelRequested.get()) continue
      val origin = pose.t
      val end = pose * Vector3(0f, 0f, POINTER_DISTANCE_METERS)
      val hit = getScene().lineSegmentIntersect(origin, end)?.entity ?: continue
      val binding = visible.firstOrNull { candidate ->
        val configured = buttons and mask(candidate.config)
        configured and previous.inv() != 0 && candidate.root !in committed &&
            captures.values.none { it.binding.root == candidate.root } &&
            (hit == candidate.handle || hit == candidate.root) &&
            grabBarHitFraction(candidate.root, origin, end) != null
      } ?: continue
      val rootPose = worldPoseOf(binding.root)?.takeIf(ManipulationTransform::finite) ?: continue
      // Native grabState is deliberately irrelevant: this mode already owns the scoped transform.
      val newCapture = Capture(snapshot(binding), rootPose, pose.inverse() * rootPose)
      if (commit(binding, rootPose, rootPose, ManipulationPhase.UPDATE, committed)) {
        captures[controller] = newCapture
        consumed.add(controller)
        Log.d(TAG, "begin controller=$controller root=${binding.root} buttons=$buttons " +
            "generation=${binding.generation} nativeObserved=${nativeGrabbed(binding.root)}")
      } else {
        consumed.add(controller)
        quarantinedControllers.add(controller)
      }
    }

    // A hand's SDK movement is a proposal. Constraints and deformation still have one app commit.
    if (usingHands && !cancelRequested.get()) for (binding in visible) {
      if (binding.root in committed) continue
      val grabbed = nativeGrabbed(binding.root)
      val capture = nativeCaptures[binding.root]
      if (!grabbed) nativeArmed.add(binding.root)
      val proposed = worldPoseOf(binding.root)?.takeIf(ManipulationTransform::finite)
      if (proposed == null) {
        val fallback = capture?.start ?: idlePoses[binding.root]
            ?.takeIf { it.generation == binding.generation }?.pose
        if (fallback != null) restoreAccepted(binding, fallback, committed)
        if (capture != null) {
          nativeCaptures.remove(binding.root)
          end(binding, true, "invalid hand pose")
        }
        nativeArmed.remove(binding.root)
        continue
      }
      if (capture != null) {
        val phase = if (grabbed) ManipulationPhase.UPDATE else ManipulationPhase.RELEASE
        val applied = commit(binding, proposed, capture.start, phase, committed)
        if (!grabbed || !applied) {
          nativeCaptures.remove(binding.root)
          if (!applied) {
            restoreAccepted(binding, capture.start, committed)
            nativeArmed.remove(binding.root)
          }
          end(binding, !applied, if (applied) "hand released" else "hand pose rejected")
        }
      } else if (grabbed && binding.root in nativeArmed) {
        val start = idlePoses[binding.root]?.takeIf { it.generation == binding.generation }?.pose ?: proposed
        if (commit(binding, proposed, start, ManipulationPhase.UPDATE, committed)) {
          nativeCaptures[binding.root] = NativeCapture(snapshot(binding), start)
          Log.d(TAG, "begin hand root=${binding.root} generation=${binding.generation}")
        } else {
          restoreAccepted(binding, start, committed)
          nativeArmed.remove(binding.root)
        }
      } else if (grabbed) {
        // A rejected native session remains quarantined until release; SDK may still move it.
        val fallback = idlePoses[binding.root]?.takeIf { it.generation == binding.generation }?.pose
        if (fallback != null) restoreAccepted(binding, fallback, committed)
      }
    }
    for (binding in available) {
      if (captures.values.none { it.binding.root == binding.root } && binding.root !in nativeCaptures &&
          (!usingHands || !nativeGrabbed(binding.root))) {
        worldPoseOf(binding.root)?.takeIf(ManipulationTransform::finite)?.let {
          idlePoses[binding.root] = IdlePose(binding.generation, it)
          if (acceptedPoses[binding.root]?.generation != binding.generation) {
            acceptedPoses[binding.root] = IdlePose(binding.generation, it)
          }
        }
      }
    }
    if (captures.values.any { it.binding.config.depthFromThumbstick }) {
      // The owning controller alone moves depth. Hold both stage sticks out of tuning/seek until
      // centered, so releasing the grab with a deflected stick cannot resize or seek the video.
      depthStickNeedsCenter.addAll(controllerEntities)
    }
    depthStickConsumers = depthStickNeedsCenter.toSet()
    if (cancelRequested.get()) {
      grabbedRoots = emptySet()
      consumedControllers = emptySet()
    } else {
      grabbedRoots = captures.values.mapTo(mutableSetOf()) { it.binding.root } + nativeCaptures.keys
      consumedControllers = consumed.toSet()
    }
  }

  private fun snapshot(binding: SpatialManipulationBinding) =
      binding.copy(config = binding.config.copy(inputs = binding.config.inputs.toSet()))

  private fun sameSession(current: SpatialManipulationBinding, previous: SpatialManipulationBinding) =
      current.generation == previous.generation && current.config == previous.config

  private fun visible(binding: SpatialManipulationBinding) =
      binding.admitted() && binding.root.tryGetComponent<Visible>()?.isVisible != false &&
          binding.handle.tryGetComponent<Visible>()?.isVisible != false

  private fun reference(binding: SpatialManipulationBinding, start: Pose): Pose? =
      when (binding.config.referenceFrame) {
        ManipulationReferenceFrame.WORLD -> Pose()
        ManipulationReferenceFrame.CAPTURE_START -> start
        ManipulationReferenceFrame.EXTERNAL -> binding.referencePose()
        ManipulationReferenceFrame.PARENT -> {
          val parent = binding.root.tryGetComponent<TransformParent>()?.entity
          if (parent == null || parent == Entity.nullEntity()) Pose() else worldPoseOf(parent)
        }
      }?.takeIf(ManipulationTransform::finite)

  /** A modifier can compute geometry, but no write occurs until all pose/binding checks pass. */
  private fun commit(
      binding: SpatialManipulationBinding,
      proposed: Pose,
      start: Pose,
      phase: ManipulationPhase,
      committed: MutableSet<Entity>,
  ): Boolean {
    if (binding.root in committed || cancelRequested.get() || !binding.admitted()) return false
    val frame = reference(binding, start) ?: return rejected(binding, "missing reference")
    val limits = binding.config.limits
    val center = binding.radialCenter()
    if (limits.horizontalRadius != null && center == null) return rejected(binding, "missing radial center")
    val filtered = (if (phase == ManipulationPhase.OPEN) proposed
        else ManipulationTransform.filter(proposed, start, frame, binding.config.axes))
        ?: return rejected(binding, "invalid axis proposal")
    val bounded = ManipulationTransform.limit(
        filtered, frame, limits.copy(yaw = null, pitch = null, roll = null), center,
    ) ?: return rejected(binding, "invalid position bounds")
    val layout = if (binding.modifier == null) ManipulationResult(bounded)
        else binding.modifier.modify(bounded, phase) ?: return rejected(binding, "modifier rejected")
    val accepted = ManipulationTransform.limit(layout.pose, frame, limits, center)
        ?: return rejected(binding, "invalid final bounds")
    if (!ManipulationTransform.finite(accepted)) return rejected(binding, "non-finite result")
    // UI may reset/hide between proposal and commit. Reject a replacement generation.
    val current = bindings().singleOrNull { it.root == binding.root }
    if (current == null || !sameSession(current, binding) || !current.admitted() || cancelRequested.get()) return false
    val parent = binding.root.tryGetComponent<TransformParent>()?.entity
    val local = if (parent == null || parent == Entity.nullEntity()) accepted
        else (worldPoseOf(parent)?.takeIf(ManipulationTransform::finite) ?: return false).inverse() * accepted
    binding.root.setComponent(Transform(local))
    layout.commitGeometry()
    acceptedPoses[binding.root] = IdlePose(binding.generation, accepted)
    committed.add(binding.root)
    loggedRejections.remove(binding.root)
    binding.onApplied(phase)
    return true
  }

  private fun rejected(binding: SpatialManipulationBinding, reason: String): Boolean {
    if (loggedRejections.add(binding.root)) Log.w(TAG, "rejected root=${binding.root}: $reason")
    return false
  }

  /** SDK hand movement happened upstream; rejected proposals must not remain visibly applied. */
  private fun restoreAccepted(binding: SpatialManipulationBinding, fallback: Pose, committed: MutableSet<Entity>) {
    if (binding.root in committed || cancelRequested.get()) return
    val current = bindings().singleOrNull { it.root == binding.root } ?: return
    if (!sameSession(current, binding) || !current.admitted()) return
    val accepted = acceptedPoses[binding.root]?.takeIf { it.generation == binding.generation }?.pose ?: fallback
    if (!ManipulationTransform.finite(accepted)) return
    val parent = binding.root.tryGetComponent<TransformParent>()?.entity
    val local = if (parent == null || parent == Entity.nullEntity()) accepted
        else (worldPoseOf(parent)?.takeIf(ManipulationTransform::finite) ?: return).inverse() * accepted
    binding.root.setComponent(Transform(local))
    committed.add(binding.root)
  }

  private fun end(binding: SpatialManipulationBinding, cancelled: Boolean, reason: String) {
    Log.d(TAG, "end root=${binding.root} generation=${binding.generation} cancelled=$cancelled reason=$reason")
    binding.onEnded(cancelled)
  }

  private fun activeInputs(type: ControllerType): List<Entity> =
      Query.where { has(Controller.id, Transform.id) }.eval().filter { entity ->
        entity.isLocal() && entity.getComponent<Controller>().let { it.isActive && it.type == type }
      }.toList()

  private fun mask(config: ManipulationConfig): Int {
    var result = 0
    if (ManipulationInput.TRIGGER in config.inputs) result = result or ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR
    if (ManipulationInput.GRIP in config.inputs) result = result or ButtonBits.ButtonSqueezeL or ButtonBits.ButtonSqueezeR
    return result
  }

  private fun depthStickDirection(buttons: Int): Int {
    val up = buttons and (ButtonBits.ButtonThumbLU or ButtonBits.ButtonThumbRU) != 0
    val down = buttons and (ButtonBits.ButtonThumbLD or ButtonBits.ButtonThumbRD) != 0
    return when {
      up == down -> 0
      up -> 1
      else -> -1
    }
  }

  private fun nativeGrabbed(root: Entity) = root.tryGetComponent<IsdkGrabbable>()?.grabState == IsdkGrabState.Grabbed

  private fun unitScaleChain(root: Entity): Boolean {
    var entity: Entity? = root
    val seen = mutableSetOf<Entity>()
    while (entity != null && entity != Entity.nullEntity()) {
      if (!seen.add(entity)) return false
      val scale = entity.tryGetComponent<Scale>()?.scale
      if (scale != null && (!finite(scale) || abs(scale.x - 1f) > 0.0001f || abs(scale.y - 1f) > 0.0001f || abs(scale.z - 1f) > 0.0001f)) return false
      entity = entity.tryGetComponent<TransformParent>()?.entity
    }
    return true
  }

  /** A bound ancestor owns its descendants; do not apply an independent child binding as well. */
  private fun hasBoundAncestor(root: Entity, roots: Set<Entity>): Boolean {
    var parent = root.tryGetComponent<TransformParent>()?.entity
    val seen = mutableSetOf<Entity>()
    while (parent != null && parent != Entity.nullEntity()) {
      if (!seen.add(parent) || parent in roots) return true
      parent = parent.tryGetComponent<TransformParent>()?.entity
    }
    return false
  }

  /** Root-local bounds exclude reset/click-only regions of the same visual panel. */
  fun grabBarHitFraction(root: Entity, origin: Vector3, end: Vector3): Float? {
    val collider = root.tryGetComponent<IsdkBoxCollider>() ?: return null
    val inverse = (worldPoseOf(root)?.takeIf(ManipulationTransform::finite) ?: return null).inverse()
    val localOrigin = inverse * origin - collider.offset
    val direction = inverse * end - collider.offset - localOrigin
    val half = collider.size * 0.5f
    if (!finite(localOrigin) || !finite(direction) || !finite(half) || half.x <= 0f || half.y <= 0f || half.z <= 0f) return null
    var near = 0f
    var far = 1f
    for ((start, delta, radius) in listOf(
        Triple(localOrigin.x, direction.x, half.x),
        Triple(localOrigin.y, direction.y, half.y),
        Triple(localOrigin.z, direction.z, half.z),
    )) {
      if (abs(delta) < 0.000001f) {
        if (abs(start) > radius) return null
      } else {
        val first = (-radius - start) / delta
        val second = (radius - start) / delta
        near = max(near, min(first, second))
        far = min(far, max(first, second))
        if (near > far) return null
      }
    }
    return near
  }

  private fun finite(value: Vector3) = value.x.isFinite() && value.y.isFinite() && value.z.isFinite()

  companion object {
    private const val TAG = "ViriManipulation"
    private const val POINTER_DISTANCE_METERS = 5f
    private const val DEPTH_METERS_PER_SECOND = .55f
    private val STICK_DIRECTION_MASK = ButtonBits.ButtonThumbLL or ButtonBits.ButtonThumbLR or
        ButtonBits.ButtonThumbLU or ButtonBits.ButtonThumbLD or ButtonBits.ButtonThumbRL or
        ButtonBits.ButtonThumbRR or ButtonBits.ButtonThumbRU or ButtonBits.ButtonThumbRD
    private val ALL_GRAB_BUTTONS = ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR or
        ButtonBits.ButtonSqueezeL or ButtonBits.ButtonSqueezeR
  }
}
