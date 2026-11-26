package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersiveEnvironmentTest {
  @Test fun bothSavedEnvironmentIdsRestoreWhenAvailable() {
    assertEquals("media-room", ImmersiveEnvironment.MEDIA_ROOM.id)
    assertEquals("cockpit", ImmersiveEnvironment.COCKPIT.id)
    for (environment in ImmersiveEnvironment.entries) {
      assertEquals(environment, ImmersiveEnvironment.restore(environment.id, cockpitAvailable = true))
    }
  }

  @Test fun missingOrRetiredEnvironmentIdFallsBackToTheMediaRoom() {
    for (stored in listOf(null, "", "retired-scene")) {
      assertEquals(ImmersiveEnvironment.MEDIA_ROOM, ImmersiveEnvironment.restore(stored, cockpitAvailable = true))
    }
  }

  @Test fun storedCockpitIsUsedOnlyWhenItsEnvironmentIsAvailable() {
    val id = ImmersiveEnvironment.COCKPIT.id
    assertEquals(ImmersiveEnvironment.MEDIA_ROOM, ImmersiveEnvironment.restore(id, cockpitAvailable = false))
    assertEquals(ImmersiveEnvironment.COCKPIT, ImmersiveEnvironment.restore(id, cockpitAvailable = true))
  }
}
