package com.m0e_n00b.viriviri

import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Vector3
import kotlin.math.floor
import kotlin.math.sqrt

internal enum class ManipulationInput { TRIGGER, GRIP }
internal enum class ManipulationOperation { DRAG }
internal enum class ManipulationReferenceFrame { WORLD, PARENT, CAPTURE_START, EXTERNAL }

/** Manual permissions in the configured frame. Derived modifiers have their own final limits. */
internal data class ManipulationAxes(
    val x: Boolean = true,
    val y: Boolean = true,
    val z: Boolean = true,
    val yaw: Boolean = true,
    val pitch: Boolean = true,
    val roll: Boolean = true,
) {
  companion object {
    val ALL = ManipulationAxes()
    val TRANSLATION = ManipulationAxes(yaw = false, pitch = false, roll = false)
  }
}

/** Metres for position, degrees for angles. Radius is world XZ about the supplied centre. */
internal data class ManipulationLimits(
    val x: ClosedFloatingPointRange<Float>? = null,
    val y: ClosedFloatingPointRange<Float>? = null,
    val z: ClosedFloatingPointRange<Float>? = null,
    val yaw: ClosedFloatingPointRange<Float>? = null,
    val pitch: ClosedFloatingPointRange<Float>? = null,
    val roll: ClosedFloatingPointRange<Float>? = null,
    val horizontalRadius: ClosedFloatingPointRange<Float>? = null,
) {
  init {
    for (range in listOf(x, y, z, yaw, pitch, roll, horizontalRadius)) {
      require(range == null || range.start.isFinite() && range.endInclusive.isFinite() &&
          range.start <= range.endInclusive) { "Manipulation bounds must be finite and ascending" }
    }
    require(horizontalRadius == null || horizontalRadius.start >= 0f) { "Radius must be non-negative" }
  }
}

/** Supply an immutable input set; sessions snapshot it when acquiring a binding. */
internal data class ManipulationConfig(
    val inputs: Set<ManipulationInput> = setOf(ManipulationInput.TRIGGER, ManipulationInput.GRIP),
    val operation: ManipulationOperation = ManipulationOperation.DRAG,
    val axes: ManipulationAxes = ManipulationAxes.ALL,
    val limits: ManipulationLimits = ManipulationLimits(),
    val referenceFrame: ManipulationReferenceFrame = ManipulationReferenceFrame.WORLD,
    val depthFromThumbstick: Boolean = false,
) {
  init {
    require(inputs.isNotEmpty()) { "A manipulation binding needs at least one input" }
    require(!depthFromThumbstick || referenceFrame == ManipulationReferenceFrame.WORLD && axes.z && limits.z != null) {
      "Grab depth input requires a bounded world Z axis"
    }
  }
}

/** A held stick starts from the visible bound, so reversing direction never pays back overshoot. */
internal fun nudgeGrabDepthOffset(
    handDepth: Float,
    currentOffset: Float,
    delta: Float,
    bounds: ClosedFloatingPointRange<Float>,
): Float {
  if (delta == 0f) return currentOffset
  val visibleDepth = (handDepth + currentOffset).coerceIn(bounds)
  return (visibleDepth + delta).coerceIn(bounds) - handDepth
}

/** Pure calculations; no entity writes, input polling or keyboard-specific behaviour. */
internal object ManipulationTransform {
  /** Filter a proposed world pose against the capture-start pose in [reference]'s coordinates. */
  fun filter(proposed: Pose, start: Pose, reference: Pose, axes: ManipulationAxes): Pose? {
    if (!finite(proposed) || !finite(start) || !finite(reference)) return null
    if (axes == ManipulationAxes.ALL) return Pose(proposed.t, proposed.q)
    val frame = Pose(reference.t, reference.q.normalize())
    val inverse = frame.inverse()
    val local = inverse * proposed
    val initial = inverse * start
    val position = Vector3(
        if (axes.x) local.t.x else initial.t.x,
        if (axes.y) local.t.y else initial.t.y,
        if (axes.z) local.t.z else initial.t.z,
    )
    val rotation = when {
      axes.yaw && axes.pitch && axes.roll -> proposed.q
      !axes.yaw && !axes.pitch && !axes.roll -> start.q
      else -> {
        val originalAngles = initial.q.normalize().toEuler()
        val angles = nearestEuler(local.q.normalize().toEuler(), originalAngles)
        frame.q * Quaternion(
            if (axes.pitch) angles.x else originalAngles.x,
            if (axes.yaw) angles.y else originalAngles.y,
            if (axes.roll) angles.z else originalAngles.z,
        )
      }
    }
    val result = Pose(frame * position, rotation)
    return result.takeIf(::finite)
  }

