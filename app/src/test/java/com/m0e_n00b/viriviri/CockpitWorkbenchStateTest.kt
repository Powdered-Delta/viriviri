package com.m0e_n00b.viriviri

import com.m0e_n00b.viriviri.CockpitDockAction.COMMENTS
import com.m0e_n00b.viriviri.CockpitDockAction.DETAILS
import com.m0e_n00b.viriviri.CockpitDockAction.PLAYBACK
import com.m0e_n00b.viriviri.CockpitDockAction.PLAYLIST
import com.m0e_n00b.viriviri.CockpitDockAction.VIDEO_LIST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CockpitWorkbenchStateTest {
  @Test fun primaryTogglesDefaultGroupAndRestoresDockEdits() {
    val opened = CockpitWorkbenchState().onPrimaryAction(hasVideo = true)
    assertTrue(opened.groupOpen)
    assertEquals(setOf(PLAYBACK, DETAILS, PLAYLIST), opened.visible)

    val edited = opened.onDockAction(DETAILS, open = false).onDockAction(COMMENTS, open = true)
    assertEquals(setOf(PLAYBACK, COMMENTS), edited.visible)

    val closed = edited.onPrimaryAction(hasVideo = true)
    assertFalse(closed.groupOpen)
    assertTrue(closed.visible.isEmpty())
    val restored = closed.onPrimaryAction(hasVideo = true)
    assertTrue(restored.groupOpen)
    assertEquals(edited.visible, restored.visible)
  }

  @Test fun aStandaloneDockActionDoesNotReplaceThePreviousGroup() {
    val group = CockpitWorkbenchState().onPrimaryAction(hasVideo = true)
        .onDockAction(PLAYBACK, open = false)
    val standalone = group.dismiss().onDockAction(COMMENTS, open = true)
    assertFalse(standalone.groupOpen)
    assertEquals(setOf(COMMENTS), standalone.visible)
    assertEquals(group.visible, standalone.onPrimaryAction(hasVideo = true).visible)
  }

  @Test fun noVideoOpensOnlyBrowseAndSelectingClosesIt() {
    val group = CockpitWorkbenchState().onPrimaryAction(hasVideo = true)
        .onDockAction(PLAYLIST, open = false)
    val browse = group.dismiss().onPrimaryAction(hasVideo = false)
    assertFalse(browse.groupOpen)
    assertEquals(setOf(VIDEO_LIST), browse.visible)
    assertTrue(browse.onPrimaryAction(hasVideo = false).visible.isEmpty())

    val selected = browse.onVideoSelected()
    assertTrue(selected.visible.isEmpty())
    assertEquals(group.visible, selected.onPrimaryAction(hasVideo = true).visible)
  }

  @Test fun selectingFromAnOpenGroupClosesOnlyBrowse() {
    val opened = CockpitWorkbenchState().onPrimaryAction(hasVideo = true)
    val browsing = opened.onDockAction(VIDEO_LIST, open = true)
    val selected = browsing.onVideoSelected()
    assertTrue(selected.groupOpen)
    assertEquals(opened.visible, selected.visible)
  }

  @Test fun closingTheFinalPanelLeavesItsGroupReadyForTheNextPrimaryAction() {
    val playbackOnly = CockpitWorkbenchState().onPrimaryAction(hasVideo = true)
        .onDockAction(DETAILS, open = false).onDockAction(PLAYLIST, open = false)
    val closed = playbackOnly.onDockAction(PLAYBACK, open = false)
    assertFalse(closed.groupOpen)
    assertTrue(closed.visible.isEmpty())
    assertEquals(playbackOnly.visible, closed.onPrimaryAction(hasVideo = true).visible)
  }
}
