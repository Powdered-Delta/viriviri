package com.m0e_n00b.viriviri

import android.graphics.Paint
import android.util.Log
import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import com.m0e_n00b.spatialworkbench.core.DanmakuLaneFamily
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executor
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Maximum lead time before a window boundary at which to prefetch the next window. */
private const val PREFETCH_LEAD_MS = 60_000L
private const val MAX_WINDOW_ATTEMPTS = 3
private const val MAX_ATTEMPTS_WITH_RECOVERY = 5
private const val RETRY_BASE_DELAY_MS = 1_000L
private const val RECOVERY_BASE_DELAY_MS = 15_000L
private const val STALLED_WINDOW_LOAD_MS = 45_000L

/** Keep one overdue load from blocking all windows, with a bounded shared network queue. */
private val DEFAULT_EXECUTOR: Executor = ThreadPoolExecutor(
    2, 2, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(16),
    { runnable -> Thread(runnable, "DanmakuWindow").apply { isDaemon = true } },
)
/** Position jumps larger than this are treated as seeks (active set is rebuilt). */
private const val SEEK_RESET_THRESHOLD_MS = 2_000L
/** On the first frame after a seek, admit events starting this far back (nearby visible comments). */
private const val LOOKBACK_MS = 1_500L

/** Counts monotonic time between playing samples. Paused and buffering intervals never catch up. */
internal class DanmakuFlightClock {
  private var lastSampleMs: Long? = null
  private var wasPlaying = false
  private var flightTimeMs = 0L

  fun sample(monotonicTimeMs: Long, isPlaying: Boolean): Long {
    val previous = lastSampleMs
    if (isPlaying && wasPlaying && previous != null) {
      flightTimeMs += (monotonicTimeMs - previous).coerceAtLeast(0L)
    }
    lastSampleMs = monotonicTimeMs
    wasPlaying = isPlaying
    return flightTimeMs
  }
}

/**
 * One scrolling/pinned danmaku currently on a canvas. Pooled: instances are recycled via
 * [DanmakuCanvasRuntime] so high-density playback never pays per-frame allocation/GC.
 */
internal class ActiveDanmaku {
  lateinit var event: DanmakuEvent
  var metrics: DanmakuRenderMetrics = DanmakuRenderMetrics(0f, 1f, 0, 0f)
  var lane: Int = 0
  var family: DanmakuLaneFamily = DanmakuLaneFamily.SCROLLING
  /** Flight-clock tick after which the item is fully off-canvas and retires. */
  var expiresAtMs: Long = 0L
  /** Flight-clock tick at which the item entered the canvas (drives scroll progress). */
  var startTickMs: Long = 0L
}

/**
 * Shared streaming data for one immutable media identity. The provider owns window duration and
 * protocol mapping; this layer owns loading, 0.1s buckets and measured [DanmakuRenderMetrics].
 * Each canvas keeps independent lanes over this shared cache.
 */
