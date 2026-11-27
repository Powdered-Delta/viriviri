package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.SliderDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

private enum class PancakeOverlay { NONE, MENU, QUALITY, SPEED, VOLUME, RATIO, CAPTIONS, PLAYBACK_INFO, SEEK, PARTS, INTRO, FRAME, FRAME_HIDDEN }

@Composable
internal fun PancakeViewer(
    state: ViriViriUiState,
    app: ViriViriAppState,
    fullscreen: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    onMinimize: () -> Unit,
    onDetailBack: () -> Unit,
    onHome: () -> Unit,
    onReturnToImmersive: () -> Unit,
) {
  val player = app.playerSession.player
  val seekSeconds = state.playbackPreferences.seekSeconds
  val identity = state.selected?.identity
  var overlay by remember(identity) { mutableStateOf(PancakeOverlay.NONE) }
  var transportVisible by remember(identity, fullscreen) { mutableStateOf(true) }
  var seekPreview by remember(identity) { mutableStateOf<Long?>(null) }
  var position by remember(player) { mutableStateOf(player.currentPosition.coerceAtLeast(0)) }
  var duration by remember(player) { mutableStateOf(player.duration.coerceAtLeast(0)) }
  var seekable by remember(player) { mutableStateOf(player.isCurrentMediaItemSeekable) }
  var playbackState by remember(player) { mutableIntStateOf(player.playbackState) }
  var videoSize by remember(player) { mutableStateOf(player.videoSize) }
  var playing by remember(player) { mutableStateOf(player.playWhenReady) }
  var actuallyPlaying by remember(player) { mutableStateOf(player.isPlaying) }
  var interacting by remember { mutableStateOf(false) }
  var interactionTick by remember { mutableIntStateOf(0) }
  LaunchedEffect(identity, fullscreen, transportVisible, actuallyPlaying, overlay, seekPreview != null, interacting, interactionTick) {
    if (transportVisible && actuallyPlaying && overlay == PancakeOverlay.NONE && seekPreview == null && !interacting) {
      delay(3_000)
      transportVisible = false
    }
  }
  var speed by remember(player) { mutableStateOf(player.playbackParameters.speed) }
  var volume by remember(player) { mutableStateOf(player.volume) }
  val captionSession = app.playerSession.captions
  val captionMenu by captionSession.menu.collectAsState()
  val captionsEnabled = captionMenu.selected != null
  val danmakuVisible by app.playerSession.danmakuVisible.collectAsState()
  val hasDanmaku = app.supports(PlatformFeature.DANMAKU)
  var frameStep by remember(identity) { mutableStateOf(FrameStep()) }
  var frameSubtitles by remember(identity) { mutableStateOf(false) }
  var frameDanmaku by remember(identity) { mutableStateOf(false) }
  var frameDanmakuCreated by remember(identity) { mutableStateOf(false) }
  var fromMenu by remember { mutableStateOf(false) }
  val frameMode = overlay == PancakeOverlay.FRAME || overlay == PancakeOverlay.FRAME_HIDDEN
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val frameSource by app.playerSession.frameSource.collectAsState()
  var indexedSource by remember(player) { mutableStateOf<Pair<Long, VideoFrameIndex>?>(null) }
  val frameSignal = app.playerSession.renderedFrame
  val presentedFrame = remember { MutableStateFlow<PlayerSession.RenderedFrame?>(null) }
  val frame = if (frameMode) presentedFrame.collectAsState().value
      ?.takeIf { it.generation == state.appliedPlaybackGeneration } else null
  val screenshotLayers = rememberGraphicsLayer()
  var videoTexture by remember { mutableStateOf<TextureView?>(null) }
  var frameOperation by remember { mutableStateOf<Job?>(null) }
  var frameStatus by remember(identity) { mutableStateOf<String?>(null) }
  var frameOffset by remember(identity) { mutableStateOf<Int?>(0) }
  fun refresh() {
    position = player.currentPosition.coerceAtLeast(0)
    duration = player.duration.coerceAtLeast(0)
    seekable = player.isCurrentMediaItemSeekable
    playbackState = player.playbackState
    videoSize = player.videoSize
    actuallyPlaying = player.isPlaying
    playing = player.playWhenReady
    speed = player.playbackParameters.speed
    volume = player.volume
  }
  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onEvents(player: Player, events: Player.Events) = refresh()
    }
    player.addListener(listener)
    refresh()
    onDispose { player.removeListener(listener) }
  }
  LaunchedEffect(player) {
    while (true) {
      refresh()
      delay(250)
    }
  }

  val canSeek = duration > 0 && seekable && !state.isResolvingPlayback &&
      identity != null && state.appliedPlaybackIdentity == identity
  val canStepByTime = canSeek && !playing &&
      (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED)
  val canInspect = canStepByTime && frame != null
  fun seekTo(value: Long) {
    if (canSeek && app.state.value.selected?.identity == identity) player.seekTo(value.coerceIn(0, duration))
  }
  var pointerOverVideo by remember { mutableStateOf(false) }
  val activity = remember(context) {
    generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<PancakeActivity>().firstOrNull()
  }
  val seekByStick by rememberUpdatedState<(Int) -> Unit> { direction ->
    seekTo(player.currentPosition + direction * seekSeconds * 1_000L)
  }
  DisposableEffect(activity, pointerOverVideo, overlay, canSeek) {
    var held = 0
    val input: (Int, Int) -> Unit = { horizontal, vertical ->
      if (horizontal != 0 && horizontal != held && vertical == 0) seekByStick(horizontal)
      held = horizontal
    }
    if (pointerOverVideo && overlay == PancakeOverlay.NONE && canSeek) activity?.seekStickInput = input
    onDispose { if (activity?.seekStickInput === input) activity.seekStickInput = null }
  }
  fun seekPrecisely(value: Long) {
    val previousSeek = player.seekParameters
    player.setSeekParameters(SeekParameters.EXACT)
    try {
      player.seekTo(value)
    } finally {
      player.setSeekParameters(previousSeek)
    }
  }
  fun closeOverlay() {
    frameOperation?.cancel()
    frameOperation = null
    overlay = if (fromMenu && overlay != PancakeOverlay.MENU) PancakeOverlay.MENU else PancakeOverlay.NONE
    fromMenu = overlay == PancakeOverlay.MENU
    seekPreview = null
  }
  fun dismissSelect() {
    fromMenu = false
    closeOverlay()
  }
  fun beginFrameMode() {
    player.pause()
    app.hideEngagement(); onFullscreenChange(true)
    frameStep = FrameStep()
    frameOffset = 0
    frameStatus = null
    frameSubtitles = captionsEnabled
    frameDanmaku = danmakuVisible
    frameDanmakuCreated = danmakuVisible
    fromMenu = false
    overlay = PancakeOverlay.FRAME
  }
  val speedOptions: @Composable () -> Unit = {
    PancakeOption(stringResource(R.string.playback_frame_mode), icon = Icons.Default.SlowMotionVideo, enabled = canSeek, onClick = ::beginFrameMode)
    state.playbackPreferences.speeds.forEach { option ->
      PancakeOption(PlaybackSpeedControl.label(option), selected = option == speed) {
        player.playbackParameters = player.playbackParameters.withSpeed(option)
        dismissSelect()
      }
    }
  }
  fun openCaptions() {
    overlay = PancakeOverlay.CAPTIONS
  }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(identity, overlay == PancakeOverlay.CAPTIONS, captionMenu.account) {
    if (overlay == PancakeOverlay.CAPTIONS) app.loadCaptionTracks(identity)
  }
  val captionOptions: @Composable () -> Unit = {
    val renderedMenu = captionMenu
    renderedMenu.items().forEach { item ->
      PancakeOption(item.label, selected = item.isSelected(renderedMenu.selected), enabled = item.enabled) {
        if (item.fetchWithAccount) {
          if (overlay == PancakeOverlay.CAPTIONS && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            app.loadCaptionTracks(identity, accountRetryFrom = renderedMenu)
          }
        } else {
          captionSession.select(item.track)
        }
      }
    }
  }
  val qualityOptions: @Composable () -> Unit = {
    PancakeQualityOptions(state.playbackQuality) {
      app.selectPlaybackQuality(it)
      dismissSelect()
    }
  }
  fun stepFrame(direction: Int) {
    if (frameOperation != null) return
    val step = frameStep
    val latestState = app.state.value
    val generation = latestState.appliedPlaybackGeneration
    val current = presentedFrame.value?.takeIf { it.generation == generation }
    android.util.Log.d("PancakeFrameStep", "Requested ${direction * step.amount} ${step.unit} at ${player.currentPosition}ms")
    val selectedIdentity = latestState.selected?.identity
    val durationMs = player.duration
    val source = app.playerSession.frameSource.value
    val unavailable = when {
      selectedIdentity == null || selectedIdentity != identity ||
          latestState.appliedPlaybackIdentity != selectedIdentity -> context.getString(R.string.frame_video_changed)
      latestState.isResolvingPlayback || current == null -> context.getString(R.string.frame_waiting_quality_without_ellipsis)
      player.playWhenReady -> context.getString(R.string.frame_pause_first)
      player.playbackState != Player.STATE_READY && player.playbackState != Player.STATE_ENDED -> context.getString(R.string.frame_buffering)
      durationMs <= 0 || !player.isCurrentMediaItemSeekable -> context.getString(R.string.frame_seek_unavailable)
      step.unit == FrameStepUnit.FRAMES && source == null -> context.getString(R.string.frame_stepping_unavailable)
      else -> null
    }
    if (unavailable != null) {
      frameStatus = unavailable
      return
    }
    val index = if (step.unit == FrameStepUnit.FRAMES && source != null) {
      indexedSource?.takeIf { it.first == generation }?.second
          ?: VideoFrameIndex(context.applicationContext, source).also { indexedSource = generation to it }
    } else null
    val operation = scope.launch(start = CoroutineStart.LAZY) {
      try {
        val target = if (step.unit == FrameStepUnit.FRAMES) {
          val frameTimeUs = checkNotNull(current).presentationTimeUs
          withTimeoutOrNull(8_000) {
            checkNotNull(index).step(frameTimeUs, direction * step.amount)
                ?: throw IOException(if (direction < 0) context.getString(R.string.frame_first) else context.getString(R.string.frame_last))
          } ?: throw IOException(context.getString(R.string.frame_index_timeout))
        } else null
        val playback = app.state.value
        if (playback.appliedPlaybackGeneration != generation || playback.isResolvingPlayback ||
            playback.selected?.identity != selectedIdentity || player.playWhenReady) {
          throw IOException(context.getString(R.string.frame_playback_changed))
        }
        val beforeSeek = presentedFrame.value
        if (target != null && (beforeSeek?.generation != generation ||
            !sameVideoFrameTime(beforeSeek.presentationTimeUs, checkNotNull(current).presentationTimeUs))) {
          throw IOException(context.getString(R.string.frame_picture_changed))
        }
        val positionMs = if (target == null) {
          val playbackPosition = player.currentPosition
          (playbackPosition + direction * step.amount * 1_000L).coerceIn(0L, durationMs).also {
            if (it == playbackPosition) throw IOException(if (direction < 0) context.getString(R.string.frame_start) else context.getString(R.string.frame_end))
          }
        } else videoFrameSeekPositionMs(target.timeUs)
        if (target == null) frameOffset = null
        suspend fun awaitFrame(previous: PlayerSession.RenderedFrame?, timeoutMs: Long) =
            withTimeoutOrNull(timeoutMs) {
              presentedFrame.first { next ->
                next != null && next !== previous && next.generation == generation &&
                    (target == null || sameVideoFrameTime(next.presentationTimeUs, target.timeUs))
              }
            }

        // Media3 can skip an in-place seek when the requested position equals its current millisecond.
        val sameSeekPosition = target != null && positionMs == player.currentPosition &&
            player.playbackState == Player.STATE_READY
        var result = if (sameSeekPosition) null else {
          seekPrecisely(positionMs)
          awaitFrame(beforeSeek, if (target == null) 5_000L else 2_000L)
        }
        if (result == null && target != null) {
          val active = app.state.value
          if (active.appliedPlaybackGeneration == generation && active.selected?.identity == identity &&
              !active.isResolvingPlayback && player.playerError == null && !player.playWhenReady) {
            val previous = presentedFrame.value
            if (previous?.generation == generation && sameVideoFrameTime(previous.presentationTimeUs, target.timeUs)) {
              result = previous
            } else {
              android.util.Log.d("PancakeFrameStep",
                  "Reprepare at ${positionMs}ms for target ${target.timeUs}us, presented ${previous?.presentationTimeUs}us")
              if (app.playerSession.repreparePausedSource(positionMs)) result = awaitFrame(previous, 5_000L)
            }
          }
        }
        if (result == null) {
          frameOffset = null
          throw IOException(if (target == null) context.getString(R.string.frame_seek_no_frame) else context.getString(R.string.frame_display_failed))
        }
        if (target != null) frameOffset = frameOffset?.plus(target.delta)
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (failure: IOException) {
        frameStatus = failure.message ?: context.getString(R.string.frame_position_failed)
        android.util.Log.w("PancakeFrameStep", frameStatus.orEmpty())
      } catch (failure: RuntimeException) {
        frameStatus = context.getString(R.string.frame_step_failed)
        android.util.Log.w("PancakeFrameStep", "Playback step failed", failure)
      } finally {
        if (frameOperation === coroutineContext[Job]) frameOperation = null
      }
    }
    frameStatus = null
    frameOperation = operation
    operation.start()
  }
  fun exportFrame(share: Boolean) {
    if (!canInspect || frameOperation != null || videoSize.width <= 0 || videoSize.height <= 0) return
    val texture = videoTexture ?: return
    val width = (videoSize.width * videoSize.pixelWidthHeightRatio).roundToInt().coerceAtLeast(1)
    val height = videoSize.height
    val viewportWidth = texture.width
    val viewportHeight = texture.height
    val videoBounds = RectF(0f, 0f, viewportWidth.toFloat(), viewportHeight.toFloat())
    texture.getTransform(null).mapRect(videoBounds)
    val operation = scope.launch(start = CoroutineStart.LAZY) {
      try {
        val captured = texture.getBitmap(width, height) ?: throw IOException(context.getString(R.string.frame_picture_unready))
        val bitmap = if (captured.config == Bitmap.Config.ARGB_8888 && captured.isMutable) captured else {
          try {
            captured.copy(Bitmap.Config.ARGB_8888, true) ?: throw IOException(context.getString(R.string.frame_picture_unreadable))
          } finally {
            captured.recycle()
          }
        }
        try {
          if (frameSubtitles || frameDanmaku) {
            if (videoBounds.isEmpty) throw IOException(context.getString(R.string.frame_picture_unready))
            val layer = screenshotLayers.toImageBitmap().asAndroidBitmap()
            val readable = if (layer.config == Bitmap.Config.HARDWARE) {
              layer.copy(Bitmap.Config.ARGB_8888, false) ?: throw IOException(context.getString(R.string.frame_overlays_unreadable))
            } else layer
            try {
              // PlayerOutput and the overlay share the same viewport. Clip in that
              // coordinate space and use one scale for both axes to preserve glyph shape.
              val scale = minOf(width / videoBounds.width(), height / videoBounds.height())
              Canvas(bitmap).apply {
                translate(width / 2f, height / 2f)
                scale(scale, scale)
                translate(-videoBounds.centerX(), -videoBounds.centerY())
                clipRect(videoBounds)
                drawBitmap(readable, null, RectF(0f, 0f, viewportWidth.toFloat(), viewportHeight.toFloat()),
                    Paint(Paint.FILTER_BITMAP_FLAG))
              }
            } finally {
              if (readable !== layer) readable.recycle()
              layer.recycle()
            }
          }
          val chooser = runInterruptible(Dispatchers.IO) {
            val png = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)) throw IOException(context.getString(R.string.frame_encode_failed))
            val image = ViewerImage(png.toByteArray(), bitmap, "image/png", "png", bitmap.width, bitmap.height)
            if (share) viewerShareIntent(context, image) else { saveViewerImage(context, image); null }
          }
          if (chooser != null) context.startActivity(chooser)
          frameStatus = if (share) null else context.getString(R.string.frame_saved)
        } finally {
          bitmap.recycle()
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (failure: Exception) {
        frameStatus = (failure as? ImageViewerFailure)?.feedback?.text(context.resources)
            ?: failure.message ?: context.getString(R.string.frame_capture_failed)
      } finally {
        if (frameOperation === coroutineContext[Job]) frameOperation = null
      }
    }
    frameOperation = operation
    operation.start()
  }
  fun back() {
    when {
      overlay == PancakeOverlay.FRAME -> overlay = PancakeOverlay.FRAME_HIDDEN
      overlay != PancakeOverlay.NONE -> closeOverlay()
      fullscreen -> { onFullscreenChange(false); transportVisible = true }
      else -> onDetailBack()
    }
  }
  BackHandler(!state.accountOpen && !state.profileOpen && !state.guestProfileOpen && !state.settingsOpen &&
      !state.inputUi.visible, onBack = ::back)

  Box(Modifier.fillMaxSize()) {
    Row(
        Modifier.fillMaxSize().padding(top = if (fullscreen) 0.dp else PANCAKE_ACTION_SIZE),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(Modifier.weight(1f).fillMaxHeight()) {
        Box(Modifier.fillMaxWidth().weight(1f).background(LocalWorkbenchTheme.current.mediaBackground).pointerInput(Unit) {
          awaitPointerEventScope {
            while (true) {
              val event = awaitPointerEvent(PointerEventPass.Initial)
              pointerOverVideo = event.type != PointerEventType.Exit
              interacting = event.changes.any { it.pressed }
              if (event.type == PointerEventType.Press || event.type == PointerEventType.Release ||
                  event.type == PointerEventType.Scroll) interactionTick++
            }
          }
        }) {
          PlayerOutput(
              app.playerSession, Modifier.matchParentSize(), state.playbackDisplayRatio,
              onTextureChanged = {
                videoTexture = it
                if (it == null) presentedFrame.value = null
              },
              onTextureFrame = { presentedFrame.value = frameSignal.value },
          )
          if (overlay != PancakeOverlay.FRAME) {
            Box(Modifier.matchParentSize().clickable {
              if (overlay == PancakeOverlay.FRAME_HIDDEN) overlay = PancakeOverlay.FRAME
              else transportVisible = !transportVisible
            })
          }
          val layerModifier = if (frameMode) Modifier.drawWithContent {
            screenshotLayers.record { this@drawWithContent.drawContent() }
            drawLayer(screenshotLayers)
          } else Modifier
          Box(Modifier.matchParentSize().then(layerModifier)) {
            if (hasDanmaku && (if (frameMode) frameDanmakuCreated else danmakuVisible)) {
              DanmakuOverlay(DanmakuOverlayProps(state.appliedDanmakuRequest(), app::danmakuStreamSource,
                  { player.currentPosition }, { player.isPlaying }), visible = !frameMode || frameDanmaku)
            }
            val captions = if (!state.isResolvingPlayback && state.appliedPlaybackIdentity == identity &&
                (if (frameMode) frameSubtitles else captionsEnabled)) {
              playbackCaptionText(app.playerSession)
            } else ""
            if (captions.isNotBlank()) {
              val bottom = when (overlay) {
                PancakeOverlay.SEEK -> 214.dp
                PancakeOverlay.FRAME -> 280.dp
                PancakeOverlay.FRAME_HIDDEN -> 12.dp
                else -> if (transportVisible) 92.dp else 12.dp
              }
              Text(captions, color = LocalWorkbenchTheme.current.mediaForeground, modifier = Modifier.align(Alignment.BottomCenter)
                  .padding(bottom = bottom)
                  .background(LocalWorkbenchTheme.current.subtitleScrim).padding(6.dp))
            }
          }
          if (transportVisible && !frameMode) {
            Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(LocalWorkbenchTheme.current.upperControlsScrim),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
              if (fullscreen) {
                PancakeIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.playback_back_details), overVideo = true, mediaScrim = false, onClick = ::back)
                PancakeIcon(Icons.Default.Home, stringResource(R.string.nav_home), overVideo = true, mediaScrim = false, onClick = onHome)
                Spacer(Modifier.weight(1f))
                PancakeIcon(Icons.Default.PlaylistPlay, stringResource(R.string.playback_parts), overVideo = true, mediaScrim = false) { overlay = PancakeOverlay.PARTS }
                PancakeIcon(Icons.Default.Info, stringResource(R.string.playback_description), overVideo = true, mediaScrim = false) { overlay = PancakeOverlay.INTRO }
              }
              PancakeIcon(Icons.Default.PictureInPictureAlt, stringResource(R.string.playback_pip), overVideo = true, mediaScrim = false, onClick = onMinimize)
              if (!fullscreen) PancakeIcon(Icons.Default.Fullscreen, stringResource(R.string.playback_fullscreen), overVideo = true, mediaScrim = false) { onFullscreenChange(true) }
              PancakeSelect(fromMenu, ::dismissSelect, anchor = {
                PancakeIcon(Icons.Default.MoreVert, stringResource(R.string.playback_more_settings), overVideo = true, mediaScrim = false) {
                  fromMenu = true
                  overlay = PancakeOverlay.MENU
                }
              }) {
                if (overlay != PancakeOverlay.MENU) {
                  PancakeOption(stringResource(R.string.playback_back_settings), icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = ::closeOverlay)
                  Divider()
                }
                when (overlay) {
                  PancakeOverlay.MENU -> {
                    PancakeOption(stringResource(R.string.playback_captions), onClick = ::openCaptions)
                    listOf(stringResource(R.string.playback_speed) to PancakeOverlay.SPEED, stringResource(R.string.playback_quality) to PancakeOverlay.QUALITY,
                        stringResource(R.string.playback_volume) to PancakeOverlay.VOLUME, stringResource(R.string.playback_display_ratio) to PancakeOverlay.RATIO,
                        stringResource(R.string.playback_info) to PancakeOverlay.PLAYBACK_INFO).forEach { (label, target) ->
                      PancakeOption(label) { overlay = target }
                    }
                  }
                  PancakeOverlay.CAPTIONS -> captionOptions()
                  PancakeOverlay.SPEED -> speedOptions()
                  PancakeOverlay.QUALITY -> qualityOptions()
                  PancakeOverlay.RATIO -> PlaybackDisplayRatio.entries.forEach { ratio ->
                    PancakeOption(ratio.label ?: stringResource(R.string.playback_ratio_auto), selected = ratio == state.playbackDisplayRatio) {
                      app.selectPlaybackDisplayRatio(ratio)
                      dismissSelect()
                    }
                  }
                  PancakeOverlay.PLAYBACK_INFO -> Text(app.currentPlaybackInfo(context), Modifier.padding(12.dp))
                  PancakeOverlay.VOLUME -> PancakeVolumeSlider(volume) { player.volume = it }
                  else -> Unit
                }
              }
              if (fullscreen) {
                PancakeImmersiveAction(overVideo = true, onClick = onReturnToImmersive)
              }
            }
            if (overlay != PancakeOverlay.SEEK) {
              Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp),
                  verticalAlignment = Alignment.CenterVertically) {
                PancakeIcon(Icons.Default.Replay10, stringResource(R.string.playback_rewind_seconds, seekSeconds), enabled = canSeek, overVideo = true) { seekTo(position - seekSeconds * 1_000L) }
                PancakeIcon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playing) stringResource(R.string.playback_pause) else stringResource(R.string.playback_play), size = 64.dp, enabled = identity != null, overVideo = true) {
                  player.togglePlayback()
                }
                PancakeIcon(Icons.Default.Forward10, stringResource(R.string.playback_forward_seconds, seekSeconds), enabled = canSeek, overVideo = true) { seekTo(position + seekSeconds * 1_000L) }
              }
              if (seekPreview != null && overlay == PancakeOverlay.NONE && canSeek) {
                PancakeSeekThumbnail(app, frameSource, seekPreview!!, duration,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 92.dp))
              }
              Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(LocalWorkbenchTheme.current.timelineScrim).padding(horizontal = 8.dp)) {
                val max = duration.coerceAtLeast(1).toFloat()
                Slider(value = (seekPreview ?: position).toFloat().coerceIn(0f, max), valueRange = 0f..max,
                    onValueChange = { seekPreview = it.toLong() },
                    colors = SliderDefaults.colors(thumbColor = LocalWorkbenchTheme.current.activeTrack,
                        activeTrackColor = LocalWorkbenchTheme.current.activeTrack,
                        inactiveTrackColor = LocalWorkbenchTheme.current.inactiveTrack,
                        disabledThumbColor = LocalWorkbenchTheme.current.mediaForeground,
                        disabledActiveTrackColor = LocalWorkbenchTheme.current.inactiveTrack,
                        disabledInactiveTrackColor = LocalWorkbenchTheme.current.inactiveTrack),
                    onValueChangeFinished = { seekPreview?.let(::seekTo); seekPreview = null }, enabled = canSeek)
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Text("${pancakeTime(seekPreview ?: position)} / ${pancakeTime(duration)}", color = LocalWorkbenchTheme.current.mediaForeground,
                      modifier = Modifier.weight(1f), maxLines = 1)
                  PancakeIcon(Icons.Default.Schedule, stringResource(R.string.playback_seek), enabled = canSeek, overVideo = true, mediaScrim = false) {
                    seekPreview = position.coerceIn(0, duration)
                    overlay = PancakeOverlay.SEEK
                  }
                  PancakeSelect(overlay == PancakeOverlay.CAPTIONS && !fromMenu, ::dismissSelect, anchor = {
                    PancakeIcon(Icons.Default.ClosedCaption, stringResource(R.string.playback_captions), selected = captionsEnabled,
                        overVideo = true, mediaScrim = false, onClick = ::openCaptions)
                  }, options = captionOptions)
                  if (hasDanmaku) PancakeIcon(Icons.Default.Subtitles, if (danmakuVisible) stringResource(R.string.danmaku_turn_off) else stringResource(R.string.danmaku_turn_on),
                      selected = danmakuVisible, overVideo = true, mediaScrim = false) {
                    app.playerSession.setDanmakuVisible(!danmakuVisible)
                  }
                  PancakeSelect(overlay == PancakeOverlay.VOLUME && !fromMenu, ::dismissSelect, anchor = {
                    PancakeIcon(Icons.Default.VolumeUp, stringResource(R.string.playback_volume_value, PlaybackVolumeControl.compactLabel(volume)), overVideo = true, mediaScrim = false) {
                      overlay = PancakeOverlay.VOLUME
                    }
                  }) {
                    PancakeVolumeSlider(volume) { player.volume = it }
                  }
                  PancakeSelect(overlay == PancakeOverlay.SPEED && !fromMenu, ::dismissSelect, anchor = {
                    TextButton(onClick = { overlay = PancakeOverlay.SPEED }) {
                      Text(PlaybackSpeedControl.label(speed), color = LocalWorkbenchTheme.current.mediaForeground)
                    }
                  }, options = speedOptions)
                  PancakeSelect(overlay == PancakeOverlay.QUALITY && !fromMenu, ::dismissSelect, anchor = {
                    TextButton(onClick = { overlay = PancakeOverlay.QUALITY }) {
                      Text(state.playbackQuality.label, color = LocalWorkbenchTheme.current.mediaForeground)
                    }
                  }, options = qualityOptions)
                }
              }
            }
          }

          if (overlay == PancakeOverlay.FRAME_HIDDEN) {
            Button(onClick = { overlay = PancakeOverlay.FRAME },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)) { Text(stringResource(R.string.frame_show_panel)) }
          } else if (overlay == PancakeOverlay.FRAME) {
            PancakeFramePanel(
                presentationTimeUs = frame?.presentationTimeUs,
                videoFormat = if (frame != null && videoSize.width > 0 && !state.isResolvingPlayback) {
                  val rate = frame.frameRate ?: frameSource?.frameRate
                  val suffix = rate?.let { "@" + String.format(Locale.ROOT, "%.3f", it).trimEnd('0').trimEnd('.') + "fps" }.orEmpty()
                  "${videoSize.width}×${videoSize.height}$suffix"
                } else null,
                frameOffset = frameOffset,
                step = frameStep,
                onStepChanged = { frameStep = it },
                stepEnabled = canInspect && frameOperation == null &&
                    (frameStep.unit == FrameStepUnit.SECONDS || frameSource != null),
                onStep = ::stepFrame,
                quality = state.playbackQuality,
                qualityEnabled = canInspect && frameOperation == null,
                onQuality = { quality ->
                  if (quality != state.playbackQuality || state.error != null) {
                    frameOffset = 0
                    frameStatus = null
                    frame?.let { app.reloadPausedFrameAtQuality(quality, it) }
                  }
                },
                subtitles = frameSubtitles,
                onSubtitles = if (captionsEnabled) { { frameSubtitles = !frameSubtitles } } else null,
                danmaku = frameDanmaku,
                onDanmaku = if (hasDanmaku) ({
                  frameDanmakuCreated = true
                  frameDanmaku = !frameDanmaku
                }) else null,
                exportEnabled = canInspect && videoTexture != null && videoSize.width > 0 && frameOperation == null,
                onExport = ::exportFrame,
                status = when {
                  state.isResolvingPlayback -> stringResource(R.string.frame_quality_changing)
                  state.error != null -> state.error
                  frameOperation != null -> stringResource(R.string.common_processing)
                  frameStatus != null -> frameStatus
                  frame == null || playbackState == Player.STATE_BUFFERING -> stringResource(R.string.frame_waiting_quality)
                  frameSource == null && frameStep.unit == FrameStepUnit.FRAMES -> stringResource(R.string.frame_stepping_unavailable)
                  else -> null
                },
                onHide = { overlay = PancakeOverlay.FRAME_HIDDEN },
                onExit = ::closeOverlay,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 20.dp, vertical = 14.dp),
            )
          } else if (overlay == PancakeOverlay.PARTS || overlay == PancakeOverlay.INTRO) {
            Box(Modifier.matchParentSize().clickable { closeOverlay() })
            val contentPanel = overlay == PancakeOverlay.PARTS || overlay == PancakeOverlay.INTRO
            Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 48.dp, end = 8.dp).width(if (contentPanel) 320.dp else 224.dp),
                color = LocalWorkbenchTheme.current.menuSurface, contentColor = LocalWorkbenchTheme.current.panel.text,
                shape = MaterialTheme.shapes.medium, elevation = 8.dp,
            ) {
              Column(Modifier.heightIn(max = 310.dp).verticalScroll(rememberScrollState()).padding(8.dp)) {
                when (overlay) {
                  PancakeOverlay.PARTS -> {
                    val context by app.videoContext.collectAsState()
                    if (identity == null || context.identity != identity || context.loadingDetails) Text(stringResource(R.string.context_loading_parts))
                    else if (context.details.parts.size <= 1) Text(stringResource(R.string.playback_single_part))
                    else context.details.parts.forEach { part ->
                      TextButton(onClick = { app.selectContextPart(part.identity, identity); closeOverlay() }) {
                        Text("P${part.number}  ${part.title}")
                      }
                    }
                  }
                  PancakeOverlay.INTRO -> VideoDescription(app, LocalWorkbenchTheme.current.palette)
                  else -> Unit
                }
                PancakeIcon(Icons.Default.Close, stringResource(R.string.common_close), onClick = ::closeOverlay)
              }
            }
          }
        }
        if (!fullscreen) {
          Column(Modifier.fillMaxWidth().heightIn(max = 156.dp).verticalScroll(rememberScrollState()).padding(top = 6.dp)) {
            CreatorProfileEntry(app, inlineFollow = true)
            EngagementEntry(app, LocalWorkbenchTheme.current.palette, includeComments = false, besideComments = true)
            VideoMetadata(app, LocalWorkbenchTheme.current.palette)
            VideoDescription(app, LocalWorkbenchTheme.current.palette)
            state.error?.let { Text(it, color = LocalWorkbenchTheme.current.danger) }
          }
        }
      }
      if (!fullscreen) Box(Modifier.width(360.dp).fillMaxHeight()) {
        ImmersiveRightPanel(app, native = true)
      }
    }
    if (!fullscreen) {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PancakeIcon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.viewer_back_list), onClick = ::back)
        PancakeIcon(Icons.Default.Home, stringResource(R.string.nav_home), onClick = onHome)
        Text(state.selected?.title.orEmpty(), Modifier.weight(1f).padding(horizontal = 8.dp),
            color = LocalWorkbenchTheme.current.panel.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        PancakeImmersiveAction(onClick = onReturnToImmersive)
      }
    } else if (frameMode) {
      Box(Modifier.align(Alignment.TopEnd)) {
        PancakeImmersiveAction(overVideo = true, onClick = onReturnToImmersive)
      }
    }
    if (overlay == PancakeOverlay.SEEK) {
      Box(Modifier.matchParentSize().clickable(onClick = ::closeOverlay))
      val preview = (seekPreview ?: position).coerceIn(0, duration)
      PancakeSeekEditor(
          preview, duration, canSeek, onPreview = { seekPreview = it },
          onShift = { delta -> seekPreview = ((seekPreview ?: position) + delta).coerceIn(0L, duration) },
          onClose = ::closeOverlay, onConfirm = { seekPreview?.let(::seekTo); closeOverlay() },
          modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 620.dp).fillMaxWidth(),
      )
    }
  }
}

