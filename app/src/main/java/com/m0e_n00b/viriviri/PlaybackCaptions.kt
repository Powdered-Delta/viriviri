package com.m0e_n00b.viriviri

import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.key
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext

internal data class TimedCaption(val startMs: Long, val endMs: Long, val text: String)

internal class CaptionTimeline(cues: List<TimedCaption>) {
  private val cues = cues.sortedBy { it.startMs }
  private val endBounds = this.cues.runningFold(0L) { bound, cue -> maxOf(bound, cue.endMs) }

  fun textAt(positionMs: Long): String {
    val start = endBounds.binarySearch { if (it <= positionMs) -1 else 1 }.let { -it - 2 }
    return cues.subList(start.coerceAtLeast(0), cues.size).asSequence().takeWhile { it.startMs <= positionMs }
        .filter { positionMs < it.endMs }.joinToString("\n") { it.text }
  }
}

internal sealed interface CaptionTrack {
  val label: String

  data class Embedded(override val label: String, val selection: TrackSelectionOverride) : CaptionTrack
  data class External(override val label: String, val load: () -> CaptionTimeline) : CaptionTrack
}

internal data class CaptionMenuItem(val label: String, val track: CaptionTrack?, val enabled: Boolean = true)

internal enum class CaptionCatalog { IDLE, LOADING, READY, FAILED }

internal data class CaptionMenuState(
    val embedded: List<CaptionTrack.Embedded> = emptyList(),
    val external: List<CaptionTrack.External> = emptyList(),
    val catalog: CaptionCatalog = CaptionCatalog.IDLE,
    val selected: CaptionTrack? = null,
    val pending: CaptionTrack.External? = null,
    val trackFailed: Boolean = false,
) {
  val tracks: List<CaptionTrack> get() = external + embedded
  val status: String?
    get() = when {
      pending != null -> "正在加载字幕…"
      trackFailed -> "字幕加载失败，可重新选择"
      catalog == CaptionCatalog.LOADING -> "正在查询字幕语言…"
      catalog == CaptionCatalog.FAILED -> "字幕列表加载失败"
      tracks.isEmpty() && catalog == CaptionCatalog.READY -> "当前视频没有可用字幕"
      else -> null
    }

  fun items(): List<CaptionMenuItem> = buildList {
    add(CaptionMenuItem("关闭", null))
    tracks.forEach { add(CaptionMenuItem(it.label, it)) }
    status?.let { add(CaptionMenuItem(it, null, enabled = false)) }
  }
}

internal class PlaybackCaptions(private val player: Player) {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var identity: MediaIdentity? = null
  private var catalogJob: Job? = null
  private var trackJob: Job? = null
  private val cache = mutableMapOf<CaptionTrack.External, CaptionTimeline>()
  private val mutableMenu = MutableStateFlow(CaptionMenuState())
  val menu = mutableMenu.asStateFlow()
  private val mutableTimeline = MutableStateFlow<CaptionTimeline?>(null)
  val timeline = mutableTimeline.asStateFlow()
  private val mutableEmbeddedText = MutableStateFlow("")
  val embeddedText = mutableEmbeddedText.asStateFlow()

  init {
    applyTrack(null)
    player.addListener(object : Player.Listener {
      override fun onTracksChanged(tracks: Tracks) {
        val embedded = tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.flatMap { group ->
          (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            val format = group.getTrackFormat(index)
            val label = format.label ?: format.language?.takeUnless { it == "und" }?.let {
              Locale.forLanguageTag(it).getDisplayName(Locale.SIMPLIFIED_CHINESE).ifBlank { it }
            } ?: "字幕轨 ${index + 1}"
            CaptionTrack.Embedded(label, TrackSelectionOverride(group.mediaTrackGroup, index))
          }
        }
        mutableMenu.value = mutableMenu.value.copy(embedded = embedded)
      }

      override fun onCues(cueGroup: CueGroup) {
        val selected = mutableMenu.value.selected
        if (selected is CaptionTrack.Embedded && player.currentTracks.groups.any {
              it.mediaTrackGroup == selected.selection.mediaTrackGroup && it.isTrackSelected(selected.selection.trackIndices.first())
            }) {
          mutableEmbeddedText.value = cueGroup.cues.mapNotNull { it.text }.joinToString("\n")
        }
      }
    })
  }

  fun close() {
    scope.cancel()
  }

  fun setMedia(identity: MediaIdentity?, force: Boolean = false) {
    if (!force && this.identity == identity) return
    this.identity = identity
    catalogJob?.cancel()
    trackJob?.cancel()
    cache.clear()
    mutableMenu.value = CaptionMenuState()
    applyTrack(null)
  }

  fun invalidateExternalTracks() {
    catalogJob?.cancel()
    trackJob?.cancel()
    if (mutableMenu.value.selected is CaptionTrack.External) applyTrack(null)
    cache.clear()
    mutableMenu.value = mutableMenu.value.copy(
        external = emptyList(), catalog = CaptionCatalog.IDLE, pending = null, trackFailed = false,
    )
  }

  fun loadCatalog(load: (MediaIdentity) -> List<CaptionTrack.External>) {
    val current = mutableMenu.value
    if (current.catalog == CaptionCatalog.LOADING || current.catalog == CaptionCatalog.READY) return
    val media = identity
    if (media == null) {
      mutableMenu.value = current.copy(catalog = CaptionCatalog.READY)
      return
    }
    mutableMenu.value = current.copy(catalog = CaptionCatalog.LOADING)
    catalogJob = scope.launch {
      try {
        val result = withContext(Dispatchers.IO) { load(media) }
        coroutineContext.ensureActive()
        mutableMenu.value = mutableMenu.value.copy(catalog = CaptionCatalog.READY, external = result)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        coroutineContext.ensureActive()
        mutableMenu.value = mutableMenu.value.copy(catalog = CaptionCatalog.FAILED)
      }
    }
  }

  fun select(track: CaptionTrack?) {
    val current = mutableMenu.value
    if (track != null && track !in current.tracks) return
    trackJob?.cancel()
    if (track !is CaptionTrack.External || track in cache) {
      applyTrack(track)
      return
    }

    mutableMenu.value = current.copy(pending = track, trackFailed = false)
    trackJob = scope.launch {
      try {
        val loaded = withContext(Dispatchers.IO) { track.load() }
        coroutineContext.ensureActive()
        cache[track] = loaded
        applyTrack(track)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        coroutineContext.ensureActive()
        mutableMenu.value = mutableMenu.value.copy(pending = null, trackFailed = true)
      }
    }
  }

  private fun applyTrack(track: CaptionTrack?) {
    mutableMenu.value = mutableMenu.value.copy(selected = track, pending = null, trackFailed = false)
    mutableEmbeddedText.value = ""
    mutableTimeline.value = (track as? CaptionTrack.External)?.let(cache::get)
    val parameters = player.trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, track !is CaptionTrack.Embedded)
        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
    if (track is CaptionTrack.Embedded) parameters.setOverrideForType(track.selection)
    player.trackSelectionParameters = parameters.build()
  }
}

@Composable
internal fun playbackCaptionText(session: PlayerSession): String {
  val timeline by session.captions.timeline.collectAsState()
  val embedded by session.captions.embeddedText.collectAsState()
  val active = timeline ?: return embedded
  return key(active) {
    produceState(active.textAt(session.player.currentPosition), session.player) {
      while (true) {
        value = active.textAt(session.player.currentPosition)
        delay(40)
      }
    }.value
  }
}
