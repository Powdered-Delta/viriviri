package com.m0e_n00b.viriviri

/** App keyboard proportions, inspired by near-touch IMEs; distances are horizontal meters. */
internal object InputPanelDistanceProfile {
  const val OPENING_DISTANCE = 0.42f
  const val MAXIMUM_DRAG_DISTANCE = 0.75f
  const val BELOW_HEAD = 0.25f
  const val MAXIMUM_RETAINED_HEIGHT_DEVIATION = 0.40f
  const val NEAR_WIDTH = 0.44f
  const val FAR_WIDTH = 0.68f

  data class Geometry(val sdkPitchDegrees: Float, val scale: Float)

  fun at(horizontalDistance: Float): Geometry {
    val distance = horizontalDistance.coerceIn(0f, MAXIMUM_DRAG_DISTANCE)
    val lift = smoothStep(0.24f, 0.36f, distance)
    val far = smoothStep(0.50f, MAXIMUM_DRAG_DISTANCE, distance)
    // Elevation is measured from horizontal. SDK panels start vertical at pitch zero.
    val elevation = 70f * lift + 20f * far
    return Geometry(90f - elevation, 1f + (FAR_WIDTH / NEAR_WIDTH - 1f) * far)
  }

  private fun smoothStep(start: Float, end: Float, value: Float): Float {
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
  }
}