@Composable
internal fun PancakeMiniActions(player: Player, onFullscreen: () -> Unit, onClose: () -> Unit) {
  var playing by remember(player) { mutableStateOf(player.playWhenReady) }
  DisposableEffect(player) {
    val listener = object : Player.Listener {
      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { playing = playWhenReady }
    }
    player.addListener(listener)
    onDispose { player.removeListener(listener) }
  }
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
    PancakeIcon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) stringResource(R.string.playback_pause) else stringResource(R.string.playback_play)) {
      player.togglePlayback()
    }
    PancakeIcon(Icons.Default.Fullscreen, stringResource(R.string.playback_restore_fullscreen), onClick = onFullscreen)
    PancakeIcon(Icons.Default.Close, stringResource(R.string.playback_close_pip), onClick = onClose)
  }
}

@Composable
private fun PancakeSelect(
    expanded: Boolean,
    onDismiss: () -> Unit,
    anchor: @Composable () -> Unit,
    options: @Composable () -> Unit,
) {
  Box {
    anchor()
    DropdownMenu(expanded, onDismiss, Modifier.width(188.dp).heightIn(max = 360.dp),
        offset = DpOffset(0.dp, 6.dp)) {
      options()
    }
  }
}

@Composable
private fun PancakeVolumeSlider(volume: Float, onVolumeChange: (Float) -> Unit) {
  val volumeDescription = stringResource(R.string.playback_volume_description)
  Column(Modifier.padding(horizontal = 12.dp)) {
    Text(stringResource(R.string.playback_volume_value, PlaybackVolumeControl.compactLabel(volume)))
    Slider(volume.coerceIn(0f, 1f), onValueChange = onVolumeChange,
        modifier = Modifier.semantics { contentDescription = volumeDescription })
  }
}

