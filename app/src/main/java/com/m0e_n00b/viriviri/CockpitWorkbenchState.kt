package com.m0e_n00b.viriviri

import com.m0e_n00b.viriviri.CockpitDockAction.DANMAKU_MODE
import com.m0e_n00b.viriviri.CockpitDockAction.DETAILS
import com.m0e_n00b.viriviri.CockpitDockAction.PLAYBACK
import com.m0e_n00b.viriviri.CockpitDockAction.PLAYLIST
import com.m0e_n00b.viriviri.CockpitDockAction.VIDEO_LIST

/** Owns the grouped workbench preset and its visible Dock selection for this immersive session. */
internal data class CockpitWorkbenchState(
    val visible: Set<CockpitDockAction> = emptySet(),
    val groupOpen: Boolean = false,
    private val remembered: Set<CockpitDockAction> = setOf(PLAYBACK, DETAILS, PLAYLIST),
) {
  fun onPrimaryAction(hasVideo: Boolean): CockpitWorkbenchState {
    if (!hasVideo) {
      val closed = dismiss()
      return if (VIDEO_LIST in visible) closed else closed.copy(visible = setOf(VIDEO_LIST))
    }
    return if (groupOpen) dismiss() else copy(visible = remembered, groupOpen = true)
  }

  fun onDockAction(action: CockpitDockAction, open: Boolean): CockpitWorkbenchState {
    if (action == DANMAKU_MODE || open == (action in visible)) return this
    val next = cockpitDockSelectionAfter(visible, action, open)
    // Keep the last usable group when the user closes its final panel from the Dock.
    return if (next.isEmpty()) dismiss() else copy(visible = next)
  }

  fun onVideoSelected(): CockpitWorkbenchState = onDockAction(VIDEO_LIST, open = false)

  fun dismiss(): CockpitWorkbenchState = copy(
      visible = emptySet(),
      groupOpen = false,
      remembered = if (groupOpen) visible else remembered,
  )
}
