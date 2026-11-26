package com.m0e_n00b.viriviri

import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.SystemBase
import com.meta.spatial.core.SystemDependencies
import com.meta.spatial.core.SystemDependencyConfig
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.Transform
import kotlin.math.abs

internal const val COCKPIT_CONSOLE_WIDTH = .098f
internal const val COCKPIT_CONSOLE_HEIGHT = .252f
private const val RESET_COVER_OPEN_DEGREES = 110f

/** The existing console panel owns clicks. This system only animates its decorative lid. */
internal class CockpitResetCoverSystem(
    private val pointers: PointerInfoSystem,
    private val cover: () -> Entity?,
    private val console: () -> Entity?,
    private val worldPoseOf: (Entity) -> Pose?,
    private val enabled: () -> Boolean,
) : SystemBase() {
  private var boundEntity: Entity? = null
  private var restPose: Pose? = null
  private var progress = 0f
  private var lastFrameNs = 0L

  override fun getDependencies() = SystemDependencies(
      mustRunBefore = mutableSetOf(SystemDependencyConfig(PointerInfoSystem::class)),
  )

  override fun execute() {
    val entity = cover() ?: return
    if (boundEntity != entity) {
      restPose = entity.tryGetComponent<Transform>()?.transform ?: return
      boundEntity = entity
      progress = 0f
      lastFrameNs = 0L
    }
    val rest = restPose ?: return
    val now = System.nanoTime()
    val elapsed = if (lastFrameNs == 0L) .016f
        else ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0f, .05f)
    lastFrameNs = now
    val active = enabled()
    val aimed = active && pointsAtReset()
    val next = if (!active) 0f else
        (progress + if (aimed) elapsed / .22f else -elapsed / .26f).coerceIn(0f, 1f)
    if (next == progress) return
    progress = next
    val eased = next * next * (3f - 2f * next)
    entity.setComponent(Transform(rest * Pose(Vector3(0f), Quaternion(RESET_COVER_OPEN_DEGREES * eased, 0f, 0f))))
  }

  private fun pointsAtReset(): Boolean {
    val panel = console() ?: return false
    val inverse = worldPoseOf(panel)?.inverse() ?: return false
    fun aimed(hit: Entity?, origin: Vector3?, target: Vector3?): Boolean =
        hit == panel && origin != null && target != null &&
            hitsCockpitResetRegion(inverse * origin, inverse * target)
    return aimed(pointers.leftEntity, pointers.leftRayOrigin, pointers.leftRayTarget) ||
        aimed(pointers.rightEntity, pointers.rightRayOrigin, pointers.rightRayTarget)
  }
}

/** Console-local projection. The upper 40% belongs to reset, the lower 40% to lights. */
internal fun hitsCockpitResetRegion(origin: Vector3, target: Vector3): Boolean {
  val dz = target.z - origin.z
  if (abs(dz) < .0001f) return false
  val t = -origin.z / dz
  if (t !in 0f..1f) return false
  val x = origin.x + (target.x - origin.x) * t
  val y = origin.y + (target.y - origin.y) * t
  return abs(x) <= COCKPIT_CONSOLE_WIDTH / 2f &&
      y in (COCKPIT_CONSOLE_HEIGHT * .10f)..(COCKPIT_CONSOLE_HEIGHT * .50f)
}