@Composable
private fun PancakeOption(
    label: String,
    selected: Boolean = false,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
  DropdownMenuItem(onClick = onClick, enabled = enabled) {
    val content = if (selected) LocalWorkbenchTheme.current.highlight else LocalContentColor.current
    Box(Modifier.width(26.dp)) {
      val leading = if (selected) Icons.Default.Check else icon
      if (leading != null) Icon(leading, contentDescription = null, modifier = Modifier.size(18.dp), tint = content)
    }
    Text(label, color = content)
  }
}

@Composable
private fun PancakeQualityOptions(current: PlaybackQuality, onSelect: (PlaybackQuality) -> Unit) {
  PlaybackQuality.entries.forEach { quality ->
    PancakeOption(quality.label, selected = quality == current) { onSelect(quality) }
  }
}

@Composable
internal fun PancakeFramePanel(
    presentationTimeUs: Long?,
    videoFormat: String?,
    frameOffset: Int?,
    step: FrameStep,
    onStepChanged: (FrameStep) -> Unit,
    stepEnabled: Boolean,
    onStep: (Int) -> Unit,
    quality: PlaybackQuality,
    qualityEnabled: Boolean,
    onQuality: (PlaybackQuality) -> Unit,
    subtitles: Boolean,
    onSubtitles: (() -> Unit)?,
    danmaku: Boolean,
    onDanmaku: (() -> Unit)?,
    exportEnabled: Boolean,
    onExport: (Boolean) -> Unit,
    status: String?,
    onHide: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier,
) {
  val accent = LocalWorkbenchTheme.current.highlight
  var qualityExpanded by remember { mutableStateOf(false) }
  Surface(modifier.widthIn(max = 600.dp).fillMaxWidth(), color = LocalWorkbenchTheme.current.panel.surface,
      contentColor = LocalWorkbenchTheme.current.panel.text, shape = MaterialTheme.shapes.large, elevation = 8.dp) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
          Text(stringResource(R.string.frame_paused), style = MaterialTheme.typography.subtitle1)
          val readout = presentationTimeUs?.let { time ->
            val millis = time / 1_000
            val offset = frameOffset?.takeIf { it != 0 }?.let { " · " + stringResource(R.string.frame_offset, it) }.orEmpty()
            "${pancakeTime(millis)}.${(millis % 1000).toString().padStart(3, '0')}$offset"
          }
          Text(readout ?: stringResource(R.string.frame_waiting), color = accent, fontFamily = FontFamily.Monospace, maxLines = 1)
          Text(videoFormat.orEmpty(), style = MaterialTheme.typography.caption, maxLines = 1,
              overflow = TextOverflow.Ellipsis)
        }
        PancakeSelect(qualityExpanded, { qualityExpanded = false }, anchor = {
          FramePanelButton(quality.label, icon = Icons.Default.HighQuality, enabled = qualityEnabled) {
            qualityExpanded = true
          }
        }) {
          PancakeQualityOptions(quality) {
            qualityExpanded = false
            onQuality(it)
          }
        }
        FramePanelButton(stringResource(R.string.playback_hide_panel), onClick = onHide)
        FramePanelButton(stringResource(R.string.frame_exit), onClick = onExit)
      }
      Divider(color = LocalWorkbenchTheme.current.panel.border.copy(alpha = LocalWorkbenchTheme.current.dividerOpacity))
      Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(1.5f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.frame_step_interval), Modifier.weight(1f), style = MaterialTheme.typography.caption)
            FrameStepUnit.entries.forEach { unit ->
              FramePanelButton(stringResource(unit.labelRes), Modifier.widthIn(min = 52.dp), selected = step.unit == unit) {
                onStepChanged(step.copy(unit = unit))
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 5, 15, 30).forEach { amount ->
              FramePanelButton(amount.toString(), Modifier.weight(1f), selected = step.amount == amount) {
                onStepChanged(step.copy(amount = amount))
              }
            }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val interval = stringResource(
                if (step.unit == FrameStepUnit.FRAMES) R.string.frame_count else R.string.common_seconds, step.amount,
            )
            FramePanelButton(stringResource(R.string.frame_step_back, interval), Modifier.weight(1f), enabled = stepEnabled) { onStep(-1) }
            FramePanelButton(stringResource(R.string.frame_step_forward, interval), Modifier.weight(1f), enabled = stepEnabled, selected = true) { onStep(1) }
          }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(stringResource(R.string.frame_picture_capture), style = MaterialTheme.typography.caption)
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FramePanelButton(stringResource(R.string.playback_subtitles), Modifier.weight(1f), Icons.Default.ClosedCaption, selected = subtitles,
                enabled = onSubtitles != null) { onSubtitles?.invoke() }
            FramePanelButton(stringResource(R.string.danmaku_label), Modifier.weight(1f), Icons.Default.Subtitles, selected = danmaku,
                enabled = onDanmaku != null) { onDanmaku?.invoke() }
          }
          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FramePanelButton(stringResource(R.string.common_save), Modifier.weight(1f), Icons.Default.Download, enabled = exportEnabled) { onExport(false) }
            FramePanelButton(stringResource(R.string.common_share), Modifier.weight(1f), Icons.Default.Share, enabled = exportEnabled) { onExport(true) }
          }
        }
      }
      Text(status.orEmpty(), color = accent, style = MaterialTheme.typography.caption, maxLines = 1,
          overflow = TextOverflow.Ellipsis)
    }
  }
}