  /**
   * Clamp in the configured frame, then constrain world horizontal radius. Conflicting constraints
   * reject the sample instead of publishing a pose outside either bound. Missing radial centre
   * also rejects the sample. At zero radius a positive minimum uses deterministic world +Z.
   */
  fun limit(proposed: Pose, reference: Pose, limits: ManipulationLimits, radialCenter: Vector3?): Pose? {
    if (!finite(proposed) || !finite(reference)) return null
    val frame = Pose(reference.t, reference.q.normalize())
    val inverse = frame.inverse()
    val local = inverse * proposed
    if (!finite(local)) return null
    val boundedPosition = Vector3(
        clamp(local.t.x, limits.x), clamp(local.t.y, limits.y), clamp(local.t.z, limits.z),
    )
    var position = frame * boundedPosition
    val rotation = if (limits.yaw == null && limits.pitch == null && limits.roll == null) proposed.q else {
      // SDK Euler is X=pitch, Y=yaw, Z=roll, in degrees. Choose the equivalent branch whose
      // angular projection changes the orientation least according to the configured intervals.
      val canonical = local.q.normalize().toEuler()
      val first = anglesNearBounds(canonical, limits)
      val second = anglesNearBounds(alternative(canonical), limits)
      val angles = if (boundCost(first, limits) <= boundCost(second, limits)) first else second
      frame.q * Quaternion(clamp(angles.x, limits.pitch), clamp(angles.y, limits.yaw), clamp(angles.z, limits.roll))
    }
    limits.horizontalRadius?.let { range ->
      val centre = radialCenter?.takeIf(::finite) ?: return null
      val dx = position.x.toDouble() - centre.x
      val dz = position.z.toDouble() - centre.z
      val radius = sqrt(dx * dx + dz * dz)
      if (!radius.isFinite()) return null
      val distance = radius.coerceIn(range.start.toDouble(), range.endInclusive.toDouble())
      position = if (radius > 0.000001) {
        val scale = distance / radius
        Vector3((centre.x + dx * scale).toFloat(), position.y, (centre.z + dz * scale).toFloat())
      } else if (distance > 0.0) {
        Vector3(centre.x, position.y, (centre.z + distance).toFloat())
      } else position
    }
    val finalLocal = inverse * position
    if (!inside(finalLocal.x, limits.x) || !inside(finalLocal.y, limits.y) || !inside(finalLocal.z, limits.z)) return null
    return Pose(position, rotation).takeIf(::finite)
  }

  fun finite(pose: Pose): Boolean = finite(pose.t) &&
      pose.q.w.isFinite() && pose.q.x.isFinite() && pose.q.y.isFinite() && pose.q.z.isFinite() &&
      pose.q.norm().isFinite() && pose.q.norm() > 0.00000001f

  private fun finite(value: Vector3) = value.x.isFinite() && value.y.isFinite() && value.z.isFinite()
  private fun clamp(value: Float, range: ClosedFloatingPointRange<Float>?) =
      if (range == null) value else value.coerceIn(range.start, range.endInclusive)
  private fun inside(value: Float, range: ClosedFloatingPointRange<Float>?) =
      value.isFinite() && (range == null || value >= range.start - 0.00001f && value <= range.endInclusive + 0.00001f)

  /** Equivalent Euler branch nearest the capture start avoids a partial-axis jump at yaw +/-90. */
  private fun nearestEuler(angles: Vector3, start: Vector3): Vector3 {
    fun nearest(value: Vector3) = Vector3(near(value.x, start.x), near(value.y, start.y), near(value.z, start.z))
    val first = nearest(angles)
    val second = nearest(alternative(angles))
    fun cost(value: Vector3): Double {
      val x = value.x.toDouble() - start.x
      val y = value.y.toDouble() - start.y
      val z = value.z.toDouble() - start.z
      return x * x + y * y + z * z
    }
    return if (cost(first) <= cost(second)) first else second
  }

  private fun alternative(angles: Vector3) = Vector3(angles.x + 180f, 180f - angles.y, angles.z + 180f)

  /** Pick one equivalent turn; pose constraints do not represent accumulated revolutions. */
  private fun near(angle: Float, reference: Float): Float {
    val delta = angle.toDouble() - reference
    return (reference + delta - 360.0 * floor((delta + 180.0) / 360.0)).toFloat()
  }

  private fun anglesNearBounds(value: Vector3, limits: ManipulationLimits): Vector3 {
    fun nearBounds(angle: Float, range: ClosedFloatingPointRange<Float>?): Float =
        if (range == null) angle else near(angle, ((range.start.toDouble() + range.endInclusive) / 2.0).toFloat())
    return Vector3(nearBounds(value.x, limits.pitch), nearBounds(value.y, limits.yaw), nearBounds(value.z, limits.roll))
  }

  private fun boundCost(value: Vector3, limits: ManipulationLimits): Double {
    fun cost(angle: Float, range: ClosedFloatingPointRange<Float>?): Double {
      val delta = angle.toDouble() - clamp(angle, range)
      return delta * delta
    }
    return cost(value.x, limits.pitch) + cost(value.y, limits.yaw) + cost(value.z, limits.roll)
  }
}
