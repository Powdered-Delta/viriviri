package com.m0e_n00b.viriviri

import kotlin.math.abs

/** Process-memory placement only. Never put this state in preferences or SavedState. */
internal class InputPanelPlacementSession {
  private var owner: Any? = null
  private var manualHeight: Float? = null
  private var openingGeneration = 0L

  @Synchronized fun requestReopen() { openingGeneration++ }
  @Synchronized fun openingGeneration(): Long = openingGeneration

  @Synchronized fun claim(host: Any) { owner = host }
  @Synchronized fun owns(host: Any): Boolean = owner === host
  @Synchronized fun release(host: Any) { if (owner === host) owner = null }

  @Synchronized fun retainHeight(host: Any, height: Float) {
    if (owner === host) manualHeight = height.takeIf { it.isFinite() && it > 0f }
  }

  @Synchronized fun openingHeight(host: Any, defaultHeight: Float): Float {
    if (owner !== host) return defaultHeight
    val accepted = manualHeight?.takeIf {
      abs(it - defaultHeight) <= InputPanelDistanceProfile.MAXIMUM_RETAINED_HEIGHT_DEVIATION
    }
    manualHeight = accepted
    return accepted ?: defaultHeight
  }

  @Synchronized fun reset(host: Any) { if (owner === host) manualHeight = null }

}