internal class DanmakuStreamSource(
    private val source: DanmakuDataSource = EmptyDanmakuDataSource,
    private val measure: (DanmakuEvent, Float) -> DanmakuRenderMetrics = defaultMeasure,
    /** Production loads run off the UI thread; tests may inject a synchronous executor. */
    private val executor: Executor = DEFAULT_EXECUTOR,
    /** Retry timing is independent of playback/seek position and wall-clock adjustments. */
    private val monotonicTimeMs: () -> Long = { System.nanoTime() / 1_000_000L },
) : AutoCloseable {
  val windowDurationMs: Long = source.windowDurationMs.also {
    require(it in 100L..3_600_000L) { "windowDurationMs must be within 100..3_600_000 milliseconds" }
  }

  private enum class WindowState { LOADING, LOADED, FAILED }

  /** One attempt identity; mutable fields are accessed only under [stateLock]. */
  private class WindowLoad(val generation: Long, val attempt: Int) {
    var state = WindowState.LOADING
    var startedAtMs: Long? = null
    var retryAtMs: Long? = null
  }

  private val stateLock = Any()
  private val windows = HashMap<Long, WindowLoad>()
  /** Both the map and each immutable bucket snapshot are published under [stateLock]. */
  private val buckets = HashMap<Long, List<DanmakuEvent>>()
  private val eventIds = HashSet<String>()
  private val metricsCache = HashMap<String, DanmakuRenderMetrics>()
  private val canvases = mutableListOf<WeakReference<DanmakuCanvasRuntime>>()
  private var lastWindowStartMs: Long? = null

  @Volatile var generation: Long = 0L
    private set
  @Volatile var publicationRevision: Long = 0L
    private set
  @Volatile var isClosed: Boolean = false
    private set

  fun registerCanvas(runtime: DanmakuCanvasRuntime) {
    synchronized(stateLock) {
      if (isClosed) return
      canvases.removeAll { it.get() == null || it.get() === runtime }
      canvases.add(WeakReference(runtime))
    }
  }

  /** Live one-line status; failures are distinct from successfully loaded empty windows. */
  fun debugSummary(): String = synchronized(stateLock) {
    "windows " + windows.values.count { it.state == WindowState.LOADED } +
        "|last " + (lastWindowStartMs ?: "-") +
        " | loading " + windows.values.count { it.state == WindowState.LOADING } +
        " | failed " + windows.values.count { it.state == WindowState.FAILED } +
        " | retryable " + windows.values.count {
          it.state == WindowState.FAILED && it.attempt < MAX_WINDOW_ATTEMPTS && it.retryAtMs != null
        } +
        " | recovery waiting " + windows.values.count {
          it.state == WindowState.FAILED && it.attempt >= MAX_WINDOW_ATTEMPTS && it.retryAtMs != null
        } +
        " | danmaku " + eventIds.size +
        " | canvas " + canvases.count { it.get() != null } +
        if (isClosed) " | closed" else ""
  }

  fun metricsFor(event: DanmakuEvent): DanmakuRenderMetrics = synchronized(stateLock) {
    val scale = event.styleOverride?.fontScale?.coerceIn(0.6f, 2.5f) ?: 1f
    if (isClosed) measure(event, scale)
    else metricsCache.getOrPut(event.id) { measure(event, scale) }
  }

  /** A stable read-only snapshot; later loads, resets and closes never mutate a returned list. */
  fun eventsInBucket(bucketIndex: Long): List<DanmakuEvent> = synchronized(stateLock) {
    buckets[bucketIndex].orEmpty()
  }

  /** Loads the current window and, in its last fifth (at most 60s), prefetches the next one. */
  fun ensureWindowLoaded(progressMs: Long) {
    val positionMs = progressMs.coerceAtLeast(0L)
    val startMs = windowStartFor(positionMs)
    loadWindow(startMs)
    val leadMs = minOf(PREFETCH_LEAD_MS, (windowDurationMs / 5L).coerceAtLeast(1L))
    if (positionMs - startMs >= windowDurationMs - leadMs &&
        startMs <= Long.MAX_VALUE - windowDurationMs) {
      loadWindow(startMs + windowDurationMs)
    }
  }

  /** Called by a visible playing canvas. Never reopen a successful empty window or retry a prefetch. */
  fun recoverCurrentWindow(positionMs: Long) {
    loadWindow(windowStartFor(positionMs.coerceAtLeast(0L)), recover = true)
  }

  /** Compatibility name only: window indexing and duration remain provider-neutral. */
  fun ensureSegmentLoaded(progressMs: Long) = ensureWindowLoaded(progressMs)

  /** Covers a canvas's bounded admission/lookback range, including any crossed window boundaries. */
  fun ensureWindowsLoaded(startMs: Long, endInclusiveMs: Long) {
    val first = startMs.coerceAtLeast(0L)
    val last = endInclusiveMs.coerceAtLeast(0L)
    if (first > last) return
    require(last - first <= maxOf(LOOKBACK_MS, SEEK_RESET_THRESHOLD_MS)) {
      "Canvas admission ranges must not exceed the seek/lookback horizon"
    }
    var windowStart = windowStartFor(first)
    val lastWindowStart = windowStartFor(last)
    while (true) {
      loadWindow(windowStart)
      if (windowStart == lastWindowStart || windowStart > Long.MAX_VALUE - windowDurationMs) return
      windowStart += windowDurationMs
    }
  }

  /** Explicitly clears data and retry budgets for the same media; closed streams stay closed. */
  fun reset() {
    synchronized(stateLock) {
      if (isClosed) return
      generation++
      clearCache()
    }
  }

  /** Terminal media-owner cleanup. Does not shut down the shared/injected executor. */
  override fun close() {
    synchronized(stateLock) {
      if (isClosed) return
      isClosed = true
      generation++
      clearCache()
      canvases.clear()
    }
  }

  private fun clearCache() {
    windows.clear()
    buckets.clear()
    eventIds.clear()
    metricsCache.clear()
    lastWindowStartMs = null
  }

  private fun windowStartFor(positionMs: Long): Long = positionMs - positionMs % windowDurationMs

  private fun loadWindow(startMs: Long, recover: Boolean = false) {
    // A full half-open window must have a representable end; never wrap into negative timestamps.
    if (startMs > Long.MAX_VALUE - windowDurationMs) return
    val request = synchronized(stateLock) {
      if (isClosed) return
      val previous = windows[startMs]
      if (!canLoad(previous, recover)) return
      WindowLoad(generation, (previous?.attempt ?: 0) + 1).also { windows[startMs] = it }
    }
    if (recover) danmakuLog("recover window start=$startMs attempt=${request.attempt}")
    val endExclusiveMs = startMs + windowDurationMs
    try {
      executor.execute {
        synchronized(stateLock) {
          if (!isCurrentLoad(startMs, request)) return@execute
          request.startedAtMs = monotonicTimeMs()
        }
        try {
          // Prepare a copy off the draw thread. Ignore out-of-window rows before deduplicating so
          // an overbroad provider response cannot steal an ID from its actual owning window.
          val events = source.loadWindow(startMs, endExclusiveMs)
              .filter { it.startMs >= startMs && it.startMs < endExclusiveMs }
              .distinctBy { it.id }
              .sortedBy { it.startMs }
          synchronized(stateLock) {
            if (!isCurrentLoad(startMs, request)) return@execute
            val accepted = events.filter { eventIds.add(it.id) }
            for ((bucket, additions) in accepted.groupBy { it.startMs / 100L }) {
              val merged = ArrayList(buckets[bucket].orEmpty())
              merged.addAll(additions)
              merged.sortBy { it.startMs }
              buckets[bucket] = Collections.unmodifiableList(merged)
            }
            request.state = WindowState.LOADED
            lastWindowStartMs = startMs
            publicationRevision++
          }
        } catch (error: Exception) {
          failWindow(startMs, request, error)
        }
      }
    } catch (error: Exception) {
      // Executor rejection consumes this attempt too and uses the same bounded backoff gate.
      failWindow(startMs, request, error)
    }
  }

  private fun canLoad(previous: WindowLoad?, recover: Boolean): Boolean {
    if (previous == null) return !recover
    val attemptLimit = if (recover) MAX_ATTEMPTS_WITH_RECOVERY else MAX_WINDOW_ATTEMPTS
    if (previous.attempt >= attemptLimit) return false
    return when (previous.state) {
      WindowState.LOADED -> false
      WindowState.FAILED -> {
        if (recover && previous.attempt < MAX_WINDOW_ATTEMPTS) return false
        previous.retryAtMs?.let { monotonicTimeMs() >= it } == true
      }
      WindowState.LOADING -> recover && previous.startedAtMs?.let { started ->
        started <= Long.MAX_VALUE - STALLED_WINDOW_LOAD_MS &&
            monotonicTimeMs() >= started + STALLED_WINDOW_LOAD_MS
      } == true
    }
  }

  private fun isCurrentLoad(startMs: Long, request: WindowLoad): Boolean = synchronized(stateLock) {
    !isClosed && generation == request.generation && windows[startMs] === request &&
        request.state == WindowState.LOADING
  }

  private fun failWindow(startMs: Long, request: WindowLoad, error: Exception) {
    if (error is InterruptedException) Thread.currentThread().interrupt()
    synchronized(stateLock) {
      if (!isCurrentLoad(startMs, request)) return
      // Ordinary demand retries at 1s/2s. The visible playback watchdog may retry at 15s/30s.
      // Later lookups admit only a due attempt. No retry timer or sleeping network worker.
      val delayMs = when {
        request.attempt < MAX_WINDOW_ATTEMPTS -> RETRY_BASE_DELAY_MS shl (request.attempt - 1)
        request.attempt < MAX_ATTEMPTS_WITH_RECOVERY -> RECOVERY_BASE_DELAY_MS shl (request.attempt - MAX_WINDOW_ATTEMPTS)
        else -> null
      }
      val nowMs = monotonicTimeMs()
      request.retryAtMs = delayMs?.takeIf { nowMs <= Long.MAX_VALUE - it }?.let { nowMs + it }
      request.state = WindowState.FAILED
    }
    danmakuLog("window start=" + startMs + " attempt=" + request.attempt +
        " failed: " + error.javaClass.simpleName)
  }

  companion object {
    // Lazily allocated per thread: multiple sources/canvases must not share mutable Android Paint.
    // JVM tests inject measure and never instantiate Paint.
    private val paint = ThreadLocal<Paint>()
    val defaultMeasure: (DanmakuEvent, Float) -> DanmakuRenderMetrics = { event, scale ->
      val p = paint.get() ?: Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = DANMAKU_TEXT_SIZE_PX
      }.also { paint.set(it) }
      DanmakuRenderMetrics(
          textWidthPx = p.measureText(event.text) * scale,
          fontScale = scale,
          textColorArgb = (event.styleOverride?.textColorArgb ?: 0xFFFFFFFFL).toInt(),
          outlineWidthPx = DANMAKU_OUTLINE_WIDTH_PX * scale,
      )
    }
  }
}

