package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.DanmakuEvent

/**
 * Danmaku for one immutable media identity. Create a new source when the video or part changes.
 *
 * [windowDurationMs] is stable for the source lifetime and must be in 100..3_600_000 milliseconds
 * (at least the stream's 100ms bucket resolution, at most one hour).
 * [loadWindow] runs on a worker executor and returns events in the millisecond half-open interval
 * `[startMs, endExclusiveMs)`. Window boundaries are non-negative multiples of [windowDurationMs].
 * Implementations own protocol-specific paging and must tolerate concurrent reads when the caller
 * supplies a multi-threaded executor. Reads may repeat after failure/reset. Failures should throw;
 * an empty list means the window was loaded successfully and contains no events. Event IDs must be stable
 * and unique within this media; repeated IDs are treated as the same comment.
 */
internal interface DanmakuDataSource {
  val windowDurationMs: Long

  fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent>
}

/** Explicit no-danmaku source: never resolves a media identity or performs network I/O. */
internal object EmptyDanmakuDataSource : DanmakuDataSource {
  override val windowDurationMs: Long = 10_000L

  override fun loadWindow(startMs: Long, endExclusiveMs: Long): List<DanmakuEvent> = emptyList()
}
