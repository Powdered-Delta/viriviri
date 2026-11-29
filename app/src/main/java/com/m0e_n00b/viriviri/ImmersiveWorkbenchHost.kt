package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.PanelSlot

/** Adapts legacy canvas slots to the single product-level Workbench state. */
internal class ImmersiveWorkbenchHost(
    private val applyModules: (Set<WorkbenchModule>) -> Unit,
    private val trace: (String) -> Unit = {},
) {
  var state: ImmersiveWorkbenchState = ImmersiveWorkbenchState()
    private set
  private var hasAppliedState = false

  fun dispatch(event: WorkbenchEvent, forceApply: Boolean = false) {
    val previousState = state
    state = ImmersiveWorkbenchReducer.reduce(previousState, event)
    // Center content can change without changing the module set (blank Workbench vs. Browse).
    if (!forceApply && hasAppliedState && state == previousState) {
      trace("dispatch event=$event state=$state unchanged")
      return
    }
    hasAppliedState = true
    val modules = ImmersiveWorkbenchReducer.modules(state)
    trace("dispatch event=$event previous=$previousState state=$state modules=$modules")
    applyModules(modules)
  }

  fun applyCanvasSlots(visibleSlots: Set<PanelSlot>, forceApply: Boolean = false) {
    trace("applyCanvasSlots slots=$visibleSlots stateBefore=$state")
    dispatch(
        when {
          PanelSlot.BROWSE in visibleSlots -> WorkbenchEvent.OpenBrowse
          PanelSlot.CONTEXT in visibleSlots -> WorkbenchEvent.OpenVideoContext
          PanelSlot.TRANSPORT in visibleSlots -> WorkbenchEvent.RevealTransport
          else -> WorkbenchEvent.Dismiss
        },
        forceApply = forceApply,
    )
  }
}
