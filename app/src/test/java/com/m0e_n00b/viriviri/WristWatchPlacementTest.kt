package com.m0e_n00b.viriviri

import com.meta.spatial.core.Pose
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.ControllerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WristWatchPlacementTest {
  private val head = Pose()

  @Test fun bothInputPosesUseSeparateOffsetsBackFromThePointingOrigin() {
    val controller = checkNotNull(WristWatchPlacement.dorsalOffset(ControllerType.CONTROLLER))
    val hand = checkNotNull(WristWatchPlacement.dorsalOffset(ControllerType.HAND))
    assertTrue(controller.z < 0f)
    assertTrue(hand.z < 0f)
    assertNotEquals(controller, hand)
    assertNull(WristWatchPlacement.dorsalOffset(ControllerType.EYES))
  }

  @Test fun panelCenterMovesSevenCentimetersTowardTheHeadEvenOffAxis() {
    val viewer = Vector3(1f, 1.6f, 2f)
    val watch = viewer + Vector3(.24f, -.16f, .48f)
    val center = checkNotNull(WristWatchPlacement.centerTowardViewer(watch, viewer))
    val shift = center - watch
    assertEquals(.07f, shift.length(), .0001f)
    assertEquals(-.03f, shift.x, .0001f)
    assertEquals(.02f, shift.y, .0001f)
    assertEquals(-.06f, shift.z, .0001f)
  }

  @Test fun centerNeverCrossesTheViewerOrBypassesTheNearLimit() {
    val closeWatch = Vector3(0f, 0f, .24f)
    assertTrue(WristWatchPlacement.isInRange(head, closeWatch, false))
    val center = checkNotNull(WristWatchPlacement.centerTowardViewer(closeWatch, head.t))
    assertFalse(WristWatchPlacement.isInRange(head, center, true))
    assertNull(WristWatchPlacement.centerTowardViewer(head.t, head.t))
    assertNull(WristWatchPlacement.centerTowardViewer(Vector3(0f, 0f, .05f), head.t))
    assertNull(WristWatchPlacement.centerTowardViewer(Vector3(Float.NaN, 0f, .40f), head.t))
  }

  @Test fun onlyTheFrontNearFieldIsOperable() {
    assertTrue(WristWatchPlacement.isInRange(head, Vector3(0f, -0.15f, 0.40f), false))
    assertFalse(WristWatchPlacement.isInRange(head, Vector3(0f, 0f, -0.40f), true))
    assertFalse(WristWatchPlacement.isInRange(head, Vector3(0f, 0f, 0.10f), true))
    assertFalse(WristWatchPlacement.isInRange(head, Vector3(0f, 0f, 0.90f), true))
    assertFalse(WristWatchPlacement.isInRange(head, Vector3(Float.NaN, 0f, 0.40f), true))
  }

  @Test fun existingPanelStaysVisibleJustOutsideTheShowThreshold() {
    for (edge in listOf(Vector3(0.40f, 0f, 0.34f), Vector3(0f, 0f, 0.80f))) {
      assertFalse(WristWatchPlacement.isInRange(head, edge, false))
      assertTrue(WristWatchPlacement.isInRange(head, edge, true))
    }
  }
}
