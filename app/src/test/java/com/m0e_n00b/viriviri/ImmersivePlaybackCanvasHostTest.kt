package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.PanelSlot
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvas
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvasEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersivePlaybackCanvasHostTest {
  @Test
  fun initialQuietWatchHidesOnDemandAndTransportSlots() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)

    host.applyInitialState()

    val slots = applied.single()
    assertTrue(PanelSlot.MEDIA_STAGE in slots)
    assertTrue(PanelSlot.SYSTEM_TOOLBAR in slots)
    assertFalse(PanelSlot.TRANSPORT in slots)
    assertFalse(PanelSlot.BROWSE in slots)
    assertFalse(PanelSlot.CONTEXT in slots)
  }

  @Test
  fun repeatedInitialStateDoesNotRepublishUnchangedSlots() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)

    host.applyInitialState()
    host.applyCurrentState()

    assertEquals(1, applied.size)
  }

  @Test
  fun playbackStateChangesKeepTransportVisibleUntilExplicitStageAction() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)

    host.dispatch(PlaybackCanvasEvent.PrimaryStageAction)
    host.dispatch(PlaybackCanvasEvent.PlaybackStateChanged(isActuallyPlaying = true))
    host.dispatch(PlaybackCanvasEvent.PlaybackStateChanged(isActuallyPlaying = false))
    assertEquals(PlaybackCanvas.PLAYBACK, host.state.canvas)
    assertTrue(PanelSlot.TRANSPORT in applied.single())

    host.dispatch(PlaybackCanvasEvent.PrimaryStageAction)
    assertEquals(PlaybackCanvas.QUIET_WATCH, host.state.canvas)
    assertFalse(PanelSlot.TRANSPORT in applied.last())
  }

  @Test
  fun framePauseKeepsQuietCanvasButUpdatesActualPlayback() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)
    host.onPlaybackStateChanged(isActuallyPlaying = true, keepCanvas = false)
    assertTrue(host.state.isActuallyPlaying)

    host.onPlaybackStateChanged(isActuallyPlaying = false, keepCanvas = true)
    host.applyCurrentState()

    assertFalse(host.state.isActuallyPlaying)
    assertEquals(PlaybackCanvas.QUIET_WATCH, host.state.canvas)
    assertFalse(PanelSlot.TRANSPORT in applied.single())

    host.onPlaybackStateChanged(isActuallyPlaying = true, keepCanvas = false)
    host.onPlaybackStateChanged(isActuallyPlaying = false, keepCanvas = false)
    assertEquals(PlaybackCanvas.PLAYBACK, host.state.canvas)
    assertTrue(PanelSlot.TRANSPORT in applied.last())
  }

  @Test
  fun explicitProfileEntryReissuesBrowseWhenItsCanvasIsAlreadyOpen() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)
    host.dispatch(PlaybackCanvasEvent.OpenBrowse)
    host.dispatch(PlaybackCanvasEvent.OpenBrowse)
    assertEquals(1, applied.size)

    host.revealBrowse()

    assertEquals(PlaybackCanvas.BROWSE, host.state.canvas)
    assertEquals(2, applied.size)
    assertTrue(PanelSlot.BROWSE in applied.last())
  }

  @Test
  fun browseAndContextApplyOnlyTheirOwnOnDemandRail() {
    val applied = mutableListOf<Set<PanelSlot>>()
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = applied::add)

    host.dispatch(PlaybackCanvasEvent.OpenBrowse)
    host.dispatch(PlaybackCanvasEvent.OpenContext)

    assertTrue(PanelSlot.BROWSE in applied[0])
    assertFalse(PanelSlot.CONTEXT in applied[0])
    assertTrue(PanelSlot.CONTEXT in applied[1])
    assertFalse(PanelSlot.BROWSE in applied[1])
  }

  @Test
  fun dismissingAnImmersivePageHidesCenterContentEvenWithPlaybackPaused() {
    val workbench = ImmersiveWorkbenchHost(applyModules = {})
    val host = ImmersivePlaybackCanvasHost(applyVisibleSlots = { workbench.applyCanvasSlots(it) })
    host.dispatch(PlaybackCanvasEvent.OpenBrowse)
    assertTrue(WorkbenchModule.CENTER_CONTENT in ImmersiveWorkbenchReducer.modules(workbench.state))

    host.dispatch(PlaybackCanvasEvent.Dismiss)

    assertEquals(PlaybackCanvas.QUIET_WATCH, host.state.canvas)
    assertTrue(ImmersiveWorkbenchReducer.modules(workbench.state).isEmpty())
  }
}
