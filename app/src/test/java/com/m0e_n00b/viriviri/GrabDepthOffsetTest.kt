package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Test

class GrabDepthOffsetTest {
  private val depthBounds = 1.60f..2.50f

  @Test fun releasingTheStickKeepsItsOffsetWhileTheHandMoves() {
    val offset = nudgeGrabDepthOffset(1.90f, 0f, .20f, depthBounds)
    val released = nudgeGrabDepthOffset(1.95f, offset, 0f, depthBounds)

    assertEquals(.20f, released, .0001f)
    assertEquals(2.15f, 1.95f + released, .0001f)
  }

  @Test fun reversingAtTheFarLimitReachesTheNextDepthImmediately() {
    var offset = 0f
    repeat(30) { offset = nudgeGrabDepthOffset(2.10f, offset, .05f, depthBounds) }
    assertEquals(2.50f, 2.10f + offset, .0001f)

    offset = nudgeGrabDepthOffset(2.10f, offset, -.04f, depthBounds)
    assertEquals(2.46f, 2.10f + offset, .0001f)
  }

  @Test fun movingBackFromTheNearLimitAccountsForHandOvershoot() {
    val offset = nudgeGrabDepthOffset(1.50f, 0f, .04f, depthBounds)

    assertEquals(1.64f, 1.50f + offset, .0001f)
  }
}
