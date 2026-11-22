package com.m0e_n00b.viriviri

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.BundledExtractorsAdapter
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.IOException
import kotlin.math.abs
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers

/** Read presentation timestamps in display order, even when samples are stored in decode order. */
internal class VideoFrameIndex(
    private val context: Context,
    private val source: PlaybackSource.Progressive,
) {
  private var window = FrameWindow(emptyList(), startsAtBeginning = false, endsAtEnd = false)
  private var usePlatformExtractor = false

  suspend fun step(currentUs: Long, offset: Int): FrameStepTarget? {
    val index = matchingVideoFrameIndex(window.timestamps, currentUs)
    window.target(index, offset)?.let { return it }
    window = try {
      runInterruptible(Dispatchers.IO) {
        var lookBehindUs = if (offset < -1) 4_000_000L else 0L
        fun load(): FrameWindow {
          if (!usePlatformExtractor) {
            try {
              return readWindow(currentUs, offset, lookBehindUs)
            } catch (failure: IOException) {
              if (Uri.parse(source.uri).scheme !in listOf("http", "https")) throw failure
              android.util.Log.w("PancakeFrameStep", "Index reader: ${failure.javaClass.simpleName}; trying MediaExtractor")
            }
          }
          return readPlatformWindow(currentUs, offset, lookBehindUs).also { usePlatformExtractor = true }
        }
        var loaded = load()
        while (offset < 0 && !loaded.startsAtBeginning &&
            matchingVideoFrameIndex(loaded.timestamps, currentUs) in 0 until -offset) {
          lookBehindUs = if (lookBehindUs == 0L) 4_000_000L else lookBehindUs * 2
          loaded = load()
        }
        loaded
      }
    } catch (failure: IOException) {
      throw IOException("无法读取当前片源的帧索引", failure)
    }
    val currentIndex = matchingVideoFrameIndex(window.timestamps, currentUs)
    if (currentIndex < 0) throw IOException("无法将当前画面与片源帧对齐")
    return window.target(currentIndex, offset)
  }

  private fun readPlatformWindow(currentUs: Long, offset: Int, lookBehindUs: Long): FrameWindow {
    val extractor = MediaExtractor()
    try {
      extractor.setDataSource(source.uri, source.headers)
      val track = (0 until extractor.trackCount).singleOrNull {
        extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
      } ?: throw IOException("无法确定视频轨道")
      extractor.selectTrack(track)
      val firstUs = extractor.sampleTime
      extractor.seekTo((currentUs - lookBehindUs - FRAME_TIMESTAMP_TOLERANCE_US - 1).coerceAtLeast(0L),
          MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
      val startsAtBeginning = extractor.sampleTime == firstUs
      val times = sortedSetOf<Long>()
      var following = 0
      var syncs = 0
      repeat(24_000) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val time = extractor.sampleTime
        if (time < 0) return FrameWindow(times.toList(), startsAtBeginning, true)
        if (time > currentUs && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0 &&
            following >= offset.coerceAtLeast(1) && ++syncs >= 2) {
          return FrameWindow(times.toList(), startsAtBeginning, false)
        }
        if (times.add(time) && time > currentUs) following++
        if (!extractor.advance()) return FrameWindow(times.toList(), startsAtBeginning, true)
      }
      throw IOException("读取逐帧时间戳超出范围")
    } finally {
      extractor.release()
    }
  }

  private fun readWindow(currentUs: Long, offset: Int, lookBehindUs: Long): FrameWindow {
    val uri = Uri.parse(source.uri)
    val data = progressiveDataSourceFactory(context, source).createDataSource()
    val extractor = BundledExtractorsAdapter(DefaultExtractorsFactory())
    val output = FrameWindowOutput(currentUs, offset.coerceAtLeast(1))
    val nextPosition = PositionHolder()
    var inputOpen = false
    fun open(position: Long) {
      if (inputOpen) data.close()
      inputOpen = true
      val remainingBytes = data.open(DataSpec.Builder().setUri(uri).setPosition(position).build())
      val endPosition = if (remainingBytes == C.LENGTH_UNSET.toLong()) remainingBytes else position + remainingBytes
      extractor.init(data, data.uri ?: uri, data.responseHeaders, position, endPosition, output)
    }
    try {
      open(0L)
      var startedWindow = false
      var startsAtBeginning = true
      repeat(24_000) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val result = extractor.read(nextPosition)
        val map = output.seekMap
        if (!startedWindow && map != null && map.isSeekable) {
          // Include the preceding GOP when the current frame is itself a keyframe.
          val startUs = (currentUs - lookBehindUs - FRAME_TIMESTAMP_TOLERANCE_US - 1).coerceAtLeast(0)
          val seekPoint = map.getSeekPoints(startUs).first
          startsAtBeginning = seekPoint == map.getSeekPoints(0L).first
          output.resetSamples()
          open(seekPoint.position)
          extractor.seek(seekPoint.position, seekPoint.timeUs)
          startedWindow = true
        } else {
          when (result) {
            Extractor.RESULT_END_OF_INPUT -> return FrameWindow(output.frames(), startsAtBeginning, endsAtEnd = true)
            Extractor.RESULT_SEEK -> open(nextPosition.position)
          }
          if (output.complete) return FrameWindow(output.frames(), startsAtBeginning, endsAtEnd = false)
        }
      }
      throw IOException("读取逐帧时间戳超出范围")
    } finally {
      try {
        if (inputOpen) data.close()
      } finally {
        extractor.release()
      }
    }
  }
}