internal enum class FrameStepUnit(@androidx.annotation.StringRes val labelRes: Int) {
  FRAMES(R.string.frame_unit_frames), SECONDS(R.string.frame_unit_seconds),
}

internal data class FrameStep(val amount: Int = 1, val unit: FrameStepUnit = FrameStepUnit.FRAMES)

@Composable
private fun FramePanelButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
  Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp),
      elevation = null, contentPadding = PaddingValues(horizontal = 6.dp),
      colors = ButtonDefaults.buttonColors(
          backgroundColor = if (selected) LocalWorkbenchTheme.current.mainColor else LocalWorkbenchTheme.current.panel.surfaceStrong,
          contentColor = if (selected) LocalWorkbenchTheme.current.onMainColor else LocalWorkbenchTheme.current.panel.text,
          disabledContentColor = LocalWorkbenchTheme.current.panel.secondaryText,
      )) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(4.dp))
    }
    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

private val PANCAKE_ACTION_SIZE = 48.dp

@Composable
internal fun PancakeImmersiveAction(
    overVideo: Boolean = false,
    onClick: () -> Unit,
) {
  PancakeIcon(Icons.Default.Vrpano, stringResource(R.string.playback_return_immersive), overVideo = overVideo, onClick = onClick)
}

@Composable
internal fun PancakeIcon(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    selected: Boolean = false,
    overVideo: Boolean = false,
    mediaScrim: Boolean = overVideo,
    size: Dp = PANCAKE_ACTION_SIZE,
    onClick: () -> Unit,
) {
  val tokens = LocalWorkbenchTheme.current
  val modifier = if (mediaScrim) Modifier.background(tokens.mediaButtonScrim, CircleShape) else Modifier
  com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton(
      icon, label, onClick, modifier = modifier, enabled = enabled, selected = selected,
      size = size,
      tint = when {
        selected && overVideo -> tokens.mediaAccent
        selected -> tokens.highlight
        overVideo -> tokens.mediaForeground
        else -> tokens.panel.text
      },
  )
}

