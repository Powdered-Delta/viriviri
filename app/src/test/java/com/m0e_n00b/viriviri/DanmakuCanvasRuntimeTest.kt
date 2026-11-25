package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DanmakuCanvasRuntimeTest {
  private fun fakeSource(
      events: List<DanmakuEvent>,
      durationMs: Long = 10_000L,
      onLoad: (Long, Long) -> Unit = { _, _ -> },
      onMeasure: () -> Unit = {},
  ): DanmakuStreamSource =
      DanmakuStreamSource(
          source = object : DanmakuDataSource {
            override val windowDurationMs = durationMs
            override fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent> {
              onLoad(startMs, endExclusiveMs)
              return events.filter { it.startMs >= startMs && it.startMs < endExclusiveMs }
            }
          },
          // Synchronous in tests so buckets are populated before advance() scans them.
          executor = java.util.concurrent.Executor { it.run() },
          measure = { event, scale ->
            onMeasure()
            DanmakuRenderMetrics(
                textWidthPx = event.text.length * 16f * scale,
                fontScale = scale,
                textColorArgb = 0xFFFFFFFF.toInt(),
                outlineWidthPx = 8f * scale,
            )
          },
      )

  private fun scrolling(id: String, ms: Long, text: String = "c", weight: Int = DanmakuEvent.WEIGHT_UNKNOWN) =
      DanmakuEvent(id, ms, text, weight = weight)

  @Test
  fun activeSetAddsCurrentBucketAndRetiresAfterDuration() {
    val segment =
        listOf(
            scrolling("a", 0L, "alpha"),
            scrolling("c", 9_000L, "gamma"),
        )
    val source = fakeSource(segment)
    val runtime =
        DanmakuCanvasRuntime(source, DanmakuRenderConfig(scrollingLaneCount = 12, scrollingDurationMs = 6_000L))

    runtime.advance(0L)
    assertEquals(1, runtime.active.size)

    // 9s later: a (entered 0, expires 6000) has retired; c just entered.
    runtime.advance(9_000L)
    val activeIds = runtime.active.map { it.event.id }
    assertEquals("active should be only c, got $activeIds", listOf("c"), activeIds)
  }

  @Test
  fun twoCanvasesScheduleIndependentlyOverSharedSource() {
    val segment = (0 until 20).map { scrolling("e$it", 0L, "comment $it") }
    val requests = mutableListOf<Pair<Long, Long>>()
    var measurements = 0
    val shared = fakeSource(segment, onLoad = { start, end -> requests += start to end },
        onMeasure = { measurements++ })
    val small = DanmakuCanvasRuntime(shared, DanmakuRenderConfig(scrollingLaneCount = 2))
    val large = DanmakuCanvasRuntime(shared, DanmakuRenderConfig(scrollingLaneCount = 10))

    small.advance(0L)
    large.advance(0L)

    assertEquals(2, small.active.size)
    assertEquals(10, large.active.size)
    // Shared source buckets all events; both canvases reuse the single measurement cache.
    assertEquals(segment.size, shared.eventsInBucket(0L).size)
    assertEquals(listOf(0L to 10_000L), requests)
    assertEquals(segment.size, measurements)
  }

  @Test
  fun cockpitSparseScrollingAlternatesSidesEvenWhenEveryLaneIsFree() {
    val source = fakeSource(listOf(
        scrolling("first", 0L),
        scrolling("second", 8_000L),
        scrolling("third", 16_000L),
    ))
    val runtime = DanmakuCanvasRuntime(source)
    runtime.advance(0L, distributeScrollingLanes = true)
    assertEquals(0, runtime.active.single().lane % 2)
    for (position in 1_000L..8_000L step 1_000L) runtime.advance(position, distributeScrollingLanes = true)
    assertEquals("second", runtime.active.single().event.id)
    assertEquals(1, runtime.active.single().lane % 2)
    for (position in 9_000L..16_000L step 1_000L) runtime.advance(position, distributeScrollingLanes = true)
    assertEquals("third", runtime.active.single().event.id)
    assertEquals(0, runtime.active.single().lane % 2)
  }

  @Test
  fun lowWeightEventsAreFiltered() {
    val segment =
        listOf(
            scrolling("hot", 0L, "hot", weight = 9),
            scrolling("cold", 100L, "cold", weight = 1),
        )
    val source = fakeSource(segment)
    val runtime =
        DanmakuCanvasRuntime(source, DanmakuRenderConfig(scrollingLaneCount = 8, weightThreshold = 5))

    runtime.advance(0L)
    runtime.advance(100L)

    val ids = runtime.active.map { it.event.id }
    assertTrue(ids.contains("hot"))
    assertTrue(!ids.contains("cold"))
  }

  @Test
  fun seekAcrossTenSecondWindowsRebuildsOnlyTheSeekingCanvas() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val shared = fakeSource(
        listOf(scrolling("first", 0L), scrolling("back", 10_100L),
            scrolling("near", 29_000L), scrolling("target", 30_100L)),
        onLoad = { start, end -> requests += start to end },
    )
    val seeking = DanmakuCanvasRuntime(shared)
    val staying = DanmakuCanvasRuntime(shared)
    seeking.advance(0L)
    staying.advance(0L)

    seeking.advance(30_200L)
    assertEquals(listOf("near", "target"), seeking.active.map { it.event.id })
    assertEquals(listOf("first"), staying.active.map { it.event.id })
    seeking.advance(10_200L)
    assertEquals(listOf("back"), seeking.active.map { it.event.id })
    staying.advance(0L)
    assertEquals(listOf("first"), staying.active.map { it.event.id })
    assertEquals(setOf(0L, 10_000L, 20_000L, 30_000L), requests.map { it.first }.toSet())
    assertEquals(4, requests.size)
  }

  @Test
  fun boundaryEventsAreAdmittedAtTheirExactMillisecondOnlyOnce() {
    val source = fakeSource(listOf(
        scrolling("before", 9_999L), scrolling("boundary", 10_000L), scrolling("after", 10_001L)))
    val runtime = DanmakuCanvasRuntime(source)

    runtime.advance(9_999L)
    assertEquals(listOf("before"), runtime.active.map { it.event.id })
    runtime.advance(10_000L)
    runtime.advance(10_000L)
    assertEquals(listOf("before", "boundary"), runtime.active.map { it.event.id })
    runtime.advance(10_001L)
    assertEquals(listOf("before", "boundary", "after"), runtime.active.map { it.event.id })
  }

  @Test
  fun initialFramePastBoundaryLoadsPreviousLookbackWindow() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val source = fakeSource(
        listOf(scrolling("too-old", 8_000L), scrolling("previous", 9_990L), scrolling("current", 10_000L)),
        onLoad = { start, end -> requests += start to end },
    )
    val runtime = DanmakuCanvasRuntime(source)

    runtime.advance(10_020L)

    assertEquals(listOf("previous", "current"), runtime.active.map { it.event.id })
    assertEquals(setOf(0L to 10_000L, 10_000L to 20_000L), requests.toSet())
  }

  @Test
  fun lookbackSpansAllShortProviderWindows() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val source = fakeSource(
        listOf(scrolling("a", 8_600L), scrolling("b", 9_000L),
            scrolling("c", 9_500L), scrolling("d", 10_000L)),
        durationMs = 500L,
        onLoad = { start, end -> requests += start to end },
    )
    val runtime = DanmakuCanvasRuntime(source)

    runtime.advance(10_000L)

    assertEquals(listOf("a", "b", "c", "d"), runtime.active.map { it.event.id })
    assertEquals(setOf(8_500L, 9_000L, 9_500L, 10_000L), requests.map { it.first }.toSet())
  }

  @Test
  fun smallBackwardSeekRebuildsLookbackImmediately() {
    val runtime = DanmakuCanvasRuntime(fakeSource(
        listOf(scrolling("earlier", 9_000L), scrolling("later", 10_000L))))
    runtime.advance(10_000L)
    runtime.advance(11_000L)

    runtime.advance(9_600L)

    assertEquals(listOf("earlier"), runtime.active.map { it.event.id })
    assertEquals(9_600L, runtime.active.single().startTickMs)
  }

  @Test
  fun emptySourceNeverAdmitsOrMeasuresEvents() {
    val stream = DanmakuStreamSource(
        executor = java.util.concurrent.Executor { it.run() },
        measure = { _, _ -> error("An empty source must not be measured") },
    )
    val runtime = DanmakuCanvasRuntime(stream)

    runtime.advance(0L)
    runtime.advance(9_999L)
    runtime.advance(20_000L)
    runtime.advance(-100L)

    assertEquals(0, runtime.activeCount)
    assertTrue(stream.debugSummary().contains("failed 0"))
  }

  @Test
  fun closeDrainsEveryCanvasOnItsNextTick() {
    val stream = fakeSource(listOf(scrolling("old", 0L)))
    val first = DanmakuCanvasRuntime(stream)
    val second = DanmakuCanvasRuntime(stream)
    first.advance(0L)
    second.advance(0L)
    assertEquals(1, first.activeCount)
    assertEquals(1, second.activeCount)

    stream.close()
    first.advance(0L)
    second.advance(0L)

    assertEquals(0, first.activeCount)
    assertEquals(0, second.activeCount)
    assertTrue(stream.eventsInBucket(0L).isEmpty())
  }

  @Test
  fun asynchronousArrivalCatchesUpNearbyEventsWithoutReplayingExpiredOnes() {
    val queued = ArrayDeque<Runnable>()
    val events = listOf(scrolling("too-old", 100L), scrolling("late", 1_800L), scrolling("future", 10_000L))
    val stream = DanmakuStreamSource(
        source = object : DanmakuDataSource {
          override val windowDurationMs = 10_000L
          override fun loadWindow(startMs: Long, endExclusiveMs: Long) = events
        },
        executor = java.util.concurrent.Executor { queued.addLast(it) },
        measure = { _, scale -> DanmakuRenderMetrics(16f, scale, -1, 1f) },
    )
    val runtime = DanmakuCanvasRuntime(stream, DanmakuRenderConfig(scrollingDurationMs = 100L))
    runtime.advance(2_000L)
    runtime.advance(2_100L)
    assertEquals(0, runtime.activeCount)
    queued.removeFirst().run()

    runtime.advance(2_200L)
    runtime.advance(2_250L)
    assertEquals(listOf("late"), runtime.active.map { it.event.id })
    runtime.advance(2_301L)
    assertEquals(0, runtime.activeCount)

    // Another publication causes a lookback scan, but the expired 100ms item is not replayed.
    stream.ensureWindowLoaded(10_000L)
    queued.removeFirst().run()
    runtime.advance(2_350L)
    assertEquals(0, runtime.activeCount)
    assertTrue(queued.isEmpty())
  }

  @Test
  fun extremeSeekRemainsBoundedEvenWithTheSmallestSupportedWindows() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val runtime = DanmakuCanvasRuntime(fakeSource(emptyList(), durationMs = 100L,
        onLoad = { start, end -> requests += start to end }))

    runtime.advance(Long.MAX_VALUE)
    runtime.advance(0L)

    assertEquals(0, runtime.activeCount)
    assertTrue("Seek lookback must stay bounded, got ${requests.size} requests", requests.size <= 20)
    assertTrue(requests.all { (start, end) -> start >= 0L && end > start && end - start == 100L })
  }

  @Test
  fun resetRebuildsCanvasAndMetricsEvenAtUnchangedPosition() {
    var text = "old"
    var measurements = 0
    val stream = DanmakuStreamSource(
        source = object : DanmakuDataSource {
          override val windowDurationMs = 10_000L
          override fun loadWindow(startMs: Long, endExclusiveMs: Long) = listOf(scrolling("same-id", 0L, text))
        },
        executor = java.util.concurrent.Executor { it.run() },
        measure = { event, scale ->
          measurements++
          DanmakuRenderMetrics(event.text.length.toFloat(), scale, -1, 1f)
        },
    )
    val runtime = DanmakuCanvasRuntime(stream)
    runtime.advance(0L)
    assertEquals("old", runtime.active.single().event.text)

    text = "refreshed"
    stream.reset()
    runtime.advance(0L)

    assertEquals("refreshed", runtime.active.single().event.text)
    assertEquals(9f, runtime.active.single().metrics.textWidthPx, 0f)
    assertEquals(2, measurements)
  }
}