/**
 * Per-canvas active-set scheduler. Each canvas maintains its own lanes and a recycled object pool,
 * advancing [active] on the flight clock and pulling new events from the shared [DanmakuStreamSource].
 * Lane admission bounds on-screen count and prevents overlap (drops surplus/hot barrage).
 */
internal class DanmakuCanvasRuntime(
    private val source: DanmakuStreamSource,
    val config: DanmakuRenderConfig = DanmakuRenderConfig.DEFAULT,
) {
  val active = ArrayList<ActiveDanmaku>()
  val activeCount: Int get() = active.size

  init {
    source.registerCanvas(this)
  }
  private val pool = ArrayDeque<ActiveDanmaku>()
  private val scrollingFreeAt = LongArray(config.scrollingLaneCount)
  private val topFreeAt = LongArray(config.fixedLaneCount)
  private val bottomFreeAt = LongArray(config.fixedLaneCount)
  /** Keep recently seen IDs through the late-arrival horizon, even after a short-lived item retires. */
  private val seenIds = HashMap<String, Long>()
  private var lastPositionMs = Long.MIN_VALUE
  private var lastSourceGeneration = source.generation
  private var lastPublicationRevision = source.publicationRevision

  private var nextSideParity = 0

  /** Media position controls admission and seeks. Flight time controls position and lifetime. */
  fun advance(positionMs: Long, flightTimeMs: Long, distributeScrollingLanes: Boolean = false) {
    val sourceGeneration = source.generation
    if (source.isClosed) {
      resetActive()
      lastPositionMs = Long.MIN_VALUE
      return
    }
    if (sourceGeneration != lastSourceGeneration) {
      resetActive()
      lastPositionMs = Long.MIN_VALUE
      lastSourceGeneration = sourceGeneration
    }
    val nowMs = positionMs.coerceAtLeast(0L)
    // A small backward seek also needs lookback; comparing a signed non-negative delta avoids
    // abs(Long.MIN_VALUE) and timestamp-subtraction overflow.
    val firstFrame = lastPositionMs == Long.MIN_VALUE
    val seek = !firstFrame &&
        (nowMs < lastPositionMs || nowMs - lastPositionMs > SEEK_RESET_THRESHOLD_MS)
    if (seek) resetActive()
    val lookbackStart = (nowMs - LOOKBACK_MS).coerceAtLeast(0L)
    val admissionStart = if (firstFrame || seek) lookbackStart else lastPositionMs

    source.ensureWindowLoaded(nowMs)
    // A seek just past a boundary also needs previous windows, even when they are shorter than
    // the lookback interval. Normal ticks span at most the seek threshold (2s).
    source.ensureWindowsLoaded(admissionStart, nowMs)
    val publicationRevision = source.publicationRevision
    // Asynchronous arrivals get one bounded catch-up scan. Comments older than the lookback
    // horizon are not replayed as a burst after a slow request.
    val windowStart = if (publicationRevision != lastPublicationRevision) {
      minOf(admissionStart, lookbackStart)
    } else admissionStart
    if (windowStart < admissionStart) source.ensureWindowsLoaded(windowStart, nowMs)
    lastPositionMs = nowMs
    lastPublicationRevision = publicationRevision
    retireExpired(flightTimeMs)
    val oldestSeenMs = minOf(windowStart, lookbackStart)
    seenIds.entries.removeAll { it.value < oldestSeenMs }

    val firstBucket = windowStart / 100L
    val lastBucketIndex = nowMs / 100L
    var bucket = firstBucket
    while (bucket <= lastBucketIndex) {
      for (event in source.eventsInBucket(bucket)) {
        if (event.startMs in windowStart..nowMs && seenIds.putIfAbsent(event.id, event.startMs) == null) {
          admit(event, flightTimeMs, distributeScrollingLanes)
        }
      }
      bucket++
    }
    // A reset/close racing this frame must not leave comments from the old cache generation.
    if (source.isClosed || source.generation != sourceGeneration) {
      resetActive()
      lastPositionMs = Long.MIN_VALUE
    }
  }

  private fun resetActive() {
    pool.addAll(active)
    active.clear()
    seenIds.clear()
    nextSideParity = 0
    scrollingFreeAt.fill(0L)
    topFreeAt.fill(0L)
    bottomFreeAt.fill(0L)
  }

  private fun admit(event: DanmakuEvent, nowMs: Long, distributeScrollingLanes: Boolean) {
    if (config.weightThreshold > 0 &&
        event.weight != DanmakuEvent.WEIGHT_UNKNOWN &&
        event.weight < config.weightThreshold) {
      return
    }
    val duration =
        if (event.laneFamily == DanmakuLaneFamily.SCROLLING) config.scrollingDurationMs else config.fixedDurationMs
    val metrics = source.metricsFor(event)
    val chosen = pickLane(event, nowMs, distributeScrollingLanes) ?: return
    if (distributeScrollingLanes && event.laneFamily == DanmakuLaneFamily.SCROLLING) {
      nextSideParity = (chosen.second + 1) % 2
    }
    // Lane stays occupied while the item crosses plus an entry gap so the next comment cannot spawn
    // on top of it (keeps scrolling lanes non-overlapping). Fixed lanes use their dwell duration.
    val entryGap = if (event.laneFamily == DanmakuLaneFamily.SCROLLING) config.scrollingDurationMs / 4L else 0L
    // Lane is blocked (for the next item) until the occupant clears the entry edge; the item
    // itself retires from the active set after just its crossing/dwell window.
    chosen.first[chosen.second] = nowMs + duration + entryGap
    val item = pool.removeLastOrNull() ?: ActiveDanmaku()
    item.event = event
    item.metrics = metrics
    item.lane = chosen.second
    item.family = event.laneFamily
    item.expiresAtMs = nowMs + duration
    item.startTickMs = nowMs
    active.add(item)
  }

  /** Returns the lane array + chosen lane, or null when admission rejects (no free lane). */
  private fun pickLane(
      event: DanmakuEvent,
      nowMs: Long,
      distributeScrollingLanes: Boolean,
  ): Pair<LongArray, Int>? {
    when (event.laneFamily) {
      DanmakuLaneFamily.SCROLLING -> {
        // A lane is free when its occupant has cleared the entry edge (empty lanes hold 0 and are
        // always eligible). The occupant sets freeAt with an entry gap already baked in.
        // A sparse feed still uses both sides, and each side retains its own collision-free rows.
        val preferred = if (distributeScrollingLanes) {
          scrollingFreeAt.indices.firstOrNull { it % 2 == nextSideParity && scrollingFreeAt[it] <= nowMs }
        } else null
        val free = preferred ?: scrollingFreeAt.indexOfFirstOrNull { it <= nowMs }
        if (free != null) return scrollingFreeAt to free
        return if (config.rejectWhenNoFreeLane) null
        else leastBusy(scrollingFreeAt).takeIf { it >= 0 }?.let { scrollingFreeAt to it }
      }
      DanmakuLaneFamily.TOP_FIXED -> {
        val free = topFreeAt.indexOfFirstOrNull { it <= nowMs }
        if (free != null) return topFreeAt to free
        return if (config.rejectWhenNoFreeLane) null
        else leastBusy(topFreeAt).takeIf { it >= 0 }?.let { topFreeAt to it }
      }
      DanmakuLaneFamily.BOTTOM_FIXED -> {
        val free = bottomFreeAt.indexOfFirstOrNull { it <= nowMs }
        if (free != null) return bottomFreeAt to free
        return if (config.rejectWhenNoFreeLane) null
        else leastBusy(bottomFreeAt).takeIf { it >= 0 }?.let { bottomFreeAt to it }
      }
    }
  }

  private fun leastBusy(freeAt: LongArray): Int = freeAt.indices.minByOrNull { freeAt[it] } ?: -1

  private fun retireExpired(flightTimeMs: Long) {
    var write = 0
    for (read in active.indices) {
      val item = active[read]
      if (flightTimeMs <= item.expiresAtMs) {
        if (write != read) active[write] = item
        write++
      } else {
        pool.addLast(item)
      }
    }
    while (active.size > write) active.removeAt(active.size - 1)
  }
}

private inline fun LongArray.indexOfFirstOrNull(predicate: (Long) -> Boolean): Int? {
  for (index in indices) if (predicate(this[index])) return index
  return null
}

/** Logs on-device; harmlessly no-ops under JVM unit tests where android.util.Log is unmocked. */
private fun danmakuLog(message: String) {
  runCatching { Log.i("ViriViriDanmaku", message) }
}
