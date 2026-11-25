package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHostLifetimeTest {
  private val immersive = Any()
  private val panel = Any()
  private val lifetime = PlaybackHostLifetime<Any>()

  @Test fun backgroundPausesUntilTheSameHostReturns() {
    assertEquals(PlaybackHostEffect.SHOW, lifetime.show(immersive, PlaybackHostMode.IMMERSIVE))
    assertEquals(PlaybackHostEffect.PAUSE, lifetime.hide(immersive))
    assertFalse(lifetime.exiting)
    assertEquals(PlaybackHostEffect.SHOW, lifetime.show(immersive, PlaybackHostMode.IMMERSIVE))
  }

  @Test fun terminalExitIsIdempotentAndCannotRestartPlayback() {
    lifetime.show(immersive, PlaybackHostMode.IMMERSIVE)
    assertEquals(PlaybackHostEffect.EXIT, lifetime.terminate(immersive))
    assertEquals(PlaybackHostEffect.NONE, lifetime.terminate(immersive))
    assertEquals(PlaybackHostEffect.NONE, lifetime.show(panel, PlaybackHostMode.PANEL))
  }

  @Test fun bothHandoffDirectionsSurviveTheSourceFinishingBeforeOrAfterDestinationResumes() {
    lifetime.show(immersive, PlaybackHostMode.IMMERSIVE)
    assertTrue(lifetime.beginHandoff(immersive, PlaybackHostMode.PANEL))
    assertEquals(PlaybackHostEffect.NONE, lifetime.hide(immersive))
    assertEquals(PlaybackHostEffect.NONE, lifetime.terminate(immersive))
    assertEquals(PlaybackHostEffect.SHOW, lifetime.show(panel, PlaybackHostMode.PANEL))

    assertTrue(lifetime.beginHandoff(panel, PlaybackHostMode.IMMERSIVE))
    assertEquals(PlaybackHostEffect.SHOW, lifetime.show(immersive, PlaybackHostMode.IMMERSIVE))
    assertEquals(PlaybackHostEffect.NONE, lifetime.terminate(panel))
    assertEquals(PlaybackHostEffect.EXIT, lifetime.terminate(immersive))
  }

  @Test fun missingDestinationDoesNotLeaveAnUnownedPlayerAudible() {
    lifetime.show(immersive, PlaybackHostMode.IMMERSIVE)
    lifetime.beginHandoff(immersive, PlaybackHostMode.PANEL)
    lifetime.hide(immersive)
    assertEquals(PlaybackHostEffect.PAUSE, lifetime.expireHandoff())
    assertFalse(lifetime.handoffPending)

    lifetime.show(immersive, PlaybackHostMode.IMMERSIVE)
    lifetime.beginHandoff(immersive, PlaybackHostMode.PANEL)
    lifetime.terminate(immersive)
    assertEquals(PlaybackHostEffect.EXIT, lifetime.expireHandoff())
  }
}
