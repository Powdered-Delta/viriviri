package com.m0e_n00b.viriviri

internal object PlaybackVolumeControl {
  val supportedVolumes: List<Float> = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

  fun normalizedForDisplay(volume: Float): Float =
      if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f

  fun label(volume: Float): String = "Vol ${compactLabel(volume)}"

  fun compactLabel(volume: Float): String = "${kotlin.math.round(normalizedForDisplay(volume) * 100).toInt()}%"
}
