package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.CinemaTheme
import com.m0e_n00b.spatialworkbench.core.PanelSlot
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvasEvent
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvasReducer
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvasState
import com.m0e_n00b.spatialworkbench.core.SpatialTheme

/** App adapter from semantic canvas events to existing Spatial panel-slot visibility requests. */
internal class ImmersivePlaybackCanvasHost(
    private val theme: SpatialTheme = CinemaTheme.create(),
    private val applyVisibleSlots: (Set<PanelSlot>) -> Unit,
) {
  var state: PlaybackCanvasState = PlaybackCanvasState()
    private set
  private var appliedVisibleSlots: Set<PanelSlot>? = null

  fun dispatch(event: PlaybackCanvasEvent) {
    state = PlaybackCanvasReducer.reduce(state, event)
    applyCurrentVisibleSlots()
  }

  fun onPlaybackStateChanged(isActuallyPlaying: Boolean, keepCanvas: Boolean) {
    // Frame mode pauses playback, but the pause must not implicitly reopen the Workbench.
    if (keepCanvas) state = state.copy(isActuallyPlaying = isActuallyPlaying)
    else dispatch(PlaybackCanvasEvent.PlaybackStateChanged(isActuallyPlaying))
  }

  /** An explicit navigation request also restores a browse panel closed outside this reducer. */
  fun revealBrowse() {
    state = PlaybackCanvasReducer.reduce(state, PlaybackCanvasEvent.OpenBrowse)
    applyCurrentVisibleSlots(forceApply = true)
  }

  fun applyInitialState() = applyCurrentVisibleSlots()

  fun applyCurrentState() = applyCurrentVisibleSlots()

  private fun applyCurrentVisibleSlots(forceApply: Boolean = false) {
    val visibleSlots = PlaybackCanvasReducer.visibleSlots(state, theme)
    if (!forceApply && visibleSlots == appliedVisibleSlots) return
    appliedVisibleSlots = visibleSlots
    applyVisibleSlots(visibleSlots)
  }
}
