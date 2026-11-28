package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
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

  private fun fixed(id: String, ms: Long, family: DanmakuLaneFamily) =
      DanmakuEvent(id, ms, id, laneFamily = family, emissionDirection = null)

  private fun DanmakuCanvasRuntime.advanceAtNormalSpeed(
      positionMs: Long,
      mode: CockpitDanmakuMode = CockpitDanmakuMode.STAGE,
  ) = advance(positionMs, positionMs.coerceAtLeast(0L), mode)

  @Test
  fun differentMediaRatesKeepTheSameFlightAndRetirementTimes() {
    val source = fakeSource(listOf(scrolling("first", 0L), scrolling("at750", 750L)))
    val config = DanmakuRenderConfig(scrollingDurationMs = 1_000L)
    val fast = DanmakuCanvasRuntime(source, config)
    val slow = DanmakuCanvasRuntime(source, config)

    fast.advance(positionMs = 0L, flightTimeMs = 0L)
    slow.advance(positionMs = 0L, flightTimeMs = 0L)
    fast.advance(positionMs = 1_000L, flightTimeMs = 500L)
    slow.advance(positionMs = 250L, flightTimeMs = 500L)
    assertEquals(listOf("first", "at750"), fast.active.map { it.event.id })
    assertEquals(listOf("first"), slow.active.map { it.event.id })
    assertEquals(fast.active.first().startTickMs, slow.active.first().startTickMs)
    assertEquals(1_000L, fast.active.first().expiresAtMs)
    assertEquals(1_000L, slow.active.first().expiresAtMs)

    fast.advance(positionMs = 2_002L, flightTimeMs = 1_001L)
    slow.advance(positionMs = 501L, flightTimeMs = 1_001L)
    assertEquals(listOf("at750"), fast.active.map { it.event.id })
    assertEquals(0, slow.activeCount)
  }

  @Test
  fun flightClockDoesNotCatchUpAfterPlaybackPauses() {
    val clock = DanmakuFlightClock()
    assertEquals(0L, clock.sample(1_000L, isPlaying = true))
    assertEquals(500L, clock.sample(1_500L, isPlaying = true))
    assertEquals(500L, clock.sample(1_517L, isPlaying = false))
    assertEquals(500L, clock.sample(6_500L, isPlaying = false))
    assertEquals(500L, clock.sample(7_000L, isPlaying = true))
    assertEquals(750L, clock.sample(7_250L, isPlaying = true))
  }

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

    runtime.advanceAtNormalSpeed(0L)
    assertEquals(1, runtime.active.size)

    // 9s later: a (entered 0, expires 6000) has retired; c just entered.
    runtime.advanceAtNormalSpeed(9_000L)
    val activeIds = runtime.active.map { it.event.id }
    assertEquals("active should be only c, got $activeIds", listOf("c"), activeIds)
  }

  @Test
  fun scrollingTrackReopensBeforeThePreviousCommentLeaves() {
    val runtime = DanmakuCanvasRuntime(fakeSource(listOf(
        scrolling("lead", 0L, "longtext"),
        scrolling("too-close", 600L),
        scrolling("clear", 850L),
    )), DanmakuRenderConfig(scrollingLaneCount = 1))

    runtime.advanceAtNormalSpeed(0L)
    runtime.advanceAtNormalSpeed(600L)
    assertEquals(listOf("lead"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(849L)
    assertEquals(listOf("lead"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(850L)

    assertEquals(listOf("lead", "clear"), runtime.active.map { it.event.id })
    assertEquals(listOf(0, 0), runtime.active.map { it.lane })
    assertEquals(listOf(0L, 850L), runtime.active.map { it.startTickMs })
    assertEquals(6_000L, runtime.active.first().expiresAtMs)
  }

  @Test
  fun aFasterLongFollowerCannotCatchThePredecessorAfterEntry() {
    val runtime = DanmakuCanvasRuntime(fakeSource(listOf(
        scrolling("short", 0L),
        scrolling("would-catch-up", 600L, "x".repeat(40)),
        scrolling("safe", 2_500L, "x".repeat(40)),
    )), DanmakuRenderConfig(scrollingLaneCount = 1))

    runtime.advanceAtNormalSpeed(0L)
    runtime.advanceAtNormalSpeed(600L)
    assertEquals(listOf("short"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(2_500L)

    assertEquals(listOf("short", "safe"), runtime.active.map { it.event.id })
    val lead = runtime.active[0]
    val follower = runtime.active[1]
    val width = DANMAKU_SCROLLING_TRACK_WIDTH_PX
    val leadStroke = lead.metrics.outlineWidthPx / 2f
    val followerStroke = follower.metrics.outlineWidthPx / 2f
    for (side in CockpitDanmakuSide.entries) {
      for (tick in longArrayOf(follower.startTickMs, lead.expiresAtMs)) {
        val leadX = scrollingDanmakuX(width, lead.metrics.textWidthPx,
            tick.toFloat() / runtime.config.scrollingDurationMs, side, leadStroke + 2f)
        val followerX = scrollingDanmakuX(width, follower.metrics.textWidthPx,
            (tick - follower.startTickMs).toFloat() / runtime.config.scrollingDurationMs, side, followerStroke + 2f)
        val gap = if (side == CockpitDanmakuSide.RIGHT) followerX - leadX - lead.metrics.textWidthPx
        else leadX - followerX - follower.metrics.textWidthPx
        assertTrue("Painted gap $gap on $side at $tick", gap > leadStroke + followerStroke)
      }
    }
  }

  @Test
  fun denseFeedKeepsAdmittingItemsDuringTheFirstCrossing() {
    val positions = 0L..5_900L step 100L
    val runtime = DanmakuCanvasRuntime(
        fakeSource(positions.map { scrolling("c$it", it) }), DanmakuRenderConfig(scrollingLaneCount = 2))

    for (position in positions) runtime.advanceAtNormalSpeed(position)

    assertEquals(positions.toList(), runtime.active.map { it.startTickMs })
    assertTrue(runtime.active.groupBy { it.lane }.values.all { track ->
      track.zipWithNext().all { (first, second) -> second.startTickMs - first.startTickMs >= 200L }
    })
  }

  @Test
  fun hotFeedBoundsRollingWorkWithoutBlockingFixedComments() {
    val events = (0L..6_100L step 100L).flatMap { position ->
      (0 until 12).map { scrolling("$position-$it", position) }
    } + fixed("pinned", 5_000L, DanmakuLaneFamily.TOP_FIXED)
    val runtime = DanmakuCanvasRuntime(fakeSource(events))

    for (position in 0L..6_000L step 100L) runtime.advanceAtNormalSpeed(position)
    assertEquals(240, runtime.active.count { it.family == DanmakuLaneFamily.SCROLLING })
    assertTrue(runtime.active.any { it.event.id == "pinned" })
    assertTrue(runtime.active.none { it.startTickMs == 6_000L })

    runtime.advanceAtNormalSpeed(6_100L)

    assertEquals(240, runtime.active.count { it.family == DanmakuLaneFamily.SCROLLING })
    assertEquals(12, runtime.active.count { it.startTickMs == 6_100L })
  }

  @Test
  fun fixedTracksStillRequireTheFullDwellAndKeepTheirOwnFamilies() {
    val runtime = DanmakuCanvasRuntime(fakeSource(listOf(
        fixed("top", 0L, DanmakuLaneFamily.TOP_FIXED),
        fixed("too-early", 600L, DanmakuLaneFamily.TOP_FIXED),
        fixed("bottom", 600L, DanmakuLaneFamily.BOTTOM_FIXED),
        fixed("next", 1_001L, DanmakuLaneFamily.TOP_FIXED),
    )), DanmakuRenderConfig(fixedLaneCount = 1, fixedDurationMs = 1_000L))

    runtime.advanceAtNormalSpeed(0L)
    runtime.advanceAtNormalSpeed(600L)
    assertEquals(listOf("top", "bottom"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(1_001L)
    assertEquals(listOf("bottom", "next"), runtime.active.map { it.event.id })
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

    small.advanceAtNormalSpeed(0L)
    large.advanceAtNormalSpeed(0L)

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
    runtime.advanceAtNormalSpeed(0L, CockpitDanmakuMode.SIDE)
    assertEquals(0, runtime.active.single().lane % 2)
    for (position in 1_000L..8_000L step 1_000L) runtime.advanceAtNormalSpeed(position, CockpitDanmakuMode.SIDE)
    assertEquals("second", runtime.active.single().event.id)
    assertEquals(1, runtime.active.single().lane % 2)
    for (position in 9_000L..16_000L step 1_000L) runtime.advanceAtNormalSpeed(position, CockpitDanmakuMode.SIDE)
    assertEquals("third", runtime.active.single().event.id)
    assertEquals(0, runtime.active.single().lane % 2)
  }

  @Test
  fun groupDispatchFallsBackToTheOtherSideAndKeepsTrackHistoryWhenChangingMode() {
    val runtime = DanmakuCanvasRuntime(fakeSource(listOf(
        scrolling("left", 0L),
        scrolling("right", 100L, "x".repeat(40)),
        scrolling("left-again", 300L),
        scrolling("left-fallback", 600L),
        scrolling("blocked-after-switch", 610L),
        scrolling("headset", 1_000L),
    )), DanmakuRenderConfig(scrollingLaneCount = 2))

    for (position in longArrayOf(0L, 100L, 300L, 600L)) {
      runtime.advanceAtNormalSpeed(position, CockpitDanmakuMode.SIDE)
    }
    assertEquals(listOf("left", "right", "left-again", "left-fallback"), runtime.active.map { it.event.id })
    assertEquals(listOf(0, 1, 0, 0), runtime.active.map { it.lane })

    runtime.advanceAtNormalSpeed(610L, CockpitDanmakuMode.HEADSET)
    assertEquals(4, runtime.activeCount)
    runtime.advanceAtNormalSpeed(1_000L, CockpitDanmakuMode.HEADSET)
    assertEquals(listOf("left", "right", "left-again", "left-fallback", "headset"), runtime.active.map { it.event.id })
    assertEquals(listOf(0L, 100L, 300L, 600L, 1_000L), runtime.active.map { it.startTickMs })
    assertTrue(runtime.active.all {
      danmakuOutput(it.family, it.lane, CockpitDanmakuMode.HEADSET) == CockpitDanmakuOutput.HEADSET
    })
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

    runtime.advanceAtNormalSpeed(0L)
    runtime.advanceAtNormalSpeed(100L)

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
    seeking.advanceAtNormalSpeed(0L)
    staying.advanceAtNormalSpeed(0L)

    seeking.advance(positionMs = 30_200L, flightTimeMs = 500L)
    assertEquals(listOf("near", "target"), seeking.active.map { it.event.id })
    assertEquals(listOf("first"), staying.active.map { it.event.id })
    seeking.advance(positionMs = 10_200L, flightTimeMs = 1_000L)
    assertEquals(listOf("back"), seeking.active.map { it.event.id })
    staying.advanceAtNormalSpeed(0L)
    assertEquals(listOf("first"), staying.active.map { it.event.id })
    assertEquals(setOf(0L, 10_000L, 20_000L, 30_000L), requests.map { it.first }.toSet())
    assertEquals(4, requests.size)
  }

  @Test
  fun boundaryEventsAreAdmittedAtTheirExactMillisecondOnlyOnce() {
    val source = fakeSource(listOf(
        scrolling("before", 9_999L), scrolling("boundary", 10_000L), scrolling("after", 10_001L)))
    val runtime = DanmakuCanvasRuntime(source)

    runtime.advanceAtNormalSpeed(9_999L)
    assertEquals(listOf("before"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(10_000L)
    runtime.advanceAtNormalSpeed(10_000L)
    assertEquals(listOf("before", "boundary"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(10_001L)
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

    runtime.advanceAtNormalSpeed(10_020L)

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

    runtime.advanceAtNormalSpeed(10_000L)

    assertEquals(listOf("a", "b", "c", "d"), runtime.active.map { it.event.id })
    assertEquals(setOf(8_500L, 9_000L, 9_500L, 10_000L), requests.map { it.first }.toSet())
  }

  @Test
  fun smallBackwardSeekRebuildsLookbackImmediately() {
    val runtime = DanmakuCanvasRuntime(fakeSource(
        listOf(scrolling("earlier", 9_000L), scrolling("later", 10_000L))))
    runtime.advanceAtNormalSpeed(10_000L)
    runtime.advanceAtNormalSpeed(11_000L)

    runtime.advance(positionMs = 9_600L, flightTimeMs = 11_100L)

    assertEquals(listOf("earlier"), runtime.active.map { it.event.id })
    assertEquals(11_100L, runtime.active.single().startTickMs)
  }

  @Test
  fun emptySourceNeverAdmitsOrMeasuresEvents() {
    val stream = DanmakuStreamSource(
        executor = java.util.concurrent.Executor { it.run() },
        measure = { _, _ -> error("An empty source must not be measured") },
    )
    val runtime = DanmakuCanvasRuntime(stream)

    runtime.advanceAtNormalSpeed(0L)
    runtime.advanceAtNormalSpeed(9_999L)
    runtime.advanceAtNormalSpeed(20_000L)
    runtime.advance(positionMs = -100L, flightTimeMs = 21_000L)

    assertEquals(0, runtime.activeCount)
    assertTrue(stream.debugSummary().contains("failed 0"))
  }

  @Test
  fun closeDrainsEveryCanvasOnItsNextTick() {
    val stream = fakeSource(listOf(scrolling("old", 0L)))
    val first = DanmakuCanvasRuntime(stream)
    val second = DanmakuCanvasRuntime(stream)
    first.advanceAtNormalSpeed(0L)
    second.advanceAtNormalSpeed(0L)
    assertEquals(1, first.activeCount)
    assertEquals(1, second.activeCount)

    stream.close()
    first.advanceAtNormalSpeed(0L)
    second.advanceAtNormalSpeed(0L)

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
    runtime.advanceAtNormalSpeed(2_000L)
    runtime.advanceAtNormalSpeed(2_100L)
    assertEquals(0, runtime.activeCount)
    queued.removeFirst().run()

    runtime.advanceAtNormalSpeed(2_200L)
    runtime.advanceAtNormalSpeed(2_250L)
    assertEquals(listOf("late"), runtime.active.map { it.event.id })
    runtime.advanceAtNormalSpeed(2_301L)
    assertEquals(0, runtime.activeCount)

    // Another publication causes a lookback scan, but the expired 100ms item is not replayed.
    stream.ensureWindowLoaded(10_000L)
    queued.removeFirst().run()
    runtime.advanceAtNormalSpeed(2_350L)
    assertEquals(0, runtime.activeCount)
    assertTrue(queued.isEmpty())
  }

  @Test
  fun extremeSeekRemainsBoundedEvenWithTheSmallestSupportedWindows() {
    val requests = mutableListOf<Pair<Long, Long>>()
    val runtime = DanmakuCanvasRuntime(fakeSource(emptyList(), durationMs = 100L,
        onLoad = { start, end -> requests += start to end }))

    runtime.advance(positionMs = Long.MAX_VALUE, flightTimeMs = 0L)
    runtime.advance(positionMs = 0L, flightTimeMs = 10L)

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
    runtime.advanceAtNormalSpeed(0L)
    assertEquals("old", runtime.active.single().event.text)

    text = "refreshed"
    stream.reset()
    runtime.advanceAtNormalSpeed(0L)

    assertEquals("refreshed", runtime.active.single().event.text)
    assertEquals(9f, runtime.active.single().metrics.textWidthPx, 0f)
    assertEquals(2, measurements)
  }
}
