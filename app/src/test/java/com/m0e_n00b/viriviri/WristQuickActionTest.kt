package com.m0e_n00b.viriviri

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WristQuickActionTest {
  @Test fun virtualSceneWithDanmakuOffersAllActions() {
    assertTrue(WristQuickAction.entries.all { it.isAvailable(passthrough = false, supportsDanmaku = true) })
  }

  @Test fun passthroughDisablesOnlyVirtualLights() {
    assertFalse(WristQuickAction.LIGHTS.isAvailable(passthrough = true, supportsDanmaku = true))
    assertTrue(WristQuickAction.DANMAKU.isAvailable(passthrough = true, supportsDanmaku = true))
    assertTrue(WristQuickAction.RESET_STAGE.isAvailable(passthrough = true, supportsDanmaku = true))
  }

  @Test fun platformWithoutDanmakuKeepsSceneControls() {
    assertFalse(WristQuickAction.DANMAKU.isAvailable(passthrough = false, supportsDanmaku = false))
    assertTrue(WristQuickAction.LIGHTS.isAvailable(passthrough = false, supportsDanmaku = false))
    assertTrue(WristQuickAction.RESET_STAGE.isAvailable(passthrough = false, supportsDanmaku = false))
  }
}
