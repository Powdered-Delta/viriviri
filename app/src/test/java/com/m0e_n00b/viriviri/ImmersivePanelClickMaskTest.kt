package com.m0e_n00b.viriviri

import com.meta.spatial.runtime.ButtonBits
import org.junit.Assert.assertEquals
import org.junit.Test

class ImmersivePanelClickMaskTest {
  @Test fun handPinchRemainsClickForRawSqueezeAndSdkTrigger() {
    for (cockpit in listOf(false, true)) {
      val mask = immersivePanelClickMask(ButtonBits.ButtonTriggerR, isHand = true, isCockpit = cockpit)
      assertEquals(ButtonBits.ButtonTriggerL, mask and ButtonBits.ButtonTriggerL)
      assertEquals(ButtonBits.ButtonSqueezeL, mask and ButtonBits.ButtonSqueezeL)
      assertEquals(ButtonBits.ButtonSqueezeR, mask and ButtonBits.ButtonSqueezeR)
      assertEquals(0, immersivePanelClickMask(0, isHand = true, isCockpit = cockpit))
    }
  }

  @Test fun physicalGripDoesNotBecomeClickAndCockpitKeepsOwnAButton() {
    val nativeMask = ButtonBits.ButtonA or ButtonBits.ButtonTriggerR
    assertEquals(nativeMask, immersivePanelClickMask(nativeMask, isHand = false, isCockpit = false))
    assertEquals(ButtonBits.ButtonTriggerR, immersivePanelClickMask(nativeMask, isHand = false, isCockpit = true))
  }
}
