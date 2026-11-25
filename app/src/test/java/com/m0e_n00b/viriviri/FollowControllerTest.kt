package com.m0e_n00b.viriviri

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowControllerTest {
  private val key = FollowKey(target = 9, actor = 4, revision = 1)
  private val auth = EngagementSession(key.actor, key.revision, BilibiliCookies()) { true }

  @Test fun transientFailureRetriesTheReadOnce() = runBlocking {
    var reads = 0
    val controller = FollowController(this, { auth }, readRelation = { _, _ ->
      if (++reads == 1) throw EngagementFailure("网络失败", retryableRead = true)
      2
    })
    val release = controller.acquire(key)
    try {
      val relation = withTimeout(3_000L) { controller.states.first { it[key]?.attribute == 2 } }
      assertTrue(relation.getValue(key).following)
      assertEquals(2, reads)
    } finally {
      release()
    }
  }

  @Test fun nonTransientFailureCanBeRetriedManuallyWithoutDuplicateRequests() = runBlocking {
    var reads = 0
    val controller = FollowController(this, { auth }, readRelation = { _, _ ->
      if (++reads == 1) throw EngagementFailure("读取受限")
      0
    })
    val release = controller.acquire(key)
    try {
      val failed = withTimeout(3_000L) { controller.states.first { it[key]?.error != null } }
      assertTrue(failed.getValue(key).needsRead)
      assertEquals(1, reads)
      assertTrue(controller.retryRead(key))
      assertTrue(controller.retryRead(key))
      withTimeout(3_000L) { controller.states.first { it[key]?.attribute == 0 } }
      assertEquals(2, reads)
    } finally {
      release()
    }
  }
}