internal data class FrameStepTarget(val timeUs: Long, val delta: Int)

internal data class FrameWindow(
    val timestamps: List<Long>,
    val startsAtBeginning: Boolean,
    val endsAtEnd: Boolean,
) {
  fun target(index: Int, offset: Int): FrameStepTarget? {
    if (index < 0) return null
    val destination = index + offset
    val bounded = when {
      destination < 0 && startsAtBeginning -> 0
      destination > timestamps.lastIndex && endsAtEnd -> timestamps.lastIndex
      else -> destination
    }
    return if (bounded == index) null else timestamps.getOrNull(bounded)?.let { FrameStepTarget(it, bounded - index) }
  }
}

private class FrameWindowOutput(private val currentUs: Long, private val minimumFollowingFrames: Int) : ExtractorOutput {
  private val discarded = DiscardingTrackOutput()
  private val timestamps = sortedSetOf<Long>()
  private val videoTracks = mutableSetOf<Int>()
  private var laterSyncSamples = 0
  private var followingFrames = 0
  var seekMap: SeekMap? = null
    private set
  val complete get() = laterSyncSamples >= 2

  override fun seekMap(seekMap: SeekMap) { this.seekMap = seekMap }
  override fun endTracks() = Unit

  override fun track(id: Int, type: Int): TrackOutput {
    if (type != C.TRACK_TYPE_VIDEO) return discarded
    videoTracks += id
    return object : TrackOutput by discarded {
      override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        if (followingFrames >= minimumFollowingFrames && timeUs > currentUs && flags and C.BUFFER_FLAG_KEY_FRAME != 0) {
          laterSyncSamples++
        }
        if (timeUs >= 0 && !complete && timestamps.add(timeUs) && timeUs > currentUs) followingFrames++
      }
    }
  }

  fun resetSamples() {
    timestamps.clear()
    laterSyncSamples = 0
    followingFrames = 0
  }

  fun frames(): List<Long> {
    if (videoTracks.size != 1) throw IOException("当前片源无法确定唯一的视频轨道")
    return timestamps.toList()
  }
}

internal fun adjacentVideoFrame(presentationTimesUs: List<Long>, currentUs: Long, direction: Int): Long? {
  val index = matchingVideoFrameIndex(presentationTimesUs, currentUs)
  return FrameWindow(presentationTimesUs, startsAtBeginning = false, endsAtEnd = false).target(index, direction)?.timeUs
}

// Keep sub-millisecond rounding away from the requested frame's lower boundary.
internal const val FRAME_TIMESTAMP_TOLERANCE_US = 2L

internal fun videoFrameSeekPositionMs(presentationTimeUs: Long): Long =
    (presentationTimeUs - FRAME_TIMESTAMP_TOLERANCE_US).coerceAtLeast(0L) / 1_000

internal fun sameVideoFrameTime(firstUs: Long, secondUs: Long): Boolean =
    abs(firstUs - secondUs) <= FRAME_TIMESTAMP_TOLERANCE_US

private fun matchingVideoFrameIndex(timesUs: List<Long>, currentUs: Long): Int {
  val found = timesUs.binarySearch(currentUs)
  if (found >= 0) return found
  val insertionPoint = -found - 1
  return listOf(insertionPoint - 1, insertionPoint)
      .filter { it in timesUs.indices && sameVideoFrameTime(timesUs[it], currentUs) }
      .minByOrNull { abs(timesUs[it] - currentUs) } ?: -1
}
