package com.m0e_n00b.viriviri

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Reference-counted visible avatar requests reuse thumbnail decoding and bounded cache behavior. */
internal class AvatarImageLoader(
    private val scope: CoroutineScope,
    requestHeaders: () -> Map<String, String> = { emptyMap() },
) {
  private val repository = ThumbnailRepository(maxEntries = 24, requestHeaders = requestHeaders)
  private val downloads = Semaphore(4)
  private class Request(var refs: Int = 1, var job: Job? = null)
  private val requests = mutableMapOf<String, Request>()
  private val mutableStates = MutableStateFlow<Map<String, ThumbnailState>>(emptyMap())
  val states = mutableStates.asStateFlow()

  fun acquire(rawUrl: String?): () -> Unit {
    val url = normalizedThumbnailUrl(rawUrl) ?: return {}
    requests[url]?.let { it.refs++; return { release(url, it) } }
    val existing = repository.state(url)
    if (existing != null && existing != ThumbnailState.Loading) {
      publish(url, existing)
      return {}
    }
    repository.markLoading(url)
    publish(url, ThumbnailState.Loading)
    val request = Request()
    requests[url] = request
    request.job = scope.launch {
      try {
        val bitmap = downloads.withPermit { runInterruptible(Dispatchers.IO) { repository.download(url) } }
        repository.store(url, bitmap)
        publish(url, repository.state(url) ?: ThumbnailState.Failed)
      } finally {
        if (requests[url] === request) {
          repository.abandon(url)
          requests.remove(url)
        }
      }
    }
    return { release(url, request) }
  }

  private fun release(url: String, request: Request) {
    if (requests[url] !== request) return
    if (request.refs > 1) request.refs--
    else { requests.remove(url); request.job?.cancel(); repository.abandon(url) }
  }

  fun retry(rawUrl: String?) {
    val url = normalizedThumbnailUrl(rawUrl) ?: return
    if (repository.state(url) == ThumbnailState.Failed) {
      repository.abandon(url, removeFailure = true)
      publish(url, ThumbnailState.Loading)
    }
  }

  private fun publish(url: String, state: ThumbnailState) {
    mutableStates.value = ((mutableStates.value - url) + (url to state)).entries.toList().takeLast(24).associate { it.toPair() }
  }
}
