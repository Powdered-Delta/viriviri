package com.m0e_n00b.viriviri

internal object PlaybackSpeedControl {
  val supportedSpeeds: List<Float> = listOf(0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f)

  fun parse(speed: Float): Float? =
      speed.takeIf { it.isFinite() && it in 0.25f..4f }?.let { kotlin.math.round(it * 100f) / 100f }

  fun normalizedForDisplay(speed: Float): Float = parse(speed) ?: 1f

  fun label(speed: Float): String {
    val normalized = normalizedForDisplay(speed)
    return if (normalized == normalized.toInt().toFloat()) "${normalized.toInt()}x" else "${normalized}x"
  }
}