@Composable
internal fun PancakeSeekEditor(
    preview: Long,
    duration: Long,
    enabled: Boolean,
    onPreview: (Long) -> Unit,
    onShift: (Long) -> Unit,
    onClose: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier,
    stickInput: ((Int, Int) -> Unit) -> (() -> Unit) = { {} },
) {
  val clockFields = remember {
    listOf(R.string.playback_clock_hour to 3_600_000L, R.string.playback_clock_minute to 60_000L,
        R.string.playback_clock_second to 1_000L)
  }
  var activeField by remember { mutableIntStateOf(2) }
  var horizontalStick by remember { mutableIntStateOf(0) }
  var verticalStick by remember { mutableIntStateOf(0) }
  val shiftPreview: (Long) -> Unit = { delta -> if (enabled) onShift(delta) }
  val latestShift by rememberUpdatedState(shiftPreview)
  val context = LocalContext.current
  val activity = remember(context) {
    generateSequence(context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<PancakeActivity>().firstOrNull()
  }
  DisposableEffect(activity, stickInput) {
    val stick: (Int, Int) -> Unit = { horizontal, vertical ->
      if (horizontal != 0 && horizontal != horizontalStick && vertical == 0) {
        activeField = (activeField + horizontal).coerceIn(0, clockFields.lastIndex)
      }
      horizontalStick = horizontal
      verticalStick = vertical
    }
    activity?.seekStickInput = stick
    val unregister = stickInput(stick)
    onDispose {
      unregister()
      if (activity?.seekStickInput === stick) activity.seekStickInput = null
    }
  }
  LaunchedEffect(verticalStick, activeField, enabled) {
    if (verticalStick != 0 && enabled) {
      val delta = clockFields[activeField].second * verticalStick
      latestShift(delta)
      delay(650)
      while (true) {
        latestShift(delta)
        delay(320)
      }
    }
  }
  val pixelsPerStep = with(LocalDensity.current) { 36.dp.toPx() }
  Surface(modifier, color = LocalWorkbenchTheme.current.menuSurface, contentColor = LocalWorkbenchTheme.current.panel.text,
      shape = MaterialTheme.shapes.medium, elevation = 8.dp) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.playback_seek), modifier = Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
        Text("${pancakeTime(preview)} / ${pancakeTime(duration)}", fontFamily = FontFamily.Monospace)
      }
      Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        val maximum = duration.coerceAtLeast(1).toFloat()
        Slider(preview.toFloat().coerceIn(0f, maximum), valueRange = 0f..maximum,
            onValueChange = { onPreview(it.toLong()) }, enabled = enabled)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          clockFields.forEachIndexed { index, (labelRes, unit) ->
              val label = stringResource(labelRes)
            var dragRemainder by remember { mutableFloatStateOf(0f) }
            val drag = rememberDraggableState { dy ->
              dragRemainder -= dy
              val steps = (dragRemainder / pixelsPerStep).toInt()
              if (steps != 0) {
                dragRemainder -= steps * pixelsPerStep
                latestShift(steps * unit)
              }
            }
            Surface(Modifier.weight(1f)
                .draggable(drag, Orientation.Vertical, enabled = enabled,
                    onDragStarted = { activeField = index; dragRemainder = 0f })
                .pointerInput(unit, enabled) {
                  if (!enabled) return@pointerInput
                  awaitPointerEventScope {
                    while (true) {
                      val event = awaitPointerEvent()
                      if (event.type != PointerEventType.Scroll) continue
                      val change = event.changes.firstOrNull { !it.isConsumed && it.scrollDelta.y != 0f } ?: continue
                      activeField = index
                      latestShift(if (change.scrollDelta.y < 0) unit else -unit)
                      change.consume()
                    }
                  }
                },
                color = LocalWorkbenchTheme.current.panel.background, contentColor = LocalWorkbenchTheme.current.panel.text, shape = MaterialTheme.shapes.small,
                border = if (activeField == index) BorderStroke(2.dp, MaterialTheme.colors.primary) else null) {
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PancakeIcon(Icons.Default.KeyboardArrowUp, stringResource(R.string.playback_clock_increase, label), enabled && preview <= duration - unit) {
                  activeField = index
                  shiftPreview(unit)
                }
                val digit = if (unit == 3_600_000L) preview / unit else preview / unit % 60
                Text(digit.toString().padStart(2, '0') + " " + label, fontFamily = FontFamily.Monospace)
                PancakeIcon(Icons.Default.KeyboardArrowDown, stringResource(R.string.playback_clock_decrease, label), enabled && preview >= unit) {
                  activeField = index
                  shiftPreview(-unit)
                }
              }
            }
          }
        }
      }
      Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = onClose) { Text(stringResource(R.string.playback_hide_panel)) }
        Button(onClick = onConfirm, enabled = enabled) { Text(stringResource(R.string.playback_confirm_seek)) }
      }
    }
  }
}

private fun pancakeTime(millis: Long): String {
  val seconds = millis / 1000
  val minutes = (seconds / 60 % 60).toString().padStart(2, '0')
  val second = (seconds % 60).toString().padStart(2, '0')
  return if (seconds >= 3600) "${seconds / 3600}:$minutes:$second" else "$minutes:$second"
}
