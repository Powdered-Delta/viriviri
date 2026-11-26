package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuStreamSourceTest {
  private val measure: (DanmakuEvent, Float) -> DanmakuRenderMetrics = { event, scale ->
    DanmakuRenderMetrics(event.text.length * 16f * scale, scale, -1, 4f * scale)
  }

  private fun dataSource(
      durationMs: Long = 10_000L,
      load: (Long, Long) -> List<DanmakuEvent> = { _, _ -> emptyList() },
  ): DanmakuDataSource = object : DanmakuDataSource {
    override val windowDurationMs = durationMs
    override fun loadWindow(startMs: Long, endExclusiveMs: Long) = load(startMs, endExclusiveMs)
  }

  private fun stream(
      source: DanmakuDataSource = EmptyDanmakuDataSource,
      executor: Executor = Executor { it.run() },
      clock: () -> Long = { 0L },
  ) = DanmakuStreamSource(source = source, measure = measure, executor = executor, monotonicTimeMs = clock)

  private fun event(id: String, startMs: Long, text: String = id) = DanmakuEvent(id, startMs, text)

  private class QueuedExecutor : Executor {
    private val tasks = ConcurrentLinkedQueue<Runnable>()
    val pendingCount: Int get() = tasks.size
    override fun execute(command: Runnable) { tasks.add(command) }
    fun runNext() { checkNotNull(tasks.poll()).run() }
  }

  @Test
  fun tenSecondSourceIsLazyAndPrefetchesOnlyNearItsBoundary() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val stream = stream(dataSource { start, end -> requests += start to end; emptyList() })
    assertTrue(requests.isEmpty())

    stream.ensureWindowLoaded(0L)
    stream.ensureWindowLoaded(7_999L)
    assertEquals(listOf(0L to 10_000L), requests)
    stream.ensureWindowLoaded(8_000L)
    stream.ensureWindowLoaded(9_999L)
    stream.ensureWindowLoaded(10_000L)
    stream.ensureSegmentLoaded(10_000L)

    assertEquals(listOf(0L to 10_000L, 10_000L to 20_000L), requests)
    assertTrue(stream.debugSummary().contains("windows 2"))
    assertTrue(stream.debugSummary().contains("failed 0"))
  }

  @Test
  fun seekRequestsTargetWindowWithoutWalkingAllEarlierWindows() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val stream = stream(dataSource { start, end -> requests += start to end; emptyList() })

    stream.ensureWindowLoaded(0L)
    stream.ensureWindowLoaded(42_000L)
    stream.ensureWindowLoaded(11_000L)
    stream.ensureWindowLoaded(42_000L)

    assertEquals(listOf(0L to 10_000L, 40_000L to 50_000L, 10_000L to 20_000L), requests)
  }

  @Test
  fun durationMustBeWithinBucketResolutionAndOneHour() {
    for (duration in listOf(Long.MIN_VALUE, -1L, 0L, 1L, 99L, 3_600_001L, Long.MAX_VALUE)) {
      val result = runCatching { stream(dataSource(duration)) }
      assertTrue("duration=$duration must be rejected", result.exceptionOrNull() is IllegalArgumentException)
    }
    assertEquals(100L, stream(dataSource(100L)).windowDurationMs)
    assertEquals(3_600_000L, stream(dataSource(3_600_000L)).windowDurationMs)
  }

  @Test
  fun negativeAndExtremePositionsNeverProduceInvalidWindowBounds() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val stream = stream(dataSource { start, end -> requests += start to end; emptyList() })

    stream.ensureWindowLoaded(Long.MIN_VALUE)
    stream.ensureWindowLoaded(-1L)
    stream.ensureWindowLoaded(Long.MAX_VALUE)
    val lastFullStart = (Long.MAX_VALUE / 10_000L - 1L) * 10_000L
    stream.ensureWindowLoaded(lastFullStart)

    assertEquals(listOf(0L to 10_000L, lastFullStart to lastFullStart + 10_000L), requests)
    assertTrue(requests.all { (start, end) -> start >= 0L && end > start && end - start == 10_000L })
    assertTrue(runCatching { stream.ensureWindowsLoaded(0L, Long.MAX_VALUE) }
        .exceptionOrNull() is IllegalArgumentException)
  }

  @Test
  fun halfOpenWindowsFilterBeforeDeduplicatingStableEventIds() {
    val stream = stream(dataSource { start, _ ->
      if (start == 0L) listOf(
          event("negative", -1L), event("edge", 10_000L),
          event("same", 20L, "first"), event("same", 30L, "duplicate"), event("before", 9_999L),
      ) else listOf(
          event("same", 10_001L, "duplicate across windows"), event("edge", 10_000L),
          event("beyond", 20_000L), event("negative", -1L),
      )
    })

    stream.ensureWindowLoaded(0L)
    stream.ensureWindowLoaded(10_000L)

    assertEquals(listOf(event("same", 20L, "first")), stream.eventsInBucket(0L))
    assertEquals(listOf("before"), stream.eventsInBucket(99L).map { it.id })
    assertEquals(listOf("edge"), stream.eventsInBucket(100L).map { it.id })
    assertTrue(stream.eventsInBucket(-1L).isEmpty())
    assertTrue(stream.eventsInBucket(200L).isEmpty())
    assertTrue(stream.debugSummary().contains("danmaku 3"))
  }

  @Test
  fun defaultEmptySourceLoadsSuccessfullyWithoutMeasuring() {
    val stream = DanmakuStreamSource(
        executor = Executor { it.run() },
        measure = { _, _ -> error("Empty sources must not require Android measurement") },
    )
    repeat(50) { stream.ensureWindowLoaded(0L) }
    stream.ensureWindowLoaded(10_000L)

    assertEquals(10_000L, EmptyDanmakuDataSource.windowDurationMs)
    assertTrue(stream.eventsInBucket(0L).isEmpty())
    assertTrue(stream.eventsInBucket(100L).isEmpty())
    assertTrue(stream.debugSummary().contains("windows 2"))
    assertTrue(stream.debugSummary().contains("failed 0"))
  }

  @Test
  fun failedWindowWaitsForBackoffButResetCanRecoverImmediately() {
    var calls = 0
    val stream = stream(dataSource { _, _ ->
      calls++
      if (calls == 1) throw IOException("fixture failure")
      listOf(event("recovered", 0L))
    })

    repeat(100) { stream.ensureWindowLoaded(it.toLong()) }
    assertEquals(1, calls)
    assertTrue(stream.eventsInBucket(0L).isEmpty())
    assertTrue(stream.debugSummary().contains("failed 1"))
    assertTrue(stream.debugSummary().contains("retryable 1"))
    assertTrue(stream.debugSummary().contains("windows 0"))

    stream.reset()
    stream.ensureWindowLoaded(0L)
    assertEquals(2, calls)
    assertEquals(listOf("recovered"), stream.eventsInBucket(0L).map { it.id })
    assertTrue(stream.debugSummary().contains("failed 0"))
  }

  @Test
  fun retriesWaitOneThenTwoSecondsAndStopAfterThreeAttempts() {
    var nowMs = 500L
    var calls = 0
    val stream = stream(dataSource { _, _ -> calls++; throw IOException("fixture failure") }, clock = { nowMs })
    stream.ensureWindowLoaded(0L)
    repeat(100) { stream.ensureWindowLoaded(0L) }
    nowMs = 1_499L
    stream.ensureWindowLoaded(0L)
    assertEquals(1, calls)

    nowMs = 1_500L
    stream.ensureWindowLoaded(0L)
    repeat(100) { stream.ensureWindowLoaded(0L) }
    nowMs = 3_499L
    stream.ensureWindowLoaded(0L)
    assertEquals(2, calls)
    nowMs = 3_500L
    stream.ensureWindowLoaded(0L)
    nowMs = 1_000_000L
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(3, calls)
    assertTrue(stream.debugSummary().contains("failed 1"))
    assertTrue(stream.debugSummary().contains("retryable 0"))

    stream.reset()
    stream.ensureWindowLoaded(0L)
    assertEquals(4, calls)
    assertTrue(stream.debugSummary().contains("retryable 1"))
  }

  @Test
  fun dueRetryCanRecoverAndReentrantEnsureCannotStartAnotherFlight() {
    var nowMs = 0L
    var calls = 0
    lateinit var shared: DanmakuStreamSource
    shared = stream(dataSource { _, _ ->
      calls++
      shared.ensureWindowLoaded(0L)
      if (calls == 1) throw IOException("fixture failure")
      listOf(event("recovered", 0L))
    }, clock = { nowMs })
    shared.ensureWindowLoaded(0L)
    assertEquals(1, calls)

    nowMs = 1_000L
    shared.ensureWindowLoaded(0L)
    nowMs = 100_000L
    repeat(100) { shared.ensureWindowLoaded(0L) }

    assertEquals(2, calls)
    assertEquals(listOf("recovered"), shared.eventsInBucket(0L).map { it.id })
    assertTrue(shared.debugSummary().contains("retryable 0"))
  }

  @Test
  fun largeClockJumpAdmitsOnlyOneRetryAndCannotOverflowDeadlines() {
    var nowMs = 0L
    var calls = 0
    val stream = stream(dataSource { _, _ -> calls++; throw IOException("fixture failure") }, clock = { nowMs })
    stream.ensureWindowLoaded(0L)
    nowMs = 1_000_000L
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(2, calls)
    nowMs = 1_001_999L
    stream.ensureWindowLoaded(0L)
    assertEquals(2, calls)
    nowMs = Long.MAX_VALUE
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(3, calls)

    // After reset the clock cannot represent another future second. Never wrap into a due time.
    stream.reset()
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(4, calls)
    assertTrue(stream.debugSummary().contains("retryable 0"))
  }

  @Test
  fun playbackWatchdogRecoversAnExhaustedCurrentWindowWithoutReloadingEmptyNeighbors() {
    var nowMs = 0L
    val attempts = mutableMapOf<Long, Int>()
    val stream = stream(dataSource { start, _ ->
      val attempt = (attempts[start] ?: 0) + 1
      attempts[start] = attempt
      when {
        start != 0L -> emptyList()
        attempt < 4 -> throw IOException("temporary outage")
        else -> listOf(event("recovered", 100L))
      }
    }, clock = { nowMs })

    stream.ensureWindowLoaded(0L)
    nowMs = 1_000L
    stream.ensureWindowLoaded(0L)
    nowMs = 3_000L
    stream.ensureWindowLoaded(0L)
    stream.ensureWindowLoaded(10_000L)

    nowMs = 17_999L
    stream.recoverCurrentWindow(100L)
    assertEquals(mapOf(0L to 3, 10_000L to 1), attempts)
    nowMs = 18_000L
    stream.ensureWindowLoaded(0L)
    stream.recoverCurrentWindow(10_000L)
    assertEquals(mapOf(0L to 3, 10_000L to 1), attempts)

    stream.recoverCurrentWindow(100L)
    assertEquals(listOf("recovered"), stream.eventsInBucket(1L).map { it.id })
    assertEquals(mapOf(0L to 4, 10_000L to 1), attempts)
  }

  @Test
  fun playbackWatchdogWaitsForRunningLoadAndDiscardsItsLateResultAfterRecovery() {
    var nowMs = 0L
    var calls = 0
    val queued = QueuedExecutor()
    lateinit var stream: DanmakuStreamSource
    stream = stream(dataSource { _, _ ->
      when (++calls) {
        1 -> {
          nowMs += 44_999L
          stream.recoverCurrentWindow(0L)
          assertEquals(0, queued.pendingCount)
          nowMs++
          stream.recoverCurrentWindow(0L)
          assertEquals(1, queued.pendingCount)
          queued.runNext()
          listOf(event("stale", 0L))
        }
        else -> listOf(event("recovered", 0L))
      }
    }, queued, clock = { nowMs })

    stream.ensureWindowLoaded(0L)
    nowMs = 90_000L
    stream.recoverCurrentWindow(0L)
    assertEquals(1, queued.pendingCount)
    queued.runNext()
    assertEquals(2, calls)
    assertEquals(listOf("recovered"), stream.eventsInBucket(0L).map { it.id })
    assertEquals(0, queued.pendingCount)
  }

  @Test
  fun playbackWatchdogStopsAfterTwoRecoveryRetries() {
    var nowMs = 0L
    var calls = 0
    val stream = stream(dataSource { _, _ -> calls++; throw IOException("persistent outage") }, clock = { nowMs })
    stream.ensureWindowLoaded(0L)
    nowMs = 1_000L
    stream.ensureWindowLoaded(0L)
    nowMs = 3_000L
    stream.ensureWindowLoaded(0L)
    nowMs = 18_000L
    stream.recoverCurrentWindow(0L)
    nowMs = 47_999L
    stream.recoverCurrentWindow(0L)
    assertEquals(4, calls)
    nowMs = 48_000L
    stream.recoverCurrentWindow(0L)
    nowMs = 100_000L
    repeat(100) { stream.recoverCurrentWindow(0L) }
    assertEquals(5, calls)
    assertTrue(stream.debugSummary().contains("recovery waiting 0"))
  }

  @Test
  fun executorRejectionUsesTheSameBackoffAndBoundedAttemptBudget() {
    var nowMs = 0L
    var submissions = 0
    val stream = stream(
        dataSource { _, _ -> error("Rejected tasks must not reach the source") },
        Executor { submissions++; throw RejectedExecutionException("fixture rejection") },
        clock = { nowMs },
    )

    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(1, submissions)
    assertTrue(stream.debugSummary().contains("failed 1"))
    assertTrue(stream.debugSummary().contains("loading 0"))
    nowMs = 1_000L
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(2, submissions)
    nowMs = 3_000L
    stream.ensureWindowLoaded(0L)
    nowMs = 100_000L
    repeat(100) { stream.ensureWindowLoaded(0L) }
    assertEquals(3, submissions)
    stream.reset()
    stream.ensureWindowLoaded(0L)
    assertEquals(4, submissions)
  }

  @Test
  fun concurrentCallersShareOneQueuedFlightForTheSameWindow() {
    val queued = QueuedExecutor()
    val calls = AtomicInteger()
    val stream = stream(dataSource { _, _ -> calls.incrementAndGet(); listOf(event("one", 0L)) }, queued)
    val callers = Executors.newFixedThreadPool(8)
    val ready = CountDownLatch(8)
    val start = CountDownLatch(1)
    try {
      val futures = (0 until 8).map {
        callers.submit {
          ready.countDown()
          check(start.await(5L, TimeUnit.SECONDS))
          repeat(100) { stream.ensureWindowLoaded(0L) }
        }
      }
      assertTrue(ready.await(5L, TimeUnit.SECONDS))
      start.countDown()
      futures.forEach { it.get(5L, TimeUnit.SECONDS) }
      assertEquals(1, queued.pendingCount)
      assertEquals(0, calls.get())
      queued.runNext()
      repeat(20) { stream.ensureWindowLoaded(0L) }
      assertEquals(1, calls.get())
      assertEquals(0, queued.pendingCount)
      assertEquals(listOf("one"), stream.eventsInBucket(0L).map { it.id })
    } finally {
      start.countDown()
      stream.close()
      callers.shutdownNow()
      callers.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }

  @Test
  fun returnedBucketRemainsImmutableWhileNeighborWindowPublishes() {
    val queued = QueuedExecutor()
    val firstResponse = mutableListOf(event("first", 145L))
    val stream = stream(dataSource(150L) { start, _ ->
      if (start == 0L) firstResponse else listOf(event("second", 155L))
    }, queued)
    stream.ensureWindowLoaded(0L)
    queued.runNext()
    val snapshot = stream.eventsInBucket(1L)
    firstResponse.clear()
    stream.ensureWindowLoaded(150L)
    queued.runNext()

    assertEquals(listOf("first"), snapshot.map { it.id })
    assertEquals(listOf("first", "second"), stream.eventsInBucket(1L).map { it.id })
    assertTrue(runCatching { (snapshot as MutableList<DanmakuEvent>).clear() }
        .exceptionOrNull() is UnsupportedOperationException)
    assertEquals(2, stream.eventsInBucket(1L).size)
  }

  @Test
  fun concurrentNeighborWindowsPublishCompleteBucketsWithoutLosingRows() {
    val workers = Executors.newFixedThreadPool(2)
    val entered = CountDownLatch(2)
    val release = CountDownLatch(1)
    val finished = CountDownLatch(2)
    val executor = Executor { task ->
      workers.execute { try { task.run() } finally { finished.countDown() } }
    }
    val stream = stream(dataSource(150L) { start, _ ->
      entered.countDown()
      check(release.await(5L, TimeUnit.SECONDS))
      listOf(event(start.toString(), if (start == 0L) 145L else 155L))
    }, executor)
    try {
      stream.ensureWindowLoaded(0L)
      stream.ensureWindowLoaded(150L)
      assertTrue(entered.await(5L, TimeUnit.SECONDS))
      val beforePublication = stream.eventsInBucket(1L)
      assertTrue(beforePublication.isEmpty())
      release.countDown()
      assertTrue(finished.await(5L, TimeUnit.SECONDS))

      assertEquals(listOf("0", "150"), stream.eventsInBucket(1L).map { it.id })
      assertTrue(beforePublication.isEmpty())
      assertTrue(stream.debugSummary().contains("windows 2"))
      assertTrue(stream.debugSummary().contains("danmaku 2"))
    } finally {
      release.countDown()
      stream.close()
      workers.shutdownNow()
      workers.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }

  @Test
  fun resetSkipsQueuedOldGenerationWithoutTouchingDataSource() {
    val queued = QueuedExecutor()
    var calls = 0
    val stream = stream(dataSource { _, _ -> calls++; listOf(event("current", 0L)) }, queued)
    stream.ensureWindowLoaded(0L)
    stream.reset()
    stream.ensureWindowLoaded(0L)

    queued.runNext()
    assertEquals(0, calls)
    assertTrue(stream.eventsInBucket(0L).isEmpty())
    queued.runNext()
    assertEquals(1, calls)
    assertEquals(listOf("current"), stream.eventsInBucket(0L).map { it.id })
    stream.ensureWindowLoaded(0L)
    assertEquals(0, queued.pendingCount)
  }

  @Test
  fun closeSkipsQueuedLoadsAndIsTerminalAndIdempotent() {
    val queued = QueuedExecutor()
    var calls = 0
    val stream = stream(dataSource { _, _ -> calls++; listOf(event("old", 0L)) }, queued)
    stream.ensureWindowLoaded(0L)
    stream.close()
    val closedGeneration = stream.generation
    stream.close()
    stream.reset()
    queued.runNext()
    stream.ensureWindowLoaded(0L)

    assertEquals(0, calls)
    assertEquals(0, queued.pendingCount)
    assertEquals(closedGeneration, stream.generation)
    assertTrue(stream.eventsInBucket(0L).isEmpty())
    assertTrue(stream.debugSummary().contains("closed"))
  }

  @Test
  fun closeDiscardsAlreadyRunningLoadAfterItReturns() {
    val workers = Executors.newSingleThreadExecutor()
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val finished = CountDownLatch(1)
    val stream = stream(dataSource { _, _ ->
      entered.countDown()
      check(release.await(5L, TimeUnit.SECONDS))
      listOf(event("old", 0L))
    }, Executor { task ->
      workers.execute { try { task.run() } finally { finished.countDown() } }
    })
    try {
      stream.ensureWindowLoaded(0L)
      assertTrue(entered.await(5L, TimeUnit.SECONDS))
      stream.close()
      release.countDown()
      assertTrue(finished.await(5L, TimeUnit.SECONDS))
      assertTrue(stream.eventsInBucket(0L).isEmpty())
      assertTrue(stream.debugSummary().contains("danmaku 0"))
    } finally {
      release.countDown()
      stream.close()
      workers.shutdownNow()
      workers.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }

  @Test
  fun resetPreventsOldRunningLoadFromOverwritingNewPublication() {
    val workers = Executors.newFixedThreadPool(2)
    val enteredOld = CountDownLatch(1)
    val releaseOld = CountDownLatch(1)
    val newFinished = CountDownLatch(1)
    val allFinished = CountDownLatch(2)
    val calls = AtomicInteger()
    val submissions = AtomicInteger()
    val executor = Executor { task ->
      val submission = submissions.incrementAndGet()
      workers.execute {
        try { task.run() } finally {
          if (submission == 2) newFinished.countDown()
          allFinished.countDown()
        }
      }
    }
    val stream = stream(dataSource { _, _ ->
      if (calls.incrementAndGet() == 1) {
        enteredOld.countDown()
        check(releaseOld.await(5L, TimeUnit.SECONDS))
        listOf(event("old", 0L))
      } else listOf(event("new", 0L))
    }, executor)
    try {
      stream.ensureWindowLoaded(0L)
      assertTrue(enteredOld.await(5L, TimeUnit.SECONDS))
      stream.reset()
      stream.ensureWindowLoaded(0L)
      assertTrue(newFinished.await(5L, TimeUnit.SECONDS))
      assertEquals(listOf("new"), stream.eventsInBucket(0L).map { it.id })
      releaseOld.countDown()
      assertTrue(allFinished.await(5L, TimeUnit.SECONDS))
      assertEquals(listOf("new"), stream.eventsInBucket(0L).map { it.id })
      stream.ensureWindowLoaded(0L)
      assertEquals(2, calls.get())
    } finally {
      releaseOld.countDown()
      stream.close()
      workers.shutdownNow()
      workers.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }

  @Test
  fun concurrentMetricsAreMeasuredOnceAndResetClearsTheirCache() {
    val measurements = AtomicInteger()
    val stream = DanmakuStreamSource(
        measure = { event, scale -> measurements.incrementAndGet(); measure(event, scale) },
        executor = Executor { it.run() },
    )
    val workers = Executors.newFixedThreadPool(8)
    val event = event("same", 0L)
    try {
      val results = (0 until 32).map {
        workers.submit<DanmakuRenderMetrics> { stream.metricsFor(event) }
      }.map { it.get(5L, TimeUnit.SECONDS) }
      results.forEach { assertSame(results.first(), it) }
      assertEquals(1, measurements.get())
      stream.reset()
      stream.metricsFor(event)
      assertEquals(2, measurements.get())
    } finally {
      stream.close()
      workers.shutdownNow()
      workers.awaitTermination(5L, TimeUnit.SECONDS)
    }
  }
}
