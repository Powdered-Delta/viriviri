package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WristQuickControlAccessTest {
  private val host = Any()
  private val showing = WristQuickControlAccess().attach(host).withInputSource(host, 1L)
  private val holdMs = WRIST_UNLOCK_HOLD_MS.toLong()

  @Test fun aNewWristStartsLockedAndOnlyACompletedHoldUnlocksIt() {
    assertFalse(showing.canRunAction(host, showing.epoch))
    assertEquals(showing, showing.unlockAfterRelease(host, showing.epoch, holdMs - 1))
    val unlocked = showing.unlockAfterRelease(host, showing.epoch, holdMs)
    assertFalse(unlocked.canRunAction(host, showing.epoch))
    assertTrue(unlocked.canRunAction(host, unlocked.epoch))
  }

  @Test fun leavingRangeOnlyHidesTheUnlockedPanel() {
    val unlocked = showing.unlockAfterRelease(host, showing.epoch, holdMs)
    val hidden = unlocked.withInputSource(host, null)
    assertTrue(hidden.unlocked)
    assertFalse(hidden.canRunAction(host, hidden.epoch))
    val returned = hidden.withInputSource(host, 1L)
    assertTrue(returned.canRunAction(host, returned.epoch))
    assertFalse(returned.canRunAction(host, unlocked.epoch))
  }

  @Test fun aHoldCannotCompleteAfterLeavingRangeOrSwitchingTrackingSource() {
    val returned = showing.withInputSource(host, null).withInputSource(host, 1L)
    val switched = showing.withInputSource(host, 2L)
    for (access in listOf(returned, switched)) {
      assertEquals(access, access.unlockAfterRelease(host, showing.epoch, holdMs))
      assertFalse(access.unlocked)
    }
  }

  @Test fun repeatedPoseUpdatesKeepTheSamePressEpoch() {
    assertEquals(showing, showing.withInputSource(host, 1L))
  }

  @Test fun manualLockRejectsOldActionsAndSurvivesLeavingRange() {
    val unlocked = showing.unlockAfterRelease(host, showing.epoch, holdMs)
    val locked = unlocked.lock(host, unlocked.epoch)
    assertNotEquals(unlocked.epoch, locked.epoch)
    val returned = locked.withInputSource(host, null).withInputSource(host, 1L)
    assertFalse(returned.canRunAction(host, unlocked.epoch))
    assertFalse(returned.canRunAction(host, returned.epoch))
  }

  @Test fun aRecreatedImmersiveHostKeepsTheLockChoiceButNotOldInput() {
    val unlocked = showing.unlockAfterRelease(host, showing.epoch, holdMs)
    val detached = unlocked.detach(host)
    assertTrue(detached.unlocked)
    assertFalse(detached.canRunAction(host, detached.epoch))

    val newHost = Any()
    val returned = detached.attach(newHost).withInputSource(newHost, 1L)
    assertTrue(returned.canRunAction(newHost, returned.epoch))
    assertFalse(returned.canRunAction(newHost, unlocked.epoch))
    assertFalse(returned.canRunAction(host, returned.epoch))
    assertEquals(returned, returned.withInputSource(host, null))
    assertEquals(returned, returned.detach(host))
  }
}
