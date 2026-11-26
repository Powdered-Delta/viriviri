package com.m0e_n00b.viriviri

/** Intersects controller segments with the committed planar or curved stage. */
internal object StageRayTargeting {
  /** Minimal 3-component vector, kept local so the math stays free of Spatial types. */
  data class Vec3(val x: Float, val y: Float, val z: Float)

  /**
   * The stage's plane: [centre] plus the stage-local axes expressed in world space, and the rectangle's
   * half extents. Axes do not have to be unit length — they are normalised inside [hits].
   */
  data class Frame(
      val centre: Vec3,
      val normal: Vec3,
      val right: Vec3,
      val up: Vec3,
      val halfWidth: Float,
      val halfHeight: Float,
      val radius: Float? = null,
  )

  fun hits(frame: Frame, origin: Vec3, target: Vec3): Boolean =
      intersection(frame, origin, target) != null

  /** Returns the nearest point on the finite surface and within the controller's reach. */
  fun intersection(frame: Frame, origin: Vec3, target: Vec3): Vec3? {
    val normal = normalized(frame.normal) ?: return null
    val right = normalized(frame.right) ?: return null
    val up = normalized(frame.up) ?: return null
    val start = Vec3(origin.x - frame.centre.x, origin.y - frame.centre.y, origin.z - frame.centre.z)
    val delta = Vec3(target.x - origin.x, target.y - origin.y, target.z - origin.z)
    val x = start.dot(right)
    val y = start.dot(up)
    val z = start.dot(normal)
    val dx = delta.dot(right)
    val dy = delta.dot(up)
    val dz = delta.dot(normal)
    val radius = frame.radius
    val t = if (radius == null) {
      if (kotlin.math.abs(dz) < 1e-6f) return null
      (-z / dz).takeIf {
        it in 0f..1f && kotlin.math.abs(x + dx * it) <= frame.halfWidth &&
            kotlin.math.abs(y + dy * it) <= frame.halfHeight
      }
    } else {
      // The rendered cylinder has its axis one radius toward the viewer from the screen centre.
      val axisZ = z.toDouble() + radius
      val a = dx.toDouble() * dx + dz.toDouble() * dz
      if (a < 1e-12) return null
      val halfB = x.toDouble() * dx + axisZ * dz
      val c = x.toDouble() * x + axisZ * axisZ - radius.toDouble() * radius
      val discriminant = halfB * halfB - a * c
      if (discriminant < 0) return null
      val root = kotlin.math.sqrt(discriminant)
      fun withinArc(solution: Double): Float? {
        if (solution !in 0.0..1.0) return null
        val angle = kotlin.math.atan2(x + dx * solution, axisZ + dz * solution)
        return solution.toFloat().takeIf {
          kotlin.math.abs(angle) * radius <= frame.halfWidth &&
              kotlin.math.abs(y + dy * it) <= frame.halfHeight
        }
      }
      withinArc((-halfB - root) / a) ?: withinArc((-halfB + root) / a)
    } ?: return null
    return Vec3(origin.x + delta.x * t, origin.y + delta.y * t, origin.z + delta.z * t)
  }

  private fun Vec3.dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

  private fun normalized(vector: Vec3): Vec3? {
    val length = kotlin.math.sqrt(vector.x * vector.x + vector.y * vector.y + vector.z * vector.z)
    if (length < 1e-6f) return null
    return Vec3(vector.x / length, vector.y / length, vector.z / length)
  }
}
