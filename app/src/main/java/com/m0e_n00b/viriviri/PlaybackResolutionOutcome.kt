package com.m0e_n00b.viriviri

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout

internal const val PLAYBACK_RESOLUTION_TIMEOUT_MS = 45_000L

/**
 * The worker belongs to the app lifetime, not to the timed await. Cancellation interrupts cooperative
 * blocking code; an uninterruptible provider may finish later, but it cannot hold the caller's UI
 * deadline open or publish its discarded result. No player or Android resource is created here.
 */
internal suspend fun <T> awaitPlatformOperation(
    workerScope: CoroutineScope,
    timeoutMs: Long = PLAYBACK_RESOLUTION_TIMEOUT_MS,
    operation: () -> T,
): T {
  val worker = workerScope.async(Dispatchers.IO) { runInterruptible { operation() } }
  return try {
    withTimeout(timeoutMs) { worker.await() }
  } finally {
    worker.cancel()
  }
}

/** Latest playback intent is not proof that the unique player's source has been replaced. */
internal fun ViriViriUiState.appliedDanmakuRequest(): ContentPlaybackRequest? {
  val identity = selected?.identity ?: return null
  if (isResolvingPlayback || appliedPlaybackIdentity != identity ||
      appliedPlaybackGeneration <= 0L || appliedPlaybackGeneration != playbackGeneration) return null
  return ContentPlaybackRequest(identity, appliedPlaybackGeneration)
}

internal fun playbackResolutionError(error: Throwable, text: (Int) -> String): String =
    if (error is kotlinx.coroutines.TimeoutCancellationException) {
      text(R.string.playback_source_timeout)
    } else {
      (error as? PlaybackProviderException)?.platformMessage ?: text(R.string.playback_source_failed)
    }
