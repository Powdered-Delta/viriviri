package com.m0e_n00b.viriviri

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class PlaybackResolutionOutcomeTest {
  @Test
  fun timeoutMapsToStableRetryableMessage() {
    val error =
        runCatching {
          runBlocking {
            withTimeout(1L) { delay(1_000L) }
          }
        }.exceptionOrNull()!!
    assertEquals(R.string.playback_source_timeout.toString(), playbackResolutionError(error, Int::toString))
  }

  @Test
  fun serverMessagePassesThroughAndLocalDiagnosticUsesTheLocalizedFallback() {
    val platformMessage = "平台暂不可用"
    val platformError = PlaybackProviderException(platformMessage, platformMessage = platformMessage)
    assertEquals(platformMessage, playbackResolutionError(platformError, Int::toString))
    val diagnostic = IllegalStateException("synthetic parser failure")
    assertEquals(R.string.playback_source_failed.toString(), playbackResolutionError(diagnostic, Int::toString))
  }

  @Test
  fun blockingOperationDoesNotHoldTheDeadlineOpenOrPublishItsLateResult() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val exited = CountDownLatch(1)
    var applied = false
    try {
      val call = async(Dispatchers.Default) {
        runCatching {
          awaitPlatformOperation(scope, timeoutMs = 250L) {
            started.countDown()
            awaitIgnoringInterrupts(release)
            exited.countDown()
            "late description"
          }.also { applied = true }
        }
      }
      assertTrue(started.await(2, TimeUnit.SECONDS))
      val result = withTimeout(2_000L) { call.await() }
      assertEquals(R.string.playback_source_timeout.toString(), playbackResolutionError(result.exceptionOrNull()!!, Int::toString))
      assertFalse(applied)
      assertEquals("The blocked worker is still alive when its UI caller settles", 1L, exited.count)
    } finally {
      release.countDown()
      assertTrue(exited.await(2, TimeUnit.SECONDS))
      scope.cancel()
    }
    assertFalse(applied)
  }

  @Test
  fun cancellingAnOldSelectionReturnsWithoutJoiningAnUninterruptibleProvider() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val started = CountDownLatch(1)
    val release = CountDownLatch(1)
    val exited = CountDownLatch(1)
    var applied = false
    try {
      val call = async(Dispatchers.Default) {
        awaitPlatformOperation(scope, timeoutMs = 30_000L) {
          started.countDown()
          awaitIgnoringInterrupts(release)
          exited.countDown()
          "old description"
        }.also { applied = true }
      }
      assertTrue(started.await(2, TimeUnit.SECONDS))
      call.cancel()
      withTimeout(2_000L) { call.join() }
      assertTrue(call.isCancelled)
      assertFalse(applied)
      assertEquals(1L, exited.count)
    } finally {
      release.countDown()
      assertTrue(exited.await(2, TimeUnit.SECONDS))
      scope.cancel()
    }
    assertFalse(applied)
  }

  @Test
  fun successfulAndFailedOperationsRetainTheirValuesAndErrorSemantics() = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    try {
      val expected = Any()
      assertSame(expected, awaitPlatformOperation(scope, 2_000L) { expected })
      val failure = IllegalStateException("synthetic parser failure")
      val actual = runCatching {
        awaitPlatformOperation<Any>(scope, 2_000L) { throw failure }
      }.exceptionOrNull()!!
      // Coroutine stack-trace recovery may copy exceptions crossing await; reference identity is
      // not part of the platform contract, but the failure type and readable message must survive.
      assertEquals(failure.javaClass, actual.javaClass)
      assertEquals(failure.message, actual.message)
      assertEquals(R.string.playback_source_failed.toString(), playbackResolutionError(actual, Int::toString))
    } finally {
      scope.cancel()
    }
  }

  @Test
  fun pendingOrFailedNewMediaCannotBorrowThePreviouslyAppliedClock() {
    val old = card("old")
    val next = card("next")
    val applied = ViriViriUiState(selected = old, playbackGeneration = 1,
        appliedPlaybackIdentity = old.identity, appliedPlaybackGeneration = 1)
    assertEquals(ContentPlaybackRequest(old.identity, 1), applied.appliedDanmakuRequest())
    val pending = applied.copy(selected = next, playbackGeneration = 2, isResolvingPlayback = true)
    assertNull(pending.appliedDanmakuRequest())
    val failed = pending.copy(isResolvingPlayback = false, error = "source failed")
    assertNull(failed.appliedDanmakuRequest())
    val committed = pending.copy(isResolvingPlayback = false, appliedPlaybackIdentity = next.identity,
        appliedPlaybackGeneration = 2)
    assertEquals(ContentPlaybackRequest(next.identity, 2), committed.appliedDanmakuRequest())
  }

  @Test
  fun sameMediaRetryQualityPartAndPlatformChangesRequireTheirOwnCommit() {
    val item = card("same")
    val applied = ViriViriUiState(selected = item, playbackGeneration = 3,
        appliedPlaybackIdentity = item.identity, appliedPlaybackGeneration = 3)
    assertNull(applied.copy(playbackGeneration = 4).appliedDanmakuRequest())
    assertNull(applied.copy(selected = item.copy(partId = "cool")).appliedDanmakuRequest())
    assertNull(applied.copy(selected = item.copy(platformId = "other")).appliedDanmakuRequest())
    assertNull(applied.copy(selected = null).appliedDanmakuRequest())
    assertNull(applied.copy(appliedPlaybackGeneration = 0).appliedDanmakuRequest())
    val retry = applied.copy(playbackGeneration = 4, appliedPlaybackGeneration = 4)
    assertEquals(ContentPlaybackRequest(item.identity, 4), retry.appliedDanmakuRequest())
  }

  private fun awaitIgnoringInterrupts(latch: CountDownLatch) {
    while (latch.count > 0L) {
      try { latch.await() } catch (_: InterruptedException) { /* Deliberately non-cooperative fixture. */ }
    }
  }

  private fun card(id: String) = Recommendation(id, id, "creator", null, null, null, null,
      "asset:///sample.mp4", platformId = "fake", partId = "warm")
}
