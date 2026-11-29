/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import java.lang.ref.WeakReference
import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.metadata.MetadataOutput
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.PanelSlot
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvas
import com.m0e_n00b.spatialworkbench.core.PlaybackCanvasEvent
import com.meta.spatial.castinputforward.CastInputForwardFeature
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.ComposeViewPanelRegistration
import com.meta.spatial.compose.attachLifecycleToRootView
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.core.Vector3
import com.meta.spatial.core.Vector4
import com.meta.spatial.datamodelinspector.DataModelInspectorFeature
import com.meta.spatial.debugtools.HotReloadFeature
import com.meta.spatial.isdk.IsdkBoxCollider
import com.meta.spatial.isdk.IsdkGrabbable
import com.meta.spatial.isdk.IsdkPanelGrabHandle
import com.meta.spatial.ovrmetrics.OVRMetricsDataModel
import com.meta.spatial.ovrmetrics.OVRMetricsFeature
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.runtime.PanelConfigOptions
import com.meta.spatial.runtime.PanelSceneObject
import com.meta.spatial.runtime.PanelShapeLayerBlendType
import com.meta.spatial.runtime.PanelSurface
import com.meta.spatial.runtime.ReferenceSpace
import com.meta.spatial.runtime.SceneAudioAsset
import com.meta.spatial.runtime.SceneObject
import com.meta.spatial.runtime.SessionState
import com.meta.spatial.toolkit.ActivityPanelRegistration
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.AvatarBody
import com.meta.spatial.toolkit.AvatarSystem
import com.meta.spatial.toolkit.DpDisplayOptions
import com.meta.spatial.toolkit.GLXFInfo
import com.meta.spatial.toolkit.Hittable
import com.meta.spatial.toolkit.IntentPanelRegistration
import com.meta.spatial.toolkit.LayoutXMLPanelRegistration
import com.meta.spatial.toolkit.MeshCollision
import com.meta.spatial.toolkit.Panel
import com.meta.spatial.toolkit.PanelDimensions
import com.meta.spatial.toolkit.PanelInputOptions
import com.meta.spatial.toolkit.PanelRegistration
import com.meta.spatial.toolkit.PanelRenderMode
import com.meta.spatial.toolkit.PanelSettings
import com.meta.spatial.toolkit.PanelStyleOptions
import com.meta.spatial.toolkit.QuadShapeOptions
import com.meta.spatial.toolkit.Scale
import com.meta.spatial.toolkit.SceneObjectSystem
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.TransformParent
import com.meta.spatial.toolkit.UIPanelRenderOptions
import com.meta.spatial.toolkit.ViewPanelRegistration
import com.meta.spatial.toolkit.UIPanelSettings
import com.meta.spatial.toolkit.Visible
import com.meta.spatial.toolkit.createPanelEntity
import com.meta.spatial.vr.LocomotionSystem
import com.meta.spatial.vr.VRFeature
import java.util.concurrent.CompletableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

// default activity
class SpatialVideoSampleActivity : AppSystemActivity() {

  val player: ExoPlayer
    get() = ViriViriApplication.appState.playerSession.player
  lateinit var controllerView: View
  private var transportOverlayVisible = true
  private var playbackOptions by mutableStateOf<ImmersiveOptionMenu?>(null)
  private var centerHistoryVisible by mutableStateOf(false)
  private var centerMessageHostVisible by mutableStateOf(false)
  private var volumeSliderValue by mutableStateOf(1f)
  private val canvasHandler = Handler(Looper.getMainLooper())

  /** DEBUG-only synthetic input driver; null in release. See [DebugInputBridge]. */
  private var debugInputBridge: DebugInputBridge? = null
  private val transportTimelineUpdater =
      object : Runnable {
        override fun run() {
          syncTransportTimeline()
          canvasHandler.postDelayed(this, TRANSPORT_TIMELINE_UPDATE_INTERVAL_MS)
        }
      }
  private var transportTimelineUpdatesStarted = false
  private var seekDragPositionMs: Long? = null
  private var playbackTool by mutableStateOf<ImmersiveTool?>(null)
  private var toolPosition by mutableStateOf(0L)
  private var toolsEntity: Entity? = null
  private var frameSubtitles by mutableStateOf(false)
  private var frameDanmaku by mutableStateOf(false)
  private var frameDanmakuCreated by mutableStateOf(false)
  private var immersiveSeekStick: ((Int, Int) -> Unit)? = null
  private var overlayCapture: (suspend () -> android.graphics.Bitmap)? = null
  private var seekDragGeneration = 0L
  private val inFrameMode get() = playbackTool?.isolatesPlaybackStage == true
  private val playbackMenuOpen get() = playbackTool == ImmersiveTool.TRANSPORT_OPTIONS || playbackTool == ImmersiveTool.CAPTIONS

  private var productionVideo: RetainedStageVideoOutput<PanelSurface, PlaybackStageVideoPresentation>? = null
  private var productionVideoOutputAttached = false
  @Volatile private var stageClosed = false
  @Volatile private var engagementHostResumed = false
  private var imageViewerHostResumed by mutableStateOf(false)
  private var imageViewerPanelVisible by mutableStateOf(false)
  private val productionFrameQueued = java.util.concurrent.atomic.AtomicBoolean(false)
  private val productionFrame = Runnable {
    productionFrameQueued.set(false)
    if (!stageClosed && videoSurfaceEntity != null) {
      try {
        if (productionVideo?.presentation == null || !productionVideoOutputAttached) ensureProductionVideo()
        playbackStageController.flush()
      } catch (error: Exception) {
        danmakuOverlayEntity?.setComponent(Visible(false))
        Log.e("ViriViriStage", "production geometry failed; latest layout retained for retry", error)
      }
    }
  }

  private fun requestProductionStageFrame() {
    synchronized(productionFrameQueued) {
      if (!stageClosed && productionFrameQueued.compareAndSet(false, true)) {
        canvasHandler.postDelayed(productionFrame, PRODUCTION_GEOMETRY_INTERVAL_MS)
      }
    }
  }

  /** Release consumes the latest complete request without waiting for the next interval. */
  private fun flushProductionStageFrame() {
    synchronized(productionFrameQueued) {
      if (stageClosed) return
      canvasHandler.removeCallbacks(productionFrame)
      productionFrameQueued.set(true)
      canvasHandler.post(productionFrame)
    }
  }
  /** Set once the restored (persisted) curvatures have been logged, so the log is readable. */
  private var loggedRestoredCurvature = false
  /**
   * Authored local Z of each stage overlay inside the stage root, before the curvature offset. Kept
   * as constants because the offset is recomputed from the base on every reshape — reading the
   * entity's current Z instead would accumulate.
   */
  private val stageBackdropBaseLocalZ = PlaybackStageLayer.BACKDROP.baseLocalZ

  /**
   * Authored local Z of the danmaku layer, cycled at runtime in Debug playback settings.
   *
   * Production text sits in front of the video. The debug control can override that separation
   * to diagnose overlap, but does not change the cylinder axis or its radius compensation.
   */
  private val stageDanmakuBaseLocalZ: Float
    get() = DANMAKU_BASE_LOCAL_Z_CANDIDATES[danmakuBaseLocalZIndex]

  private var danmakuBaseLocalZIndex = 0

  /** Authored local Z of the video surface inside the stage root, before the curvature offset. */
  private val videoSurfaceBaseLocalZ = PlaybackStageLayer.VIDEO.baseLocalZ

  /**
   * Entity that carries the curved video surface.
   *
   * The media panel used to be bound straight to `R.id.spatialized_video_panel`, but that entity is
   * the stage ROOT: it parents both rails, transport, navigation, centre content and both
   * overlays. A curved layer has to move by one radius (see
   * [PlaybackStageCurvature.surfaceAnchorOffsetMeters]), so binding the surface to the root would
   * drag every one of those with it. The surface therefore gets its own child entity and only that
   * entity moves; the root never does.
   */
  private var videoSurfaceEntity: Entity? = null
  private var spatialVideoAspectProbeState = SpatialVideoAspectProbeState()
  @Volatile private var wristQuickControlsPanelEntity: Entity? = null
  private val wristControlHost = Any()
  private val wristQuickControlAccess get() = ViriViriApplication.wristQuickControlAccess
  private var danmakuOverlayEntity: Entity? = null
  private var stageBackdropEntity: Entity? = null
  private var centerContentEntity: Entity? = null
  private var imageViewerEntity: Entity? = null
  private var imageViewerAuthoredPose: Pose? = null
  private var imageViewerObserver: Job? = null
  private var inputMethodPanelEntity: Entity? = null
  private var inputMethodGrabBarEntity: Entity? = null
  @Volatile private var manipulationForeground = false
  private val spatialManipulationSystem: SpatialManipulationSystem by lazy {
    SpatialManipulationSystem(
        bindings = {
          if (!manipulationForeground || stageClosed || isFinishing || isDestroyed) emptyList()
          else buildList {
            val root = workbenchRootEntity
            val handle = grabBarEntity
            if (root != null && handle != null) add(SpatialManipulationBinding(
                root = root,
                handle = handle,
                config = if (isCockpit) cockpitManipulationConfig() else ManipulationConfig(),
                onEnded = { cancelled ->
                  if (!cancelled && !isCockpit) persistWorkbenchHeightAfterManipulation(root)
                },
            ))
            inputPanelHost.manipulationBinding()?.let(::add)
          }
        },
        worldPoseOf = ::worldPoseOf,
    )
  }
  private val inputPanelHost: ImmersiveInputPanelHost by lazy {
    ImmersiveInputPanelHost(
        placement = ViriViriApplication.appState.inputPanelPlacement,
        inputEligible = { !inFrameMode && !stageClosed && !isFinishing && !isDestroyed &&
            ViriViriApplication.appState.inputController.hasActiveInternalTarget() },
        headWorldPose = {
          com.meta.spatial.core.Query.where { has(AvatarBody.id) }
              .eval().firstOrNull { it.isLocal() && it.getComponent<AvatarBody>().isPlayerControlled }
              ?.getComponent<AvatarBody>()?.head?.let(::worldPoseOf)
        },
        manipulationGrabbed = spatialManipulationSystem::isGrabbed,
    )
  }
  private var grabBarEntity: Entity? = null
  private var grabBarThemeView: WeakReference<View>? = null
  private var nativeUiLocale = ""
  private var appearanceObserver: Job? = null
  private var danmakuVisibilityObserver: Job? = null
  /** Grouping anchor: stage + all workbench panels hang off it (Scheme A root). */
  private var workbenchRootEntity: Entity? = null
  /** Current video content half-height (metres), used to park the grab bar under the stage. */
  private var grabBarContentHalfHeight: Float = MR_SCREEN_HEIGHT / 2f
  /**
   * The scene-authored `WorkbenchOuterDismiss` node.
   *
   * Deliberately taken OUT of hit testing and hidden at runtime — see [hideOuterDismissHitLayer] for the
   * reasoning. Dismissal from that region is owned by the stage tap's `VOID_DISMISS` outcome, so there is
   * no suppression window and no input listener left on this entity.
   */
  private var outerDismissEntity: Entity? = null
  /**
   * DEBUG-only panel-occlusion guard for the stage trigger (task 10-07-stage-tap-cannot-close-workbench).
   *
   * On means "do not toggle the workbench when an interactive panel is what the ray actually hits", which
   * is the conservative default: the geometric stage gate cannot see panels in front of the stage plane,
   * and those panels consume the same trigger. It is switchable because the verdict cannot be reached
   * statically and a single device session should be able to settle it.
   */
  private var stagePrimaryActionOcclusionGuardEnabled = true
  /**
   * DEBUG-only backdrop-order candidate index (task 10-07-workbench-backdrop-layer-order).
   *
   * The default is explicit ordering in both debug and release; alternate candidates are debug-only.
   */
  private var backdropOrderCandidate = BACKDROP_ORDER_ZINDEX
  private var backdropOrderStatus: TextView? = null
  private var stageTapGuardButton: Button? = null
  private var hasWorkbenchDataSource = false
  private val stagePanelRenderer by lazy {
    PlaybackStagePanelRenderer(
        videoZIndex = VIDEO_LAYER_Z_INDEX,
        backdropConfig = { layer ->
          stageOverlayPanelSettings(
              layer.content.widthMeters, layer.content.heightMeters, layer.curvature,
              isBackdrop = true,
          ).toPanelConfigOptions()
        },
        prepareStage = { updateGrabBarPose(it.viewport.halfHeight) },
        stageWorldPose = { worldPoseOf(Entity(R.id.spatialized_video_panel)) },
        updateVideo = { checkNotNull(productionVideo).updateGeometry(it) },
    )
  }
  private val playbackStageController by lazy {
    PlaybackStageController<SceneObject>(
        MR_SCREEN_WIDTH, MR_SCREEN_HEIGHT,
        resolve = ::resolveStagePanel,
        commit = { layout, panels -> stagePanelRenderer.apply(layout, panels) },
    )
  }
  private lateinit var spatialPanelVisibilityController: SpatialPanelVisibilityController
  private lateinit var immersivePlaybackCanvasHost: ImmersivePlaybackCanvasHost
  lateinit var audio: SceneAudioAsset
  var seekBar: CompletableFuture<SeekBar> = CompletableFuture<SeekBar>()
  var elapsedTime: CompletableFuture<TextView> = CompletableFuture<TextView>()
  var durationTime: CompletableFuture<TextView> = CompletableFuture<TextView>()
  var qualityButton: CompletableFuture<Button> = CompletableFuture<Button>()
  var volumeButton: CompletableFuture<Button> = CompletableFuture<Button>()
  var speedButton: CompletableFuture<Button> = CompletableFuture<Button>()
  var playPauseButton: CompletableFuture<Button> = CompletableFuture<Button>()
  val panner: ChannelMixingAudioProcessor = ChannelMixingAudioProcessor()
  var isPlaying: Boolean = false
  var isSeeking: Boolean = false

  var isFirstReadyDone: Boolean = false
  lateinit var locomotionSystem: LocomotionSystem
  lateinit var avatarSystem: AvatarSystem
  var setUri: Uri? = null
  val PERMISSIONS_REQUEST_CODE = 100
  var alphaAnimator: ObjectAnimator? = null
  var mrPanelPose: Pose = Pose()
  private var skydome: ImmersiveSky? = null
  var environmentGLXF: Entity? = null

  private var cockpitHull: Entity? = null
  @Volatile private var cockpitResetCover: Entity? = null
  private val cockpitPanels = mutableMapOf<Int, Entity>()
  private var cockpitAnchors = emptyMap<Int, Entity>()
  @Volatile private var cockpitHud: Entity? = null
  private val cockpitDanmakuFrames = CockpitDanmakuFrames()
  @Volatile private var activeEnvironment = ImmersiveEnvironment.MEDIA_ROOM
  private var environmentSceneResolved = false
  private var environmentSelectionReady = false
  private var previousStageAnchor: Pose? = null
  private var previousStageOffsetY = 0f
  private var cockpitSize: Float? = null
  private var cockpitCurve: PlaybackStageCurvature? = null
  private val isCockpit get() = activeEnvironment == ImmersiveEnvironment.COCKPIT

  private var gltfxEntity: Entity? = null
  private val activityScope = CoroutineScope(Dispatchers.Main)
  private var cockpitWorkbench = CockpitWorkbenchState()
    set(value) {
      field = value
      cockpitDockSelection.value = value.visible
    }
  private var immersiveBrowseSession = ImmersiveBrowseSession()
  private var previousBrowseDestination: ViriViriDestination? = null
  // Centralized Workbench spatial tuning; replace/bind for future settings presets.
  private val layout = WorkbenchLayoutConfig.DEFAULT
  private var browseSelectionObserver: Job? = null
  private var browseCommandObserver: Job? = null
  private var shouldReattachImmersiveOutput = false
  private lateinit var immersiveMediaStageHost: ImmersiveMediaStageHost<Surface>
  private lateinit var immersiveWorkbenchHost: ImmersiveWorkbenchHost
  private val immersiveStagePlayerListener =
      object : Player.Listener {
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
          reportImmersiveStageClock()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
          reportImmersiveStageClock()
        }

        override fun onPositionDiscontinuity(reason: Int) {
          reportImmersiveStageClock()
          if (::immersiveMediaStageHost.isInitialized) {
            immersiveMediaStageHost.reportSeek(player.currentPosition)
          }
        }
      }
  private val immersiveControlsPlayerListener =
      object : Player.Listener {
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
          syncTransportTimeline()
          syncPlaybackControls()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
          syncPlaybackControls()
          if (::immersivePlaybackCanvasHost.isInitialized) {
            immersivePlaybackCanvasHost.onPlaybackStateChanged(isPlaying, keepCanvas = inFrameMode)
          }
        }

        override fun onPositionDiscontinuity(reason: Int) {
          syncTransportTimeline()
          syncPlaybackControls()
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
          syncPlaybackSpeedLabel()
        }

        override fun onVolumeChanged(volume: Float) {
          syncPlaybackVolumeLabel()
        }

        override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
          updateSpatialVideoContentQuad(
              videoWidth = videoSize.width,
              videoHeight = videoSize.height,
              pixelWidthHeightRatio = videoSize.pixelWidthHeightRatio,
          )
        }

        override fun onPlayerError(error: PlaybackException) {
          // Recover the existing player/media path only; do not create another player or target.
          setUri?.let(::setVideo)
          Log.e("ExoPlayer", "Player encountered an error: $error")
        }
      }

  override fun registerFeatures(): List<SpatialFeature> {
    val features = mutableListOf<SpatialFeature>(VRFeature(this), ComposeFeature())
    if (BuildConfig.DEBUG) {
      features.add(CastInputForwardFeature(this))
      features.add(HotReloadFeature(this))
      features.add(OVRMetricsFeature(this, OVRMetricsDataModel() { numberOfMeshes() }))
      features.add(DataModelInspectorFeature(spatial, this.componentManager))
    }
    return features
  }

  override fun onSessionStateChanged(state: SessionState) {
    super.onSessionStateChanged(state)
    Log.i("ViriViriSpatial", "sessionState=$state")
    if (state == SessionState.EXITING) {
      runOnUiThread {
        ViriViriApplication.playbackLifecycle.terminate(this, "XR session exiting", removeTask = true)
      }
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    nativeUiLocale = resources.configuration.locales[0]?.toLanguageTag().orEmpty()
    shouldReattachImmersiveOutput =
        intent.getBooleanExtra(EXTRA_REATTACH_IMMERSIVE_OUTPUT, false)

    requestPermissions()

    appPackageName = getPackageName()
    appContext = spatialContext

    panner.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2))

    immersiveMediaStageHost =
        ImmersiveMediaStageHost(
            attachVideoOutput = ViriViriApplication.appState.playerSession::attachImmersiveSurface,
            onEffect = { effect -> Log.d(TAG, "MediaStage effect=$effect") },
            reattachVideoOutput = ViriViriApplication.appState.playerSession::reattachImmersiveSurface,
        )
    spatialPanelVisibilityController =
        SpatialPanelVisibilityController(canvasHandler) { Log.d(WORKBENCH_TRACE_TAG, it) }
    immersiveWorkbenchHost =
        ImmersiveWorkbenchHost(::applyWorkbenchModules) { Log.d(WORKBENCH_TRACE_TAG, it) }
    immersivePlaybackCanvasHost =
        ImmersivePlaybackCanvasHost(applyVisibleSlots = ::applyPlaybackCanvasSlots)
    player.addListener(immersiveStagePlayerListener)
    player.addListener(immersiveControlsPlayerListener)
    appearanceObserver = activityScope.launch {
      ViriViriApplication.appearance.theme.collect { theme ->
        if (::controllerView.isInitialized) applyNativeTransportTheme(controllerView, theme)
        grabBarThemeView?.get()?.let { applyStageGrabBarTheme(it, theme) }
      }
    }
    danmakuVisibilityObserver = activityScope.launch {
      ViriViriApplication.appState.playerSession.danmakuVisible.collect { visible ->
        if (::controllerView.isInitialized) updateDanmakuButton(controllerView, visible)
      }
    }
    browseSelectionObserver =
        activityScope.launch {
          ViriViriApplication.appState.state.collect { appState ->
            val nextHasDataSource = appState.selected != null
            if (nextHasDataSource != hasWorkbenchDataSource) {
              hasWorkbenchDataSource = nextHasDataSource
              if (::immersiveWorkbenchHost.isInitialized) {
                applyWorkbenchModules(ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state))
              }
            }
            if (isCockpit && appState.accountOpen && CockpitDockAction.COMMENTS in cockpitDockSelection.value &&
                CockpitDockAction.VIDEO_LIST !in cockpitDockSelection.value) {
              dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
            }
            syncPlaybackQualityLabel(appState.playbackQuality)
            if (::controllerView.isInitialized) {
              updateSeekButtonLabels(controllerView, appState.playbackPreferences.seekSeconds)
            }
            applyPlaybackStageParameters(
                appState.playbackDisplayRatio, appState.playbackStageScale, appState.playbackCurvature
            )
            if (!loggedRestoredCurvature) {
              loggedRestoredCurvature = true
              // Surfaces stale preferences: a layer reading "r=6.00 m" for the 6 m flatmost radius can
              // only have come from a persisted value, never from the thumbstick.
              Log.i("ViriViriCurve", "restored curvature ${curvatureLabel(appState.playbackCurvature)}")
            }
            val previousDestination = previousBrowseDestination
            val transition =
                ImmersiveBrowseSessionReducer.onAppState(
                    session = immersiveBrowseSession,
                    canvas = immersivePlaybackCanvasHost.state.canvas,
                    destination = appState.destination,
                    previousDestination = previousDestination ?: appState.destination,
                )
            previousBrowseDestination = appState.destination
            immersiveBrowseSession = transition.session
            if (transition.returnToPlayback) onWorkbenchVideoSelected()
          }
        }
    imageViewerObserver = activityScope.launch {
      ViriViriApplication.appState.imageViewer.state.collect { syncImageViewerPanel() }
    }
    browseCommandObserver =
        activityScope.launch {
          ViriViriApplication.appState.immersiveBrowseCommands.collect { command ->
            if (command == ImmersiveBrowseCommand.RETURN_TO_PLAYBACK) {
              val transition = ImmersiveBrowseSessionReducer.cancel(immersiveBrowseSession)
              immersiveBrowseSession = transition.session
              if (transition.returnToPlayback) dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenPlayback)
            }
          }
        }

    audio = SceneAudioAsset.loadLocalFile("data/common/audio/ui_press_direct.ogg")

    // since this is MR mode, we want to disable the controllers rendering
    // We will enable the controllers when not in MR, but will not enable avatar
    avatarSystem = systemManager.findSystem<AvatarSystem>()
    avatarSystem.setShowControllers(false)
    avatarSystem.setShowHands(false)

    // Locomotion stays off for the lifetime of the scene. This is a viewing app, and the right
    // thumbstick is reserved for the stage tuning control (see AnalogMediaStageTuningSystem).
    // VRFeature registers LocomotionSystem enabled on the right controller by default, so this
    // explicit disable is load-bearing rather than redundant; it also stops locomotion from
    // stealing thumbstick input while scrolling panels.
    locomotionSystem = systemManager.findSystem<LocomotionSystem>()
    locomotionSystem.enableLocomotion(false)

    loadGLXF { composition ->
      environmentGLXF = composition.getNodeByName("MediaRoom").entity
      cockpitHull = runCatching { composition.getNodeByName("CockpitHull").entity }
          .onFailure { Log.w(TAG, "Cockpit environment could not be resolved", it) }.getOrNull()
      cockpitResetCover = runCatching { composition.getNodeByName("CockpitResetCover").entity }
          .onFailure { Log.w(TAG, "Cockpit reset cover could not be resolved", it) }.getOrNull()
      cockpitAnchors = COCKPIT_ANCHORS.mapNotNull { (id, name) ->
        runCatching { composition.getNodeByName(name).entity }
            .onFailure { Log.w(TAG, "Cockpit anchor missing: $name", it) }
            .getOrNull()?.let { id to it }
      }.toMap()
      // UX: the one scene-authored center panel hosts Search/List only and never owns video output.
      centerContentEntity = composition.getNodeByName("WorkbenchCenterContent").entity
      imageViewerEntity = composition.getNodeByName("CommentImageViewer").entity
      imageViewerAuthoredPose = imageViewerEntity?.getComponent<Transform>()?.transform
      inputMethodPanelEntity = composition.getNodeByName("InputMethodKeyboard").entity
      inputMethodGrabBarEntity = composition.getNodeByName("InputMethodGrabBar").entity
      inputPanelHost.bind(
          composition.getNodeByName("InputMethodAnchor").entity,
          checkNotNull(inputMethodPanelEntity),
          checkNotNull(inputMethodGrabBarEntity),
      )
      outerDismissEntity = composition.getNodeByName("WorkbenchOuterDismiss").entity
      bindCenterContentPanel()
      bindImageViewerPanel()
      canvasHandler.post { hideOuterDismissHitLayer() }
      // Layer ordering is configured at registration, including asynchronously created panels.
      if (::immersiveWorkbenchHost.isInitialized) {
        applyWorkbenchModules(ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state))
      }
      finishEnvironmentSceneLoad(cockpitHull != null && cockpitAnchors.size == COCKPIT_ANCHORS.size)
    }
  }

  override fun registerPanels(): List<PanelRegistration> {
    return listOf(
        controlsPanelRegistration(),
        immersiveToolsRegistration(),
        selectorPanelRegistration(),
        mrPanelRegistration(),
        modePanelRegistration(),
        centerContentPanelRegistration(),
        imageViewerPanelRegistration(),
        inputMethodPanelRegistration(),
        inputMethodGrabBarRegistration(),
        stageBackdropPanelRegistration(),
        danmakuOverlayPanelRegistration(),
        grabBarPanelRegistration(),
        wristQuickControlsPanelRegistration(),
        cockpitPanelRegistration(R.id.cockpit_dock, 1.61f, .23f, 700f, 100f, curvature = cockpitDockCurvature) {
          val actions by cockpitDockSelection.collectAsState()
          CockpitDock(actions, ::onCockpitDockAction, onDanmakuMode = ::setCockpitDanmakuMode)
        },
        cockpitPanelRegistration(R.id.cockpit_details, .76f, .91f, 516f, 620f) {
          CockpitDetails(ViriViriApplication.appState, ::openCreatorProfileCanvas, ::openProfileReturnCanvas) {
            setCockpitDockAction(CockpitDockAction.COMMENTS, true)
          }
        },
        cockpitPanelRegistration(R.id.cockpit_right, .76f, .91f, 516f, 620f) {
          val actions by cockpitDockSelection.collectAsState()
          if (CockpitDockAction.COMMENTS in actions) CockpitComments(ViriViriApplication.appState)
          else if (CockpitDockAction.PLAYLIST in actions) CockpitPlaylist(ViriViriApplication.appState)
        },
        cockpitPanelRegistration(R.id.cockpit_console_controls, COCKPIT_CONSOLE_WIDTH, COCKPIT_CONSOLE_HEIGHT, 120f, 300f) {
          val environment by immersiveEnvironmentUi.collectAsState()
          CockpitConsoleControls(environment.lightsOff, ::onSceneLightsPressed, ::resetCockpitStage)
        },
        cockpitPanelRegistration(R.id.cockpit_left_danmaku, 4.71f, 1.27f, 1440f, 390f, interactive = false, worldDepth = true) {
          CockpitSideDanmaku(cockpitDanmakuFrames, CockpitDanmakuSide.LEFT)
        },
        cockpitPanelRegistration(R.id.cockpit_right_danmaku, 4.71f, 1.27f, 1440f, 390f, interactive = false, worldDepth = true) {
          CockpitSideDanmaku(cockpitDanmakuFrames, CockpitDanmakuSide.RIGHT)
        },
        cockpitPanelRegistration(R.id.cockpit_helmet_hud, 2.68f, 1.64f, 980f, 600f,
            interactive = false, curvature = cockpitHelmetCurvature) {
          val helmetLinesVisible by ViriViriApplication.appearance.cockpitHelmetLinesVisible.collectAsState()
          Box(Modifier.fillMaxSize()) {
            if (helmetLinesVisible) CockpitHelmetHud()
            CockpitHeadsetDanmaku(cockpitDanmakuFrames)
          }
        },
    )
  }

  private fun requestPermissions() {
    val permissionsNeeded =
        arrayOf("com.oculus.permission.USE_SCENE", Manifest.permission.READ_EXTERNAL_STORAGE)

    ActivityCompat.requestPermissions(this, permissionsNeeded, PERMISSIONS_REQUEST_CODE)
  }

  override fun onRequestPermissionsResult(
      requestCode: Int,
      permissions: Array<out String>,
      grantResults: IntArray,
  ) {
    when (requestCode) {
      PERMISSIONS_REQUEST_CODE -> {
        val granted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        if (granted) {
          // All permissions have been granted
          Log.i(TAG, "All permissions have been granted")
        } else {
          // One or more permissions have been denied
          Log.i(TAG, "One or more permissions were DENIED!")
        }
      }
    }
  }

  override fun onRecenter(isUserInitiated: Boolean) {
    super.onRecenter(isUserInitiated)
    if (!isUserInitiated || isCockpit) return
    val anchor = workbenchRootEntity ?: return
    val centre = worldPoseOf(Entity(R.id.spatialized_video_panel))?.t ?: return
    val head = scene.getViewerPose()
    val gaze = head.q * Vector3(0f, 0f, 1f)
    val dx = centre.x - head.t.x
    val dz = centre.z - head.t.z
    val horizontalSquared = gaze.x * gaze.x + gaze.z * gaze.z
    if (horizontalSquared < 0.01f) return
    val along = dx * gaze.x + dz * gaze.z
    val across = dx * gaze.z - dz * gaze.x
    if (along <= 0f || kotlin.math.abs(kotlin.math.atan2(across, along)) > Math.toRadians(10.0)) return
    val targetY = head.t.y + gaze.y * along / horizontalSquared
    val delta = targetY - centre.y
    if (!delta.isFinite() || kotlin.math.abs(delta) < 0.25f) return
    val pose = anchor.getComponent<Transform>().transform
    anchor.setComponent(Transform(Pose(Vector3(pose.t.x, pose.t.y + delta, pose.t.z), pose.q)))
    ViriViriApplication.appState.persistWorkbenchStageY(targetY)
  }

  override fun onSceneReady() {
    super.onSceneReady()

    // set the reference space to enable recentering
    scene.setReferenceSpace(ReferenceSpace.LOCAL_FLOOR)

    // DEBUG-only in-process input driver (docs/research/immersive-input-injection-testing.md).
    // Installed here rather than in onCreate so the scene/system manager are live; it no-ops in release.
    debugInputBridge = DebugInputBridge(this, scene, systemManager, canvasHandler).also { it.install() }

    systemManager.registerSystem(SpatialAudioSystem(panner))
    componentManager.registerComponent<SpatializedAudioPanel>(SpatializedAudioPanel.Companion)
    componentManager.registerComponent<PanelLayerAlpha>(PanelLayerAlpha.Companion)
    componentManager.registerComponent<WristAttached>(WristAttached.Companion)
    systemManager.registerSystem(PanelLayerAlphaSystem(systemManager.findSystem()))
    systemManager.registerSystem(WristAttachedSystem(
        panel = { wristQuickControlsPanelEntity },
        enabled = ::wristQuickControlsActive,
        worldPoseOf = ::worldPoseOf,
        onInputSourceChanged = ::updateWristInputSource,
    ))

    systemManager.registerSystem(CockpitHelmetHudSystem(
        hud = { cockpitHud },
        enabled = {
          isCockpit && manipulationForeground && !stageClosed && !inFrameMode &&
              (ViriViriApplication.appearance.cockpitHelmetLinesVisible.value ||
                  cockpitDanmakuMode.value == CockpitDanmakuMode.HEADSET)
        },
        viewerPose = scene::getViewerPose,
    ))
    systemManager.registerSystem(inputPanelHost)
    systemManager.registerSystem(spatialManipulationSystem)
    val pointerInfoSystem = PointerInfoSystem(::worldPoseOf)
    systemManager.registerSystem(pointerInfoSystem)
    systemManager.registerSystem(CockpitResetCoverSystem(
        pointers = pointerInfoSystem,
        cover = { cockpitResetCover },
        console = { cockpitPanels[R.id.cockpit_console_controls] },
        worldPoseOf = ::worldPoseOf,
        enabled = { isCockpit && !immersiveEnvironmentUi.value.passthrough && manipulationForeground && !stageClosed && !inFrameMode },
    ))
    systemManager.registerSystem(CockpitRayHoverSystem(
        pointerInfo = pointerInfoSystem,
        dock = { cockpitPanels[R.id.cockpit_dock].takeIf { isCockpit } },
        enabled = { manipulationForeground && !stageClosed && !inFrameMode },
    ))
    systemManager.registerSystem(
        GrabBarHoverSystem(
            pointerInfo = pointerInfoSystem,
            barEntity = Entity(R.id.grab_bar_panel),
            barAnchorProvider = { workbenchRootEntity },
            playingOnlyProvider = {
              // Playing-only = a video is selected while the Workbench panels are collapsed
              // (only the MediaStage remains). That is the state where the bar fades out.
              val workbenchVisible =
                  ::immersiveWorkbenchHost.isInitialized && immersiveWorkbenchHost.state.visible
              ViriViriApplication.appState.state.value.selected != null && !workbenchVisible
            },
        )
    )
    systemManager.registerSystem(
        AnalogMediaStageTuningSystem(
            pointerInfo = pointerInfoSystem,
            // Resolved per frame: the frame depends on the live stage pose and scaled footprint.
            stageFrame = ::currentStageFrame,
            // ANALOG half: the thumbstick keeps its playing-only gate — a live stick under the panels
            // made them unusable.
            stageInputEnabled = ::isStageInputEnabled,
            // TRIGGER half: a separate gate that deliberately stays OPEN while the panels are up,
            // because the stage is now the workbench's toggle (see AnalogMediaStageTuningSystem).
            stagePrimaryActionEnabled = ::isStagePrimaryActionEnabled,
            controllerInputConsumed = spatialManipulationSystem::isConsumed,
            // DEBUG switch for the panel-occlusion guard; see the class KDoc on the tuning system.
            stagePrimaryActionOcclusionGuardEnabled = { stagePrimaryActionOcclusionGuardEnabled },
            // Only used if the stage pose cannot be read; keeps the stage controllable either way.
            fallbackStageEntity = { videoSurfaceEntity.takeIf { playbackStageController.appliedLayout != null } },
            onScaleDelta = ::adjustImmersiveStageScale,
            onCurvatureDelta = ::adjustImmersiveStageCurvature,
            onStageAction = ::onStagePrimaryAction,
            handTargetsStage = ::handTargetsStage,
            // The void outcome only applies while the workbench is on screen; the host owns that fact.
            workbenchVisible = ::hasOpenImmersivePanels,
            onStageVoidTap = ::onStageVoidTap,
            onInteractionFinished = ::flushProductionStageFrame,
            depthStickInputConsumed = spatialManipulationSystem::isDepthStickConsumed,
            onSeekStick = { horizontal, vertical -> immersiveSeekStick?.invoke(horizontal, vertical) },
        )
    )
    systemManager.registerSystem(
        AnalogWorkbenchSummonSystem(
            enabled = { manipulationForeground && !stageClosed && (isCockpit || BuildConfig.DEBUG) },
            controllerInputConsumed = spatialManipulationSystem::isConsumed,
            onSummon = ::onStagePrimaryAction,
        )
    )
    // One frame owner commits the latest layout only after the full panel group is ready.
    systemManager.registerSystem(PlaybackStageGeometrySystem {
      requestProductionStageFrame()
    })

    if (!environmentSelectionReady) cockpitWorkbench = CockpitWorkbenchState()
    immersiveEnvironmentUi.value = immersiveEnvironmentUi.value.copy(
        environment = activeEnvironment,
        passthrough = scene.isSystemPassthroughEnabled(),
    )

    scene.setViewOrigin(0f, 0.0f, 0.0f, 0.0f)
    Log.i("ViriViriSpatial", "referenceSpace=LOCAL_FLOOR viewOrigin=0,0,0,0")

    skydome = ImmersiveSky(this, scene, systemManager.findSystem<SceneObjectSystem>())
    avatarSystem.setShowControllers(true)
    avatarSystem.setShowHands(true)
    scene.updateIBLEnvironment("chromatic.env")
    syncInitialImmersiveEnvironment()
    if (BuildConfig.DEBUG) {
      if (intent.getBooleanExtra("debugStageNativeHits", false)) {
        activityScope.launch { probeStageNativeHits() }
      }
    }
  }

  /** Samples the actual SDK collision on Quest with the same retained video used for playback. */
  private suspend fun probeStageNativeHits() {
    for (attempt in 0 until 60) {
      if (environmentSelectionReady && playbackStageController.appliedLayout != null) break
      delay(100)
    }
    if (!environmentSelectionReady) return
    val anchor = workbenchRootEntity ?: return
    val originalPose = anchor.tryGetComponent<Transform>()?.transform ?: return
    val originalEnvironment = activeEnvironment
    val originalParams = playbackStageController.parameters
    try {
      for (environment in listOf(ImmersiveEnvironment.MEDIA_ROOM, ImmersiveEnvironment.COCKPIT)) {
        applyImmersiveEnvironmentSelection(environment)
        if (activeEnvironment != environment) {
          Log.w("ViriStageNativeHit", "environment=$environment unavailable")
          continue
        }
        // The room does not cap Z. Use a far sample within the 5 m input ray.
        val far = if (isCockpit) CockpitStageLimits.z.endInclusive else 4f
        val pose = anchor.getComponent<Transform>().transform
        anchor.setComponent(Transform(Pose(Vector3(pose.t.x, pose.t.y, far), pose.q)))
        val tight = PlaybackStageCurvature.fromRadius(CockpitStageLimits.MIN_CURVATURE_RADIUS)
        val min = PlaybackCanvasSize.MIN_STAGE_SCALE
        // Switch both ways, then exercise the retained panel's uniform-scale update.
        val samples = listOf("flat" to (min to PlaybackStageCurvature.Flat),
            "curved" to (min to tight), "scaled" to (0.95f to tight),
            "rescaled" to (min to tight), "flatAgain" to (min to PlaybackStageCurvature.Flat))
        for ((name, shape) in samples) {
          val (scale, curvature) = shape
          val parameters = originalParams.copy(scale = scale, curvature = curvature)
          playbackStageController.setParameters(parameters)
          delay(350)
          val frame = currentStageFrame(fitted = true)
          val world = worldPoseOf(Entity(R.id.spatialized_video_panel))
          if (frame == null || world == null || playbackStageController.appliedLayout !== playbackStageController.layout) {
            Log.w("ViriStageNativeHit", "environment=$environment sample=$name no committed geometry")
            continue
          }
          val radius = frame.radius
          val x = frame.halfWidth * .80f
          for (sampleX in listOf(-x, 0f, x)) {
            val rayX = if (radius == null) sampleX else radius * kotlin.math.sin(sampleX / radius)
            val origin = world * Vector3(rayX, 0f, -far)
            val target = world * Vector3(rayX, 0f, .15f)
            val expected = StageRayTargeting.intersection(frame, origin.stageRayPoint(), target.stageRayPoint())
            val fullHit = scene.lineSegmentIntersect(origin, target)
            val expectedPoint = expected?.let { Vector3(it.x, it.y, it.z) }
            val localStart = if (expectedPoint != null) expectedPoint - (world.q * Vector3(0f, 0f, .18f)) else origin
            val hit = scene.lineSegmentIntersect(localStart, target)
            val reverseHit = scene.lineSegmentIntersect(target, localStart)
            val matched = hit != null && hit.entity == videoSurfaceEntity
            val error = if (hit != null && matched && expected != null) {
              hit.point.distanceTo(Vector3(expected.x, expected.y, expected.z))
            } else null
            Log.i("ViriStageNativeHit", "environment=$environment sample=$name z=$far scale=$scale " +
                "radius=$radius x=$sampleX carrierHit=$matched errorM=$error " +
                "video=${videoSurfaceEntity?.id} full=${fullHit?.entity?.id} local=${hit?.entity?.id} " +
                "reverse=${reverseHit?.entity?.id} expected=${expectedPoint?.z} actual=${hit?.point?.z}")
          }
        }
      }
    } finally {
      if (!stageClosed) {
        applyImmersiveEnvironmentSelection(originalEnvironment)
        anchor.setComponent(Transform(originalPose))
        playbackStageController.setParameters(originalParams)
      }
    }
  }

  private fun bindCenterContentPanel() {
    // UX: the center content follows the movable MediaStage root but remains a non-grabbable UI layer.
    val cockpitAnchor = cockpitAnchors[R.id.center_content_panel].takeIf { isCockpit }
    centerContentEntity?.setComponent(TransformParent(cockpitAnchor ?: Entity(R.id.spatialized_video_panel)))
    // TransformParent preserves world pose on reparent, so the authored scene translation
    // is recomputed into local space. Set the local pose explicitly: the panel is taller
    // and its anchor is shifted down by half the added height so the TOP edge stays fixed
    // while the panel extends downward.
    centerContentEntity?.setComponent(
        Transform(if (cockpitAnchor != null) Pose() else Pose(Vector3(0f, layout.centerLocalY, layout.centerLocalZ)))
    )
    // The exported scene hardcodes PanelDimensions at the old size; the GLXF is
    // regenerated by app:export and would otherwise keep the 0.84m height even when
    // QuadShapeOptions/display are taller, squashing content vertically. Set the real
    // physical size at runtime so content pixels are not compressed.
    centerContentEntity?.setComponent(
        PanelDimensions(com.meta.spatial.core.Vector2(layout.centerWidth, layout.centerHeight))
    )
  }

  private fun bindImageViewerPanel() {
    val entity = imageViewerEntity ?: return
    val authored = imageViewerAuthoredPose ?: return
    val parent = if (isCockpit) cockpitPanels[R.id.cockpit_right] ?: return
        else Entity(R.id.video_selector_panel)
    entity.setComponent(TransformParent(parent))
    // Restore the scene-authored LOCAL pose after TransformParent preserves world placement.
    entity.setComponent(Transform(authored))
    syncImageViewerPanel()
  }

  /** The sole Spatial visibility/hit owner for the viewer and its covered rail. */
  private fun syncImageViewerPanel() {
    val entity = imageViewerEntity ?: return
    val viewerHostVisible = if (isCockpit) CockpitDockAction.COMMENTS in cockpitDockSelection.value
        else ::immersiveWorkbenchHost.isInitialized &&
            WorkbenchModule.DETAIL_RAIL in ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state)
    val visible = !inFrameMode && viewerHostVisible &&
        ViriViriApplication.appState.imageViewer.state.value.source != null
    imageViewerPanelVisible = visible
    if (!visible) ViriViriApplication.appState.imageViewer.pauseHost(this)
    entity.setComponent(Visible(visible))
    // The larger viewer sits in front of the rail and takes the nearest hit while visible.
  }

  /**
   * Takes the scene-authored `WorkbenchOuterDismiss` slab OUT of hit testing.
   *
   * Its history is worth keeping, because this is the third position the slab has held. k82 had to make it
   * engine-visible with an alpha-0 `Blend` material, because `Visible(false)` removes an entity from hit
   * testing and the slab was then the ONLY "click outside the workbench" target. That is no longer what we
   * want: a hittable slab in empty space makes the SDK draw a target-dot indicator over what should read
   * as nothing, which is exactly the counter-intuitive cue reported on device 2026-10-07.
   *
   * So the slab is now both hidden and non-hittable:
   * - no `Hittable` component is added. The exported `Composition.glxf` declares no components for this
   *   node either, so its hittability came only from Kotlin and there is nothing to fight at scene level;
   * - `Visible(false)` is now safe AND preferable. It is the same mechanism that removed the slab from
   *   hit testing in the first place, and it closes k82's still-open risk that the alpha-0 `Blend`
   *   material writes depth and occludes the environment geometry behind the workbench. The material is
   *   deliberately left as it is.
   *
   * Dismissal from that region is owned by the stage tap's `VOID_DISMISS` outcome, which needs the ray to
   * reach NOTHING there. That makes it depend on nothing hittable sitting behind the slab, which is not
   * knowable statically — the `ViriViriStageTap` diagnostic line reports whatever absorbs the ray.
   */
  private fun hideOuterDismissHitLayer() {
    val entity = outerDismissEntity ?: return
    entity.setComponent(Visible(false))
    Log.i(WORKBENCH_TRACE_TAG, "outerDismiss layer hidden and non-hittable")
  }

  /**
   * Scheme A carrier split (2026-09-09): the grabbable ANCHOR is a non-Panel entity carrying a
   * whole-surface [IsdkBoxCollider] + [IsdkGrabbable] — unlike IsdkPanelGrabHandle, a box
   * collider has no "content area", so the ENTIRE bar strip is grabbable (the panel handle only
   * ever produced edge/corner colliders → the "outer ring only" bug).
   *
   * The visible bar (icon + label + fade) stays a Panel, parented to the anchor as a pure
   * visual child. The two raycasts are independent (SceneObject mesh ray → hover,
   * ISDK native collider ray → grab), so both coexist on the same spot.
   */
  private fun createWorkbenchAnchor(initialPose: Pose, persistedStageY: Float) {
    val anchorWorldY = persistedStageY - currentBarOffsetY()
    // 1) Grab layer: non-Panel anchor with a full-strip box collider.
    val anchor =
        Entity.create(
            listOf(
                Transform(initialPose * Pose(Vector3(0f, anchorWorldY, 2f))),
                IsdkBoxCollider(
                    size =
                        Vector3(
                            GRAB_BAR_WIDTH_METERS,
                            GRAB_BAR_HEIGHT_METERS,
                            GRAB_BAR_HIT_DEPTH_METERS,
                        ),
                    offset = Vector3(0f, 0f, GRAB_BAR_HIT_FORWARD_OFFSET),
                ),
                IsdkGrabbable(enabled = !inFrameMode && !spatialManipulationSystem.hasActiveControllers()),
            )
        )
    workbenchRootEntity = anchor
    Log.i(WORKBENCH_TRACE_TAG, "workbenchAnchor created worldY=$anchorWorldY")

    // 2) Visual layer: spawn the bar panel (icon/label/fade) and parent it to the anchor.
    val visual = Entity(R.id.grab_bar_panel)
    grabBarEntity = visual
    visual.setComponents(
        listOf(
            Panel(R.id.grab_bar_panel),
            Transform(Pose(Vector3(0f, 0f, 0f), Quaternion(0f, 0f, 0f))),
            TransformParent(anchor),
        )
    )
    visual.setComponent(Visible(!inFrameMode))
    // Start at the idle fade level (fade in on hover is driven by GrabBarHoverSystem).
    visual.setComponent(PanelLayerAlpha(GRAB_BAR_IDLE_ALPHA))
    Log.i(
        WORKBENCH_TRACE_TAG,
        "grabBarVisual parented hasPanel=${visual.tryGetComponent<Panel>() != null}",
    )
  }

  /** Distance from the stage centre down to the bar centre (bar under the video bottom + gap). */
  private fun currentBarOffsetY(): Float {
    val gapPlusHalf = GRAB_BAR_HEIGHT_METERS / 2f + GRAB_BAR_BOTTOM_GAP_METERS
    // [grabBarContentHalfHeight] already carries the stage scale because every content quad is
    // computed from the scaled stage footprint (see [scaledStageWidth] / [scaledStageHeight]).
    return grabBarContentHalfHeight + gapPlusHalf
  }

  /** Stage-local +Y offset above the bar anchor so the video centre sits at the authored height. */
  private fun currentStageAnchorOffsetY(): Float = currentBarOffsetY()

  /**
   * Stage footprint in metres with the shared stage scale already BAKED IN.
   *
   * The controller supplies one layout for all panels. Size is baked into shapes;
   * the renderer keeps native scale at one and commits surface/axis carrier poses together.
   */
  private fun scaledStageWidth(): Float = currentPlaybackStageGeometry().viewport.widthMeters

  private fun scaledStageHeight(): Float = currentPlaybackStageGeometry().viewport.heightMeters

  // ---------------------------------------------------------------------------------------------
  // DEBUG-only backdrop-order candidates (task 10-07-workbench-backdrop-layer-order)
  // ---------------------------------------------------------------------------------------------

  /** Compositor roles that participate in the backdrop order probe. */
  private enum class BackdropOrderLayer {
    VIDEO,
    BACKDROP,
    UI_PANEL,
    IMAGE_VIEWER,
  }

  /** One UI panel that takes part in the backdrop-order candidates. */
  private class BackdropOrderPanelTarget(
      val name: String,
      val entity: () -> Entity?,
      val settings: () -> PanelSettings,
  )

  /**
   * Render options for a `UIPanelSettings`, per the active backdrop-order candidate.
   *
   * UI panels are compositor layers, with SDK-generated apertures in the main scene buffer.
   * Use ALPHA_BLEND for transparent roots, glyph edges and the translucent backdrop; the SDK
   * default MASKED mode treats texture alpha as a binary aperture and writes depth at glyphs.
   * Layer zIndex orders the panel textures, while these apertures integrate them with the scene.
   * Transform parenting does not flatten the panels into a single compositor group.
   */
  private fun uiPanelRenderOptions(isBackdrop: Boolean = false): UIPanelRenderOptions =
      if (BuildConfig.DEBUG && backdropOrderUsesMesh(isBackdrop)) {
        // PanelRenderMode.Mesh makes `applyTo` call `setLayerConfig(null)`: ordinary scene geometry that
        // takes part in depth testing instead of a compositor layer.
        UIPanelRenderOptions(PanelRenderMode.Mesh())
      } else {
        UIPanelRenderOptions(
            PanelRenderMode.Layer(layerBlendType = PanelShapeLayerBlendType.ALPHA_BLEND)
        )
      }

  private fun backdropOrderUsesMesh(isBackdrop: Boolean): Boolean =
      when (backdropOrderCandidate) {
        BACKDROP_ORDER_BACKDROP_MESH -> isBackdrop
        BACKDROP_ORDER_ALL_UI_MESH -> true
        else -> false
      }

  /**
   * SDK 0.13.2's typed registrations construct panels directly from settingsCreator and bypass
   * PanelRegistration.config modifiers. Put final ordering in the conversion they actually call.
   * The same settings factory is also used for retained UI reshape and diagnostics.
   */
  private fun UIPanelSettings.withLayerOrder(layer: BackdropOrderLayer): PanelSettings =
      object : PanelSettings {
        override fun toPanelConfigOptions(): PanelConfigOptions =
            this@withLayerOrder.toPanelConfigOptions().apply {
              applyBackdropOrderCandidate(this, layer)
              if (backdropOrderCandidate == BACKDROP_ORDER_ZINDEX) {
                when (layer) {
                  BackdropOrderLayer.BACKDROP -> PlaybackStageTransparency.BACKDROP.orderPanelAperture(this)
                  BackdropOrderLayer.UI_PANEL,
                  BackdropOrderLayer.IMAGE_VIEWER -> PlaybackStageTransparency.WORKBENCH.orderPanelAperture(this)
                  BackdropOrderLayer.VIDEO -> Unit
                }
              }
            }
      }

  /**
   * Writes the candidate's `LayerConfig.zIndex`. Runs AFTER `toPanelConfigOptions()`, which is what the
   * SDK's own `rendering.applyTo` populated, so the mutation wins.
   *
   * No-op outside candidate 1. `LayerConfig()` defaults `zIndex` to 0, so the ordering used here is
   * video (1) < backdrop (2) < workbench panels (4): every role is written explicitly rather than relying
   * on a default that coincides with another role's value.
   */
  private fun applyBackdropOrderCandidate(config: PanelConfigOptions, layer: BackdropOrderLayer) {
    if (backdropOrderCandidate != BACKDROP_ORDER_ZINDEX) return
    config.layerConfig?.zIndex =
        when (layer) {
          BackdropOrderLayer.VIDEO -> VIDEO_LAYER_Z_INDEX
          BackdropOrderLayer.BACKDROP -> BACKDROP_LAYER_Z_INDEX
          BackdropOrderLayer.UI_PANEL -> UI_PANEL_LAYER_Z_INDEX
          BackdropOrderLayer.IMAGE_VIEWER -> UI_PANEL_LAYER_Z_INDEX + 1
        }
  }

  /**
   * Cycles to the next backdrop-order candidate and applies it to the live panels, without a restart.
   *
   * Invalidates the shared stage transaction; other workbench panels retain their own settings.
   *
   * DEBUG-only: a release build stays on candidate 0 and this is a no-op.
   */
  private fun cycleBackdropOrderCandidate() {
    if (!BuildConfig.DEBUG) return
    backdropOrderCandidate = (backdropOrderCandidate + 1) % BACKDROP_ORDER_CANDIDATE_COUNT
    applyBackdropOrderCandidateLive()
    syncBackdropOrderUi()
  }

  private fun applyBackdropOrderCandidateLive() {
    requestStageGeometry()
    val detail = reshapeUiPanelsForBackdropOrder()
    // One line per switch, on a fixed tag, carrying the candidate AND the values actually written, so a
    // device session can line "what I set" up against "what I see".
    Log.i(
        BACKDROP_ORDER_TAG,
        "candidate=$backdropOrderCandidate (${BACKDROP_ORDER_CANDIDATE_LABELS[backdropOrderCandidate]}) " +
            "video{${describeBackdropOrderConfig(videoLayerProbeConfig())}} " +
            "backdrop{${describeBackdropOrderConfig(overlayProbeConfig(isBackdrop = true))}} " +
            "danmaku{${describeBackdropOrderConfig(overlayProbeConfig(isBackdrop = false))}} " +
            detail,
    )
  }

  /**
   * Rebuilds and reshapes every non-overlay `UIPanelSettings` panel from its own settings factory, with
   * the candidate applied. Panels whose scene object has not been created yet (or whose reshape the SDK
   * refuses) are reported rather than silently skipped.
   */
  private fun reshapeUiPanelsForBackdropOrder(): String =
      backdropOrderPanelTargets()
          .joinToString(" ") { target ->
            val settings = target.settings()
            val config = settings.toPanelConfigOptions()
            val written = describeBackdropOrderConfig(config)
            val entity = target.entity()
            if (entity == null) {
              "${target.name}{$written skipped=no-entity}"
            } else {
              val panel =
                  systemManager.findSystem<SceneObjectSystem>().getSceneObject(entity)?.getNow(null)
                      as? PanelSceneObject
              if (panel == null) {
                "${target.name}{$written skipped=no-scene-object}"
              } else {
                runCatching { panel.reshape(config) }
                    .fold(
                        onSuccess = { "${target.name}{$written}" },
                        onFailure = { error ->
                          "${target.name}{$written reshape-failed=${error.javaClass.simpleName}}"
                        },
                    )
              }
            }
          }

  /** Every UI panel whose relative order against the backdrop the candidates can affect. */
  private fun backdropOrderPanelTargets(): List<BackdropOrderPanelTarget> =
      mutableListOf<BackdropOrderPanelTarget>().apply {
        add(BackdropOrderPanelTarget("controls_id", { Entity(R.id.controls_id) }, ::controlsPanelSettings))
        add(
            BackdropOrderPanelTarget(
                "video_selector_panel",
                { Entity(R.id.video_selector_panel) },
                ::selectorPanelSettings,
            )
        )
        add(BackdropOrderPanelTarget("mr_panel", { Entity(R.id.mr_panel) }, ::mrPanelSettings))
        add(BackdropOrderPanelTarget("mode_panel", { Entity(R.id.mode_panel) }, ::modePanelSettings))
        add(
            BackdropOrderPanelTarget(
                "center_content_panel",
                { centerContentEntity },
                ::centerContentPanelSettings,
            )
        )
        add(
            BackdropOrderPanelTarget(
                "input_method_panel",
                { inputMethodPanelEntity },
                ::inputMethodPanelSettings,
            )
        )
        add(BackdropOrderPanelTarget("image_viewer_panel", { imageViewerEntity }, ::imageViewerPanelSettings))
        add(BackdropOrderPanelTarget("grab_bar_panel", { grabBarEntity }, ::grabBarPanelSettings))
        add(BackdropOrderPanelTarget("input_method_grab_bar_panel", { inputMethodGrabBarEntity }, ::inputMethodGrabBarSettings))
        add(
            BackdropOrderPanelTarget(
                "wrist_quick_controls_panel",
                { wristQuickControlsPanelEntity },
                ::wristQuickControlsPanelSettings,
            )
        )
      }

  /** Creation config at the current layout, not a readback of a retained native layer. */
  private fun videoLayerProbeConfig(): PanelConfigOptions =
      stageVideoPanelConfig(playbackStageController.layout.videoLayer, VIDEO_LAYER_Z_INDEX)

  /** An overlay config from the same factory used by the stage batch renderer. */
  private fun overlayProbeConfig(isBackdrop: Boolean): PanelConfigOptions {
    val geometry = currentPlaybackStageGeometry()
    val content = geometry.viewport
    return stageOverlayPanelSettings(
            content.widthMeters,
            content.heightMeters,
            geometry.curvature,
            isBackdrop = isBackdrop,
        )
        .toPanelConfigOptions()
  }

  private fun describeBackdropOrderConfig(
      config: PanelConfigOptions,
  ): String {
    // Report the actual factory result; diagnostics must not repair the configuration they inspect.
    val renderMode = if (config.layerConfig == null) "Mesh" else "Layer"
    return "renderMode=$renderMode layerZIndex=${config.layerConfig?.zIndex ?: "none"} " +
        "blend=${config.layerBlendType} customMesh=${config.sceneMeshCreator != null}"
  }

  private fun cycleBackdropOrderCandidateLabel(): String =
      if (!BuildConfig.DEBUG) {
        "1 ${BACKDROP_ORDER_CANDIDATE_LABELS[BACKDROP_ORDER_ZINDEX]} (release)"
      } else {
        "$backdropOrderCandidate ${BACKDROP_ORDER_CANDIDATE_LABELS[backdropOrderCandidate]}"
      }

  private fun syncBackdropOrderUi() {
    backdropOrderStatus?.text = "backdrop order: ${cycleBackdropOrderCandidateLabel()}"
  }

  private fun syncStageTapGuardUi() {
    stageTapGuardButton?.text =
        "Stage tap guard: ${if (stagePrimaryActionOcclusionGuardEnabled) "ON" else "OFF"}"
  }

  /**
   * DEBUG-only switch for the stage trigger's panel-occlusion guard
   * ([AnalogMediaStageTuningSystem]'s `stagePrimaryActionOcclusionGuardEnabled`).
   *
   * The guard cannot be settled statically: `StageRayTargeting` is pure geometry and cannot see a panel in
   * front of the stage plane. Defaults ON (conservative). A release build keeps ON.
   */
  private fun toggleStagePrimaryActionOcclusionGuard() {
    if (!BuildConfig.DEBUG) return
    stagePrimaryActionOcclusionGuardEnabled = !stagePrimaryActionOcclusionGuardEnabled
    Log.i(STAGE_TAP_TAG, "stageTapOcclusionGuard=$stagePrimaryActionOcclusionGuardEnabled")
    syncStageTapGuardUi()
  }

  /**
   * Records the current content half-height; bar/stage anchor geometry derives from it via
   * [currentBarOffsetY] / [currentStageAnchorOffsetY].
   */
  private fun updateGrabBarPose(contentHalfHeightMeters: Float) {
    grabBarContentHalfHeight = contentHalfHeightMeters
    // Re-pin the stage child offset so the video bottom stays above the bar by the gap.
    val stageEntity = Entity(R.id.spatialized_video_panel)
    val pose = stageEntity.tryGetComponent<Transform>()?.transform ?: return
    val newLocalY = currentStageAnchorOffsetY()
    if (kotlin.math.abs(pose.t.y - newLocalY) > 0.0001f) {
      if (isCockpit) {
        // Sizing moves the handle while keeping the stage centre where the user left it.
        workbenchRootEntity?.let { root ->
          val poseAtBar = root.getComponent<Transform>().transform
          val barY = CockpitStageLimits.preserveStageY(poseAtBar.t.y, pose.t.y, newLocalY)
          root.setComponent(Transform(Pose(Vector3(poseAtBar.t.x, barY, poseAtBar.t.z), poseAtBar.q)))
        }
      }
      stageEntity.setComponent(Transform(Pose(Vector3(pose.t.x, newLocalY, pose.t.z), pose.q)))
    }
  }

  private fun loadGLXF(onLoaded: ((GLXFInfo) -> Unit) = {}): Job {
    gltfxEntity = Entity.create()
    return activityScope.launch {
      try {
        glXFManager.inflateGLXF(
            Uri.parse("apk:///scenes/Composition.glxf"),
            rootEntity = gltfxEntity!!,
            onLoaded = onLoaded,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        Log.e(TAG, "Unable to load optional environment scene", error)
        if (!environmentSceneResolved) finishEnvironmentSceneLoad(cockpitAvailable = false)
      }
    }
  }

  override fun onVRReady() {
    super.onVRReady()
    if (!isFirstReadyDone) {
      val initialPose = Pose()
      // Stage grab follows the Horizon OS window model: ISDK drives the grab (the toolkit
      // Grabbable below was the conflict source and is gone). The stage keeps an authored
      // default pose; the persisted user height (Y only) is applied on top. Horizontal
      // position (X/Z) and yaw reset to these authored defaults every launch.
      val persistedStageY = ViriViriApplication.appState.loadWorkbenchStageYOrDefault()
      // Initialize the stage with the persisted scale directly at birth so the canvas matches
      // the danmaku/backdrop overlays from frame one (the state observer's early apply can race
      // panel creation; carrying the value here removes that dependency).
      val initialStageState = ViriViriApplication.appState.state.value
      applyPlaybackStageParameters(initialStageState.playbackDisplayRatio,
          initialStageState.playbackStageScale, initialStageState.playbackCurvature)
      // Seed the content half-height WITH the persisted scale before the anchor is placed, so the
      // bar/stage offset already reflects the loaded canvas size (the content quad re-reports the
      // same value via [updateGrabBarPose] once the aspect is known).
      grabBarContentHalfHeight = currentPlaybackStageGeometry().viewport.halfHeight
      // Scheme A layout order: create the grabbable ANCHOR first (world pose at the handle spot
      // below the video), then create the stage DIRECTLY as its child (stage-local (0,+offset,0))
      // so the video sits exactly above the bar — relative z = 0, no world-root -> reparent step
      // that could recompute the transform wrongly.
      createWorkbenchAnchor(initialPose, persistedStageY)
      Entity(R.id.spatialized_video_panel)
          .setComponents(
              listOf(
                  SpatializedAudioPanel(),
                  Transform(
                      Pose(
                          Vector3(0f, currentStageAnchorOffsetY(), 0f),
                          Quaternion(0f, 0f, 0f),
                      )
                  ),
                  TransformParent(workbenchRootEntity ?: Entity.nullEntity()),
              )
          )
      // Left rail is parented to the MediaStage with a STAGE-LOCAL transform (y=0 tracks the
      // stage height; z = railLocalZ sits it in front of the stage). This makes the rail ride
      // the stage when it is grabbed/lifted, unlike the earlier world-pose reparent mistake.
      Entity(R.id.video_selector_panel)
          .setComponents(
              listOf(
                  Panel(R.id.video_selector_panel),
                  Transform(
                      Pose(
                          // UX: left rail is the vertical mirror of the right rail.
                          Vector3(-layout.railX, 0f, layout.railLocalZ),
                          Quaternion(0f, -layout.railYawDegrees, 0f),
                      )
                  ),
                  TransformParent(Entity(R.id.spatialized_video_panel)),
              )
          )
      Entity(R.id.controls_id)
          .setComponents(
              listOf(
                  Panel(R.id.controls_id),
                  Transform(mediaRoomTransportPose()),
                  TransformParent(Entity(R.id.spatialized_video_panel)),
              )
          )
      Entity(R.id.mr_panel)
          .setComponents(
              listOf(
                  Panel(R.id.mr_panel),
                  Transform(Pose(Vector3(0.0f, layout.navLocalY, layout.navLocalZ), Quaternion(layout.navPitchDegrees, 0f, 0f))),
                  TransformParent(Entity(R.id.spatialized_video_panel)),
              )
          )
      bindCenterContentPanel()
      bindImageViewerPanel()
      // Right rail mirrors the left rail: stage-local transform + parented to the stage.
      Entity(R.id.mode_panel)
          .setComponents(
              listOf(
                  Panel(R.id.mode_panel),
                  Transform(
                      Pose(
                          Vector3(layout.railX, 0f, layout.railLocalZ),
                          Quaternion(0f, layout.railYawDegrees, 0f),
                      )
                  ),
                  TransformParent(Entity(R.id.spatialized_video_panel)),
              )
          )
      createCockpitPanels()
      placeEnvironmentPanels()
      mrPanelPose = (workbenchRootEntity ?: Entity(R.id.spatialized_video_panel))
          .getComponent<Transform>().transform
      Log.i("ViriViriSpatial", "vrReady videoPanelPose=$mrPanelPose")
      createVideoPanel()
      createStageBackdropPanel()
      createDanmakuOverlayPanel()
      createWristQuickControlsPanel()
      canvasHandler.post { traceStageInputTargets() }
      // Retained profile/login routes must be visible immediately after host handoff.
      // Do not apply Quiet Watch first: its slot callback closes account content.
      if (ViriViriApplication.appState.state.value.let { it.selected == null || it.profileOpen || it.accountOpen || it.settingsOpen || it.guestProfileOpen }) {
        dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
      } else if (ViriViriApplication.appState.state.value.engagementOpen) {
        dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenPlayback)
      } else immersivePlaybackCanvasHost.applyInitialState()
      isFirstReadyDone = true
      syncInitialImmersiveEnvironment()
    }
  }

  /**
   * Restores the scene's default stage pose without changing size or curvature.
   * The media room also clears its saved user height.
   */
  fun resetStageYToDefault() {
    if (isCockpit) {
      resetCockpitStage()
      return
    }
    spatialManipulationSystem.cancel()
    val defaultY = ViriViriApplication.appState.resetWorkbenchStageY()
    applyStageWorldY(defaultY)
  }

  /**
   * Resets the grab-bar anchor so the STAGE centre returns to world Y=[y] (bar sits below the
   * stage by [currentBarOffsetY]); stage + all children follow the bar.
   */
  private fun applyStageWorldY(y: Float) {
    val initialPose = Pose()
    val root = workbenchRootEntity ?: Entity(R.id.spatialized_video_panel)
    root.setComponent(
        Transform(initialPose * Pose(Vector3(0f, y - currentBarOffsetY(), 2f), Quaternion(0f, 0f, 0f)))
    )
    Log.i(TAG, "resetStageYToDefault stageY=$y barY=${y - currentBarOffsetY()}")
  }

  /**
   * Creates, on first use, the child entity that carries the video surface.
   *
   * Mirrors the rail panels (`Transform` + `TransformParent` in one component list) so the pose is
   * stage-local. Creation only registers the carrier; the controller commits its absolute
   * curvature offset together with every other layer once the full panel group is ready.
   */
  private fun ensureVideoSurfaceEntity(stageRoot: Entity): Entity {
    videoSurfaceEntity?.let { return it }
    val entity =
        Entity.create(
            listOf(
                Transform(Pose(Vector3(0f, 0f, videoSurfaceBaseLocalZ))),
                TransformParent(stageRoot),
                // SDK raycasts use the video aperture on this carrier. Its dimensions and
                // curvature-axis pose are submitted by the same batch as the video layer.
                Hittable(MeshCollision.LineTest),
            )
        )
    videoSurfaceEntity = entity
    return entity
  }

  // Video Panel
  @androidx.annotation.OptIn(UnstableApi::class)
  private fun createVideoPanel() {
    if (stageClosed) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
      canvasHandler.post { createVideoPanel() }
      return
    }
    runCatching { ensureProductionVideo() }.onFailure {
      Log.e("ViriViriStage", "initial video creation failed; main frame will retry", it)
      requestProductionStageFrame()
    }
    player.videoScalingMode = androidx.media3.common.C.VIDEO_SCALING_MODE_SCALE_TO_FIT
    run {
          player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
          seekBar.thenAccept { bindSeekBarInput(it) }

          // Stage actions belong exclusively to AnalogMediaStageTuningSystem's press edge.
          // A native onClick callback here fires on release and would toggle the workbench twice.

        }

    // The shared player may already have decoded dimensions before this Activity subscribes.
    val size = player.videoSize
    playbackStageController.setVideoSize(size.width, size.height, size.pixelWidthHeightRatio)
    requestStageGeometry()
  }

  private fun ensureProductionVideo() {
    check(Looper.myLooper() == Looper.getMainLooper())
    check(!stageClosed)
    val entity = ensureVideoSurfaceEntity(Entity(R.id.spatialized_video_panel))
    val geometry = playbackStageController.layout.videoLayer
    val video = productionVideo ?: run {
      val output = stagePanelRenderer.createVideoOutput(scene, geometry)
      if (output.surface?.isValid != true) {
        output.destroy()
        error("Invalid production video Surface")
      }
      val objects = systemManager.findSystem<SceneObjectSystem>()
      RetainedStageVideoOutput(
          output = output,
          createPresentation = { retained, next ->
            val presentation = stagePanelRenderer.createVideoPresentation(scene, entity, retained, next)
            try {
              applyVideoBrightness(presentation)
              objects.addSceneObject(entity, CompletableFuture.completedFuture(presentation.sceneObject))
            } catch (error: Exception) {
              objects.removeSceneObject(entity)
              presentation.destroy()
              throw error
            }
            if (BuildConfig.DEBUG) {
              Log.i("ViriViriStage", "video shape=${presentation.shape.layer?.javaClass?.simpleName} " +
                  "size=${next.content.widthMeters}x${next.content.heightMeters} " +
                  "radius=${next.curvature.radiusOrNull()} carrierZ=${next.localPose().t.z} " +
                  "mesh=${presentation.sceneObject.mesh?.handle} surface=${System.identityHashCode(retained.surface)}")
            }
            presentation
          },
          destroyPresentation = {
            objects.removeSceneObject(entity)
            it.destroy()
          },
      ).also { productionVideo = it }
    }
    video.updateGeometry(geometry)
    // Only Activity lifecycle/handoff can bind an output, never an ordinary geometry commit.
    if (!productionVideoOutputAttached) {
      val surface = checkNotNull(video.output.surface)
      attachImmersiveOutput(surface)
      productionVideoOutputAttached = true
      Log.i("ViriViriStage", "video output attached surface=${System.identityHashCode(surface)}")
    }
  }

  /** The decoder must no longer reference the Surface before the SDK releases it. */
  private fun disposeProductionVideo() {
    val video = productionVideo ?: return
    video.output.surface?.let(ViriViriApplication.appState.playerSession::detachSurface)
    video.clearPresentation()
    video.output.destroy()
    productionVideo = null
    productionVideoOutputAttached = false
  }

  // Movies Controller panel
  /**
   * `UIPanelSettings` for the transport strip.
   *
   * Named (rather than inline in the registration) because the backdrop-order candidates have to rebuild
   * the very same settings to reshape this panel at runtime — see [reshapeUiPanelsForBackdropOrder].
   */
  private fun controlsPanelSettings(): PanelSettings =
      UIPanelSettings(
          shape = QuadShapeOptions(width = 1.32f, height = TRANSPORT_PANEL_HEIGHT_METERS),
          display = DpDisplayOptions(width = 460f, height = 96f, dpi = 600),
          input = PanelInputOptions(ButtonBits.ButtonA or ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun immersiveToolsRegistration(): PanelRegistration =
      ViewPanelRegistration(
          R.id.immersive_playback_tools,
          dynamicViewCreator = { _, context -> ImmersivePlaybackToolsView(context).apply {
            attachLifecycleToRootView(this)
            val compose = ComposeView(context)
            compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            compose.setThemedContent {
              playbackTool?.let { tool ->
                val app = ViriViriApplication.appState
                val ui by app.state.collectAsState()
                androidx.compose.runtime.LaunchedEffect(ui.selected?.identity) {
                  if (toolIdentity != ui.selected?.identity) closePlaybackTool()
                }
                if (tool == ImmersiveTool.TRANSPORT_OPTIONS || tool == ImmersiveTool.CAPTIONS) {
                  val menu = if (tool == ImmersiveTool.CAPTIONS) {
                    val identity = ui.selected?.identity
                    val captions = app.playerSession.captions
                    val state by captions.menu.collectAsState()
                    val renderedMenu = state
                    androidx.compose.runtime.LaunchedEffect(identity, renderedMenu.account) {
                      if (playbackTool == ImmersiveTool.CAPTIONS && toolIdentity == identity) app.loadCaptionTracks(identity)
                    }
                    val items = renderedMenu.items()
                    ImmersiveOptionMenu(androidx.compose.ui.res.stringResource(R.string.playback_captions), items.map { it.label },
                        selected = items.indexOfFirst { it.isSelected(renderedMenu.selected) },
                        disabledIndices = items.indices.filter { !items[it].enabled }.toSet(),
                        actionIndex = items.indexOfFirst { it.fetchWithAccount }) { index ->
                      val item = items.getOrNull(index)
                      if (item?.enabled == true) {
                        if (item.fetchWithAccount) {
                          if (manipulationForeground && !stageClosed && playbackTool == ImmersiveTool.CAPTIONS &&
                              toolIdentity == identity) {
                            app.loadCaptionTracks(identity, accountRetryFrom = renderedMenu)
                          }
                        } else {
                          captions.select(item.track)
                        }
                      }
                    }
                  } else playbackOptions
                  ImmersiveTransportOptions(menu, volumeSliderValue,
                      onVolume = { player.volume = it },
                      registerStickScroll = ::registerStickScroll, onClose = ::closePlaybackTool)
                } else ImmersivePlaybackTools(
                    ViriViriApplication.appState, tool, toolPosition, player.duration,
                    frameSubtitles, frameDanmaku, { frameSubtitles = !frameSubtitles },
                    { frameDanmakuCreated = true; frameDanmaku = !frameDanmaku },
                    onSeek = { toolPosition = it.coerceIn(0L, player.duration.coerceAtLeast(0L)) },
                    onConfirm = {
                      if (ui.selected?.identity == toolIdentity && ui.appliedPlaybackGeneration == seekDragGeneration &&
                          !ui.isResolvingPlayback && player.isCurrentMediaItemSeekable && player.duration > 0) {
                        player.seekTo(toolPosition.coerceIn(0L, player.duration))
                      }
                      closePlaybackTool()
                    },
                    onHide = { showPlaybackTool(ImmersiveTool.FRAME_HIDDEN) },
                    onClose = ::closePlaybackTool,
                    stickInput = ::registerImmersiveSeekStick,
                    capture = ::captureImmersiveFrame,
                )
              }
            }
            addView(compose, MATCH_PARENT, MATCH_PARENT)
          } },
          settingsCreator = {
            UIPanelSettings(
                shape = QuadShapeOptions(width = 1.54f, height = PLAYBACK_TOOLS_HEIGHT_METERS),
                display = DpDisplayOptions(width = 600f, height = 324f, dpi = 600),
                rendering = uiPanelRenderOptions(),
                style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
            ).withLayerOrder(BackdropOrderLayer.UI_PANEL)
          },
      )

  private var toolIdentity: MediaIdentity? = null

  private fun registerImmersiveSeekStick(callback: (Int, Int) -> Unit): () -> Unit {
    immersiveSeekStick = callback
    return { if (immersiveSeekStick === callback) immersiveSeekStick = null }
  }

  private fun showPlaybackTool(tool: ImmersiveTool, anchor: View? = null) {
    val wasInFrameMode = inFrameMode
    if (stageClosed || (wasInFrameMode && !tool.isolatesPlaybackStage)) return
    val entity = toolsEntity ?: Entity.createPanelEntity(
        R.id.immersive_playback_tools,
        Transform(Pose()),
        TransformParent(Entity(R.id.spatialized_video_panel)),
        Visible(false),
    ).also { toolsEntity = it }
    val preview = tool == ImmersiveTool.PREVIEW
    val options = tool == ImmersiveTool.TRANSPORT_OPTIONS || tool == ImmersiveTool.CAPTIONS
    val stage = Entity(R.id.spatialized_video_panel)
    if (options) {
      val transport = Entity(R.id.controls_id)
      val controlsPose = worldPoseOf(transport) ?: return
      val upright = worldPoseOf(stage)?.q ?: Quaternion()
      val topEdge = controlsPose * Vector3(transportAnchorX(anchor), TRANSPORT_PANEL_HEIGHT_METERS / 2f, 0f)
      // The options card is bottom-aligned in its panel. Place that lower edge above
      // and behind the tilted controls, with the card upright relative to the stage.
      val centre = topEdge + upright * Vector3(
          0f, PLAYBACK_TOOLS_HEIGHT_METERS / 2f + TRANSPORT_MENU_GAP_METERS, TRANSPORT_MENU_DEPTH_METERS,
      )
      entity.setComponent(TransformParent(transport))
      entity.setComponent(Transform(controlsPose.inverse() * Pose(centre, upright)))
    } else {
      playbackOptions = null
      entity.setComponent(TransformParent(stage))
      entity.setComponent(Transform(Pose(Vector3(
          0f, layout.transportLocalY + if (preview) 0.62f else 0.22f, layout.transportLocalZ - 0.04f,
      ))))
    }
    val collision = if (preview) MeshCollision.NoCollision else MeshCollision.LineTest
    toolIdentity = ViriViriApplication.appState.state.value.selected?.identity
    playbackTool = tool
    if (tool.suppressesTransport) animateControllerVisibility(false)
    if (wasInFrameMode != inFrameMode) syncFramePanelIsolation()
    if (entity.tryGetComponent<Panel>()?.hittable != collision) {
      entity.setComponent(Panel(R.id.immersive_playback_tools, collision))
    }
    val scale = tool.panelScale
    // The same entity serves menus and seek; set its full scale again for those tools.
    entity.setComponent(Scale(Vector3(scale, scale, scale)))
    entity.setComponent(Hittable(if (tool == ImmersiveTool.FRAME_HIDDEN) MeshCollision.NoCollision else collision))
    entity.setComponent(Visible(tool != ImmersiveTool.FRAME_HIDDEN))
  }

  private fun closePlaybackTool() {
    val tool = playbackTool ?: return
    immersiveSeekStick = null
    playbackOptions = null
    playbackTool = null
    toolsEntity?.let {
      it.setComponent(Hittable(MeshCollision.NoCollision))
      it.setComponent(Visible(false))
    }
    if (stageClosed) return
    if (tool.isolatesPlaybackStage) syncFramePanelIsolation()
    val restoreTransport = if (isCockpit) CockpitDockAction.PLAYBACK in cockpitDockSelection.value
        else ::immersivePlaybackCanvasHost.isInitialized &&
            immersivePlaybackCanvasHost.state.canvas != PlaybackCanvas.QUIET_WATCH
    if (tool != ImmersiveTool.PREVIEW && manipulationForeground && restoreTransport) {
      showTransportOverlay()
    }
  }

  private fun syncFramePanelIsolation() {
    grabBarEntity?.setComponent(Visible(!inFrameMode))
    if (inFrameMode) {
      spatialManipulationSystem.cancel()
      // The stage root must stay visible; its hand grab collider is separate from the bar panel.
      workbenchRootEntity?.setComponent(IsdkGrabbable(enabled = false))
    }
    syncDanmakuOutput()
    refreshWorkbenchModules()
  }

  private fun openImmersiveSeek() {
    if (!player.isCurrentMediaItemSeekable || player.duration <= 0 || inFrameMode) return
    val ui = ViriViriApplication.appState.state.value
    if (ui.isResolvingPlayback || ui.selected == null || ui.appliedPlaybackIdentity != ui.selected.identity) return
    seekDragGeneration = ui.appliedPlaybackGeneration
    toolPosition = player.currentPosition.coerceIn(0L, player.duration)
    showPlaybackTool(ImmersiveTool.SEEK)
  }

  private fun openImmersiveFrame() {
    if (stageClosed || !player.isCurrentMediaItemSeekable || player.duration <= 0) return
    val session = ViriViriApplication.appState.playerSession
    frameSubtitles = session.captions.menu.value.selected != null
    frameDanmaku = session.danmakuVisible.value
    frameDanmakuCreated = frameDanmaku
    showPlaybackTool(ImmersiveTool.FRAME)
    player.pause()
  }

  private suspend fun captureImmersiveFrame(): android.graphics.Bitmap {
    val surface = productionVideo?.output?.surface ?: throw java.io.IOException(getString(R.string.frame_picture_unready))
    val geometry = playbackStageController.appliedLayout?.geometry ?: throw java.io.IOException(getString(R.string.frame_dimensions_unready))
    val size = player.videoSize
    if (size.width <= 0 || size.height <= 0) throw java.io.IOException(getString(R.string.frame_picture_unready))
    val frame = ViriViriApplication.appState.playerSession.renderedFrame.value
    val width = (size.width * size.pixelWidthHeightRatio).toInt().coerceAtLeast(1)
    val bitmap = copyImmersiveVideoFrame(surface, canvasHandler, width, size.height)
    try {
      if (surface !== productionVideo?.output?.surface || frame !== ViriViriApplication.appState.playerSession.renderedFrame.value) {
        throw java.io.IOException(getString(R.string.frame_picture_retry))
      }
      if (frameDanmaku || frameSubtitles) overlayCapture?.invoke()?.let { layer ->
        val readable = if (layer.config == android.graphics.Bitmap.Config.HARDWARE) {
          layer.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        } else layer
        try {
          if (readable != null) compositeImmersiveOverlay(bitmap, readable, geometry)
        } finally {
          if (readable !== layer) readable?.recycle()
          layer.recycle()
        }
      }
      return bitmap
    } catch (error: Exception) {
      bitmap.recycle()
      throw error
    }
  }

  private fun canQuickSeek(): Boolean {
    val ui = ViriViriApplication.appState.state.value
    return !ui.isResolvingPlayback && ui.selected != null && ui.appliedPlaybackIdentity == ui.selected.identity &&
        player.isCurrentMediaItemSeekable && player.duration > 0
  }

  private fun quickSeek(direction: Int) {
    if (!canQuickSeek()) return
    val seconds = ViriViriApplication.appState.state.value.playbackPreferences.seekSeconds
    player.seekTo((player.currentPosition + direction * seconds * 1_000L).coerceIn(0L, player.duration))

  }

  private fun bindSeekBarInput(bar: SeekBar) {
    fun updatePosition(event: MotionEvent) {
      val width = (bar.width - bar.paddingLeft - bar.paddingRight).coerceAtLeast(1)
      var fraction = ((event.x - bar.paddingLeft) / width).coerceIn(0f, 1f)
      if (bar.layoutDirection == View.LAYOUT_DIRECTION_RTL) fraction = 1f - fraction
      val position = (bar.min + fraction.toDouble() * (bar.max - bar.min)).toLong()
      seekDragPositionMs = position
      toolPosition = position
      bar.progress = position.toInt()
      syncTransportTimeline()
    }

    bar.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          if (!canQuickSeek()) return@setOnTouchListener false
          isSeeking = true
          seekDragGeneration = ViriViriApplication.appState.state.value.appliedPlaybackGeneration
          bar.parent?.requestDisallowInterceptTouchEvent(true)
          updatePosition(event)
          showPlaybackTool(ImmersiveTool.PREVIEW)
        }
        MotionEvent.ACTION_MOVE -> if (isSeeking) updatePosition(event)
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (isSeeking) {
          val ui = ViriViriApplication.appState.state.value
          if (event.actionMasked == MotionEvent.ACTION_UP && canQuickSeek() && seekDragGeneration == ui.appliedPlaybackGeneration) {
            updatePosition(event)
            seekDragPositionMs?.let(player::seekTo)
          }
          isSeeking = false
          seekDragPositionMs = null
          bar.parent?.requestDisallowInterceptTouchEvent(false)
          if (playbackTool == ImmersiveTool.PREVIEW) closePlaybackTool()
          syncTransportTimeline()
        }
      }
      true
    }
    bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
      override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
        if (fromUser && !isSeeking && canQuickSeek()) player.seekTo(progress.toLong())
      }
      override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
      override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    })
  }

  private fun controlsPanelRegistration(): PanelRegistration {
    return LayoutXMLPanelRegistration(
        R.id.controls_id,
        layoutIdCreator = { R.layout.controls },
        settingsCreator = { controlsPanelSettings() },
        panelSetupWithRootView = { rootView, _, _ ->
          applyNativeTransportTheme(rootView, ViriViriApplication.uiTheme)
          val localSeekBar = rootView.findViewById<SeekBar>(R.id.seek_bar)!!
          seekBar.complete(localSeekBar)
          elapsedTime.complete(rootView.findViewById(R.id.elapsed_time))
          durationTime.complete(rootView.findViewById(R.id.duration_time))
          syncTransportTimeline()
          startTransportTimelineUpdates()

          val browseButton = rootView.findViewById<Button>(R.id.browse_button)!!
          browseButton.setOnClickListener { openBrowseCanvas() }

          val volumeButtonLocal = rootView.findViewById<Button>(R.id.volume_button)!!
          volumeButton.complete(volumeButtonLocal)
          syncPlaybackVolumeLabel()
          volumeButtonLocal.setOnClickListener { showPlaybackVolumeMenu(volumeButtonLocal) }

          val qualityButtonLocal = rootView.findViewById<Button>(R.id.quality_button)!!
          qualityButton.complete(qualityButtonLocal)
          syncPlaybackQualityLabel(ViriViriApplication.appState.state.value.playbackQuality)
          qualityButtonLocal.setOnClickListener { showPlaybackQualityMenu(qualityButtonLocal) }

          val speedButtonLocal = rootView.findViewById<Button>(R.id.speed_button)!!
          speedButton.complete(speedButtonLocal)
          syncPlaybackSpeedLabel()
          speedButtonLocal.setOnClickListener { showPlaybackSpeedMenu(speedButtonLocal) }

          val app = ViriViriApplication.appState
          val danmakuButton = rootView.findViewById<Button>(R.id.danmaku_button)
          if (app.supports(PlatformFeature.DANMAKU)) {
            val session = app.playerSession
            danmakuButton.setOnClickListener { session.setDanmakuVisible(!session.danmakuVisible.value) }
          } else danmakuButton.visibility = View.GONE

          val stageSettingsButton = rootView.findViewById<Button>(R.id.stage_settings_button)
          stageSettingsButton.setOnClickListener { showStageSettingsMenu(stageSettingsButton) }

          rootView.findViewById<View>(R.id.elapsed_time).setOnClickListener { openImmersiveSeek() }
          val playPauseButtonLocal = rootView.findViewById<Button>(R.id.play_pause_button)!!
          playPauseButton.complete(playPauseButtonLocal)
          syncPlaybackControls()
          playPauseButtonLocal.setOnClickListener { togglePlay() }

          val backButton = rootView.findViewById<Button>(R.id.back_button)!!
          backButton.setOnClickListener { quickSeek(-1) }

          val forwardButton = rootView.findViewById<Button>(R.id.forward_button)!!
          forwardButton.setOnClickListener { quickSeek(1) }

          controllerView = rootView
          updateTransportLanguage(rootView)
          applyTransportOverlayVisibility(transportOverlayVisible)

        },
    )
  }

  private fun updateTransportLanguage(root: View) {
    listOf(
        R.id.browse_button to R.string.browse_videos,
        R.id.play_pause_button to R.string.playback_play_pause,
        R.id.volume_button to R.string.playback_volume,
        R.id.quality_button to R.string.playback_quality,
        R.id.speed_button to R.string.playback_speed,
        R.id.stage_settings_button to R.string.playback_settings,
    ).forEach { (id, resource) ->
      root.findViewById<View>(id).apply {
        contentDescription = getString(resource)
        if (id != R.id.stage_settings_button) tooltipText = contentDescription
      }
    }
    root.findViewById<Button>(R.id.stage_settings_button).text = getString(R.string.nav_settings)
    root.findViewById<Button>(R.id.danmaku_button).text = getString(R.string.danmaku_label)
    val app = ViriViriApplication.appState
    updateSeekButtonLabels(root, app.state.value.playbackPreferences.seekSeconds)
    updateDanmakuButton(root, app.playerSession.danmakuVisible.value)
  }

  private fun updateGrabBarLanguage(root: View) {
    root.findViewById<View>(R.id.grab_bar_icon).contentDescription = getString(R.string.grab_bar_desc)
    root.findViewById<TextView>(R.id.grab_bar_label).text = getString(R.string.grab_bar_hint)
  }

  private fun updateSeekButtonLabels(root: View, seconds: Int) {
    root.findViewById<View>(R.id.back_button).apply {
      contentDescription = getString(R.string.playback_rewind_seconds, seconds)
      tooltipText = contentDescription
    }
    root.findViewById<View>(R.id.forward_button).apply {
      contentDescription = getString(R.string.playback_forward_seconds, seconds)
      tooltipText = contentDescription
    }
  }

  private fun centerContentPanelSettings(): PanelSettings =
      UIPanelSettings(
          // UX: center Search/List stays readable at three columns without retaining a high-resolution panel buffer.
          shape = QuadShapeOptions(width = layout.centerWidth, height = layout.centerHeight),
          display = DpDisplayOptions(width = 768f, height = 615f, dpi = 512),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun centerContentPanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.center_content_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              setThemedContent {
                // UX: blank centre-panel space dismisses only from the WORKBENCH_EMPTY route
                // (see RecommendationUi.CenterContentWorkspace). Outside the Workbench,
                // WorkbenchOuterDismiss still owns dismissal.
                ImmersiveCenterContentPanel(
                    appState = ViriViriApplication.appState,
                    onVideoSelected = ::onWorkbenchVideoSelected,
                    historyVisible = centerHistoryVisible,
                    onHistoryVisibilityChange = { centerHistoryVisible = it },
                    onDismissWorkbench = { dismissWorkbenchFromCenterContent("centerPanelBlank") },
                    onReturnToPlayback = ::returnVideoFromImmersivePage,
                    showMessages = centerMessageHostVisible,
                )
              }
            }
          },
          settingsCreator = { centerContentPanelSettings() },
      )

  private fun imageViewerPanelSettings(): PanelSettings =
      UIPanelSettings(
          shape = QuadShapeOptions(width = 0.95f, height = 1.10f),
          display = DpDisplayOptions(width = 486f, height = 563f, dpi = 512),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.IMAGE_VIEWER)

  private fun imageViewerPanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.image_viewer_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              setThemedContent {
                ImageViewerPanel(ViriViriApplication.appState.imageViewer,
                    hostKey = this@SpatialVideoSampleActivity, hostActive = imageViewerHostResumed && imageViewerPanelVisible, onShare = { intent ->
                  if (!engagementHostResumed || stageClosed || isFinishing || isDestroyed) false
                  else try { startActivity(intent); true }
                  catch (_: android.content.ActivityNotFoundException) { false }
                  catch (_: SecurityException) { false }
                })
              }
            }
          },
          settingsCreator = { imageViewerPanelSettings() },
      )

  private fun inputMethodPanelSettings(): PanelSettings =
      UIPanelSettings(
          shape = QuadShapeOptions(width = 0.44f, height = 0.18469136f),
          display = DpDisplayOptions(width = 832f, height = 348f, dpi = 512),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun inputMethodPanelRegistration(): PanelRegistration {
    val windowPolicy = NonFocusableToolPanelWindow()
    return ComposeViewPanelRegistration(
          R.id.input_method_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              windowPolicy.observeRoot(this)
              setThemedContent { ImmersiveInputMethodPanel(
                  appState = ViriViriApplication.appState,
                  captureInputAdmission = inputPanelHost::captureInputAdmission,
              ) }
            }
          },
          settingsCreator = { inputMethodPanelSettings() },
          panelSetupWithComposeView = windowPolicy::bind,
      )
  }

  private fun inputMethodGrabBarSettings(): PanelSettings =
      UIPanelSettings(
          shape = QuadShapeOptions(width = 0.10f, height = 0.036f),
          display = DpDisplayOptions(width = 178f, height = 64f, dpi = 160),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun inputMethodGrabBarRegistration(): PanelRegistration {
    val windowPolicy = NonFocusableToolPanelWindow()
    return ComposeViewPanelRegistration(
          R.id.input_method_grab_bar_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              windowPolicy.observeRoot(this)
              setThemedContent { ImmersiveInputGrabBar(
                  onReset = inputPanelHost::resetToDefault,
                  captureInputAdmission = inputPanelHost::captureInputAdmission,
              ) }
            }
          },
          settingsCreator = { inputMethodGrabBarSettings() },
          panelSetupWithComposeView = windowPolicy::bind,
      )
  }

  private fun stageBackdropPanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.stage_backdrop_panel,
          composeViewCreator = { _, context -> ComposeView(context).apply { setThemedContent { StageBackdrop() } } },
          settingsCreator = {
            val geometry = currentPlaybackStageGeometry()
            val content = geometry.backdropContent
            stageOverlayPanelSettings(
                content.widthMeters,
                content.heightMeters,
                geometry.curvature,
                isBackdrop = true,
            )
          },
      )

  private fun danmakuOverlayPanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.danmaku_overlay_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              setThemedContent {
                val app = ViriViriApplication.appState
                val ui by app.state.collectAsState()
                val environment by immersiveEnvironmentUi.collectAsState()
                val danmakuVisible by app.playerSession.danmakuVisible.collectAsState()
                val layer = rememberGraphicsLayer()
                DisposableEffect(layer) {
                  val reader: suspend () -> android.graphics.Bitmap = { layer.toImageBitmap().asAndroidBitmap() }
                  overlayCapture = reader
                  onDispose { if (overlayCapture === reader) overlayCapture = null }
                }
                BoxWithConstraints(Modifier.fillMaxSize().immersiveMeshBrightness(environment.videoBrightness)) {
                  val panelHeight = maxHeight
                  val panelWidth = maxWidth
                  Box(Modifier.fillMaxSize().drawWithContent {
                    if (inFrameMode) {
                      layer.record { this@drawWithContent.drawContent() }
                      drawLayer(layer)
                    } else drawContent()
                  }) {
                    DanmakuOverlay(
                        DanmakuOverlayProps(
                            playbackRequest = ui.appliedDanmakuRequest()?.takeIf {
                              (if (inFrameMode) frameDanmakuCreated else danmakuVisible) && app.supports(PlatformFeature.DANMAKU)
                            },
                            streamSourceFor = app::danmakuStreamSource,
                            playerPositionMs = { player.currentPosition },
                            isPlaying = { player.isPlaying },
                        ),
                        visible = if (inFrameMode) frameDanmaku else danmakuVisible,
                        cockpitFrames = cockpitDanmakuFrames,
                    )
                    val captions = if (!ui.isResolvingPlayback && ui.selected?.identity == ui.appliedPlaybackIdentity &&
                        (!inFrameMode || frameSubtitles)) {
                      playbackCaptionText(app.playerSession)
                    } else ""
                    if (captions.isNotBlank()) {
                      val geometry = currentPlaybackStageGeometry()
                      val video = geometry.videoContent
                      val viewport = geometry.viewport
                      Text(captions, color = LocalWorkbenchTheme.current.mediaForeground, modifier = Modifier.align(Alignment.BottomCenter)
                          .padding(bottom = panelHeight * ((1f - video.heightMeters / viewport.heightMeters) / 2f) + 12.dp)
                          .widthIn(max = panelWidth * (video.widthMeters / viewport.widthMeters))
                          .background(LocalWorkbenchTheme.current.subtitleScrim).padding(6.dp))
                    }
                  }
                  if (!centerMessageHostVisible) {
                    AppMessageOverlay(app, PlaybackHostMode.IMMERSIVE,
                        Modifier.align(Alignment.TopCenter).padding(24.dp).widthIn(max = 680.dp), interactive = false)
                  }
                }
              }
            }
          },
          settingsCreator = {
            val geometry = currentPlaybackStageGeometry()
            val content = geometry.danmakuContent
            stageOverlayPanelSettings(content.widthMeters, content.heightMeters, geometry.curvature)
          },
      )

  /**
   * Visual grab bar under the video stage. It is a NON-grabbable, non-interactive indicator
   * (NoCollision): the ISDK grab handle already makes the stage edges grabbable, this bar just
   * makes the bottom grab zone visible so the user knows where to grab to move the whole
   * workbench. See task 09-02-workbench-lift-and-grab.
   */
  private fun grabBarPanelSettings(): PanelSettings =
      UIPanelSettings(
          shape = QuadShapeOptions(width = GRAB_BAR_WIDTH_METERS, height = GRAB_BAR_HEIGHT_METERS),
          display = DpDisplayOptions(width = 512f, height = 56f, dpi = 600),
          rendering = uiPanelRenderOptions(),
          input = PanelInputOptions(0),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun grabBarPanelRegistration(): PanelRegistration =
      LayoutXMLPanelRegistration(
          R.id.grab_bar_panel,
          layoutIdCreator = { R.layout.grab_bar },
          panelSetupWithRootView = { root, _, _ ->
            grabBarThemeView = WeakReference(root)
            applyStageGrabBarTheme(root, ViriViriApplication.uiTheme)
            updateGrabBarLanguage(root)
          },
          settingsCreator = { grabBarPanelSettings() },
      )

  /**
   * @param isBackdrop true only for `stage_backdrop_panel`; the backdrop-order candidates treat the dim
   *   layer differently from the danmaku overlay it shares this settings builder with.
   */
  private fun stageOverlayPanelSettings(
      width: Float,
      height: Float,
      curvature: PlaybackStageCurvature,
      isBackdrop: Boolean = false,
  ): PanelSettings {
    val settings = UIPanelSettings(
        shape = PlaybackStagePanelShapeOptions(width, height, curvature),
        display = DpDisplayOptions(width = 1280f, height = 720f, dpi = 160),
        rendering = if (isBackdrop) uiPanelRenderOptions(isBackdrop = true) else stageDanmakuRenderOptions(),
        input = PanelInputOptions(0),
        style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
    )
    return if (isBackdrop) settings.withLayerOrder(BackdropOrderLayer.BACKDROP)
    else object : PanelSettings {
      override fun toPanelConfigOptions(): PanelConfigOptions =
          settings.toPanelConfigOptions().also(::configureStageDanmakuPanel)
    }
  }

  private fun createStageBackdropPanel() {
    if (stageBackdropEntity != null) return
    stageBackdropEntity =
        Entity.createPanelEntity(
                R.id.stage_backdrop_panel,
                Transform(Pose(Vector3(0f, 0f, stageBackdropBaseLocalZ))),
                TransformParent(Entity(R.id.spatialized_video_panel)),
                // Disabled until a uniform Spatial material replaces compositor-dithered UI alpha.
                Visible(false),
            )
            // PanelInputOptions disables buttons but does not disable the panel's raycast collider.
            .also { it.setComponent(Panel(R.id.stage_backdrop_panel, MeshCollision.NoCollision)) }
    // Sync immediately so the dim layer reflects the current Workbench visibility
    // even when the panel is created while a Workbench is already on screen.
    if (::immersiveWorkbenchHost.isInitialized) {
      syncStageBackdropVisibility(ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state))
    }
    requestStageGeometry()
  }

  private fun createDanmakuOverlayPanel() {
    if (danmakuOverlayEntity != null) return
    danmakuOverlayEntity =
        Entity.createPanelEntity(
                R.id.danmaku_overlay_panel,
                Transform(Pose(Vector3(0f, 0f, stageDanmakuBaseLocalZ))),
                TransformParent(Entity(R.id.spatialized_video_panel)),
                Visible(false), // First shown after the full viewport mesh is ready.
            )
            // The overlay must render but never block the stage's controller/hand raycasts.
            .also { it.setComponent(Panel(R.id.danmaku_overlay_panel, MeshCollision.NoCollision)) }
    requestStageGeometry()
  }

  private fun traceStageInputTargets() {
    val stageEntity = Entity(R.id.spatialized_video_panel)
    val currentVideoObject = videoSurfaceEntity?.let {
      systemManager.findSystem<SceneObjectSystem>().getSceneObject(it)?.getNow(null)
    }
    Log.d(
        WORKBENCH_TRACE_TAG,
        "stageInputTargets videoPanel=${stageEntity.tryGetComponent<Panel>()?.hittable} " +
            "videoHittable=${stageEntity.tryGetComponent<Hittable>()?.hittable} " +
            "danmakuPanel=${Entity(R.id.danmaku_overlay_panel).tryGetComponent<Panel>()?.hittable} " +
            "backdropPanel=${Entity(R.id.stage_backdrop_panel).tryGetComponent<Panel>()?.hittable} " +
            "videoObjectCurrent=${currentVideoObject != null && currentVideoObject === productionVideo?.presentation?.sceneObject}",
    )
  }

  private fun wristQuickControlsPanelSettings(): PanelSettings {
    val settings = UIPanelSettings(
        shape = QuadShapeOptions(width = 0.16f, height = 0.06f),
        display = DpDisplayOptions(width = 320f, height = 120f, dpi = 320),
        input = PanelInputOptions(triggerClickBits),
        rendering = uiPanelRenderOptions(),
        style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
    ).withLayerOrder(BackdropOrderLayer.UI_PANEL)
    return object : PanelSettings {
      override fun toPanelConfigOptions() = settings.toPanelConfigOptions().apply {
        // WristAttachedSystem places the panel's center, not an edge.
        pivotOffsetWidth = .5f
        pivotOffsetHeight = .5f
      }
    }
  }

  private fun wristQuickControlsPanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.wrist_quick_controls_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              setThemedContent {
                val app = ViriViriApplication.appState
                val environment by immersiveEnvironmentUi.collectAsState()
                val danmakuVisible by app.playerSession.danmakuVisible.collectAsState()
                val access by wristQuickControlAccess.collectAsState()
                if (access.belongsTo(wristControlHost)) {
                  WristQuickControls(
                      access = access,
                      environment = environment,
                      danmakuVisible = danmakuVisible,
                      supportsDanmaku = app.supports(PlatformFeature.DANMAKU),
                      onUnlock = ::unlockWristQuickControls,
                      onLock = ::lockWristQuickControls,
                      onAction = ::onWristQuickAction,
                  )
                }
              }
            }
          },
          settingsCreator = { wristQuickControlsPanelSettings() },
      )

  private fun createWristQuickControlsPanel() {
    if (wristQuickControlsPanelEntity != null) return
    wristQuickControlsPanelEntity =
        Entity.createPanelEntity(
            R.id.wrist_quick_controls_panel,
            Transform(Pose()),
            WristAttached(faceUser = true),
            Visible(false),
        )
  }

  private fun wristQuickControlsActive(): Boolean =
      manipulationForeground && !inFrameMode && !stageClosed && !isFinishing && !isDestroyed &&
          wristQuickControlAccess.value.belongsTo(wristControlHost)

  private fun updateWristInputSource(inputSourceId: Long?) {
    wristQuickControlAccess.update {
      it.withInputSource(wristControlHost, if (manipulationForeground) inputSourceId else null)
    }
  }

  private fun unlockWristQuickControls(epoch: Long, heldMs: Long) {
    if (!wristQuickControlsActive()) return
    wristQuickControlAccess.update { it.unlockAfterRelease(wristControlHost, epoch, heldMs) }
  }

  private fun lockWristQuickControls(epoch: Long) {
    if (!wristQuickControlsActive()) return
    wristQuickControlAccess.update { it.lock(wristControlHost, epoch) }
  }

  private fun onWristQuickAction(action: WristQuickAction, epoch: Long) {
    if (!wristQuickControlsActive() || workbenchRootEntity == null ||
        !wristQuickControlAccess.value.canRunAction(wristControlHost, epoch)) return
    val app = ViriViriApplication.appState
    if (!action.isAvailable(immersiveEnvironmentUi.value.passthrough, app.supports(PlatformFeature.DANMAKU))) return
    when (action) {
      WristQuickAction.LIGHTS -> onSceneLightsPressed()
      WristQuickAction.DANMAKU -> app.playerSession.run { setDanmakuVisible(!danmakuVisible.value) }
      WristQuickAction.RESET_STAGE -> resetStageYToDefault()
    }
  }

  private fun modePanelSettings(): PanelSettings =
      UIPanelSettings(
          // W3: match left rail raster aspect; old 280x464 stretched the same 0.70x0.90m quad.
          shape = QuadShapeOptions(width = layout.railWidth, height = layout.leftRailHeight),
          display = DpDisplayOptions(width = 361f, height = 464f, dpi = 800),
          rendering = uiPanelRenderOptions(),
          style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun modePanelRegistration(): PanelRegistration =
      ComposeViewPanelRegistration(
          R.id.mode_panel,
          composeViewCreator = { _, context ->
            ComposeView(context).apply {
              setThemedContent {
                ImmersivePanelFrame { ImmersiveRightPanel(appState = ViriViriApplication.appState) }
              }
            }
          },
          settingsCreator = { modePanelSettings() },
      )

  internal fun launchPanelModeInHome() {
    if (stageClosed || !ViriViriApplication.playbackLifecycle.handoff(this, PlaybackHostMode.PANEL)) return
    closePlaybackTool()
    val panelIntent =
        Intent(applicationContext, PancakeActivity::class.java).apply {
          action = Intent.ACTION_MAIN
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    val pendingPanelIntent =
        PendingIntent.getActivity(
            applicationContext,
            0,
            panelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    ViriViriApplication.appState.playerSession.beginOutputHandoff(to2d = true)
    startActivity(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("extra_launch_in_home_pending_intent", pendingPanelIntent)
    )
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    shouldReattachImmersiveOutput =
        intent.getBooleanExtra(EXTRA_REATTACH_IMMERSIVE_OUTPUT, false)
  }

  override fun onResume() {
    super.onResume()
    ViriViriApplication.playbackLifecycle.show(this, PlaybackHostMode.IMMERSIVE)
    manipulationForeground = !stageClosed
    if (manipulationForeground) wristQuickControlAccess.update { it.attach(wristControlHost) }
    inputPanelHost.setForeground(!stageClosed)
    engagementHostResumed = !stageClosed
    imageViewerHostResumed = !stageClosed
    if (stageClosed) return
    if (productionVideoOutputAttached) productionVideo?.output?.surface?.let(::attachImmersiveOutput)
    else requestProductionStageFrame()

    if (::immersivePlaybackCanvasHost.isInitialized && !inFrameMode) {
      // Retain the profile (or its anonymous login entry) across host handoff.
      if (ViriViriApplication.appState.state.value.let { it.profileOpen || it.accountOpen || it.settingsOpen || it.guestProfileOpen }) {
        dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
      } else if (ViriViriApplication.appState.state.value.engagementOpen) {
        dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenPlayback)
      } else immersivePlaybackCanvasHost.applyCurrentState()
    }
  }

  override fun onPause() {
    ViriViriApplication.appState.localWatchHistory.save()
    manipulationForeground = false
    wristQuickControlAccess.update { it.detach(wristControlHost) }
    isSeeking = false
    seekDragPositionMs = null
    if (!inFrameMode) closePlaybackTool()


    inputPanelHost.setForeground(false)
    spatialManipulationSystem.cancel()
    engagementHostResumed = false
    imageViewerHostResumed = false
    ViriViriApplication.appState.imageViewer.pauseHost(this)
    super.onPause()
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    val locale = newConfig.locales[0]?.toLanguageTag().orEmpty()
    if (locale == nativeUiLocale) return
    nativeUiLocale = locale
    // These Views keep their inflated text when the XR Activity handles a locale change itself.
    if (::controllerView.isInitialized) updateTransportLanguage(controllerView)
    grabBarThemeView?.get()?.let(::updateGrabBarLanguage)
    if (playbackOptions != null) closePlaybackTool()
  }

  override fun onStop() {
    super.onStop()
    ViriViriApplication.playbackLifecycle.stopped(this)
  }

  override fun onSpatialShutdown() {
    runOnUiThread {
      ViriViriApplication.playbackLifecycle.terminate(this, "spatial shutdown")
    }
    super.onSpatialShutdown()
  }

  override fun onDestroy() {
    manipulationForeground = false
    wristQuickControlAccess.update { it.detach(wristControlHost) }
    inputPanelHost.close()
    spatialManipulationSystem.cancel()
    engagementHostResumed = false
    imageViewerHostResumed = false
    ViriViriApplication.appState.imageViewer.pauseHost(this)
    stageClosed = true
    closePlaybackTool()
    cockpitDanmakuFrames.setMode(CockpitDanmakuMode.STAGE)
    cockpitRayTargets.value = emptySet()
    cockpitHud = null
    cockpitPanels.values.forEach { it.destroy() }
    cockpitPanels.clear()
    skydome?.close()
    skydome = null
    immersiveEnvironmentUi.value = immersiveEnvironmentUi.value.copy(cockpitAvailable = false)
    cockpitWorkbench = CockpitWorkbenchState()
    activityScope.cancel()
    toolsEntity?.destroy()
    toolsEntity = null
    playbackStageController.close()
    runCatching {
      disposeProductionVideo()
      videoSurfaceEntity?.destroy()
      videoSurfaceEntity = null
    }.onFailure { Log.e("ViriViriStage", "production video cleanup failed", it) }
    player.removeListener(immersiveStagePlayerListener)
    player.removeListener(immersiveControlsPlayerListener)
    browseSelectionObserver?.cancel()
    browseSelectionObserver = null
    browseCommandObserver?.cancel()
    browseCommandObserver = null
    imageViewerObserver?.cancel()
    imageViewerObserver = null
    appearanceObserver?.cancel()
    appearanceObserver = null
    danmakuVisibilityObserver?.cancel()
    danmakuVisibilityObserver = null
    grabBarThemeView = null
    canvasHandler.removeCallbacks(transportTimelineUpdater)
    canvasHandler.removeCallbacksAndMessages(null)
    if (::spatialPanelVisibilityController.isInitialized) spatialPanelVisibilityController.clear()
    if (::immersiveMediaStageHost.isInitialized) immersiveMediaStageHost.close()
    wristQuickControlsPanelEntity?.destroy()
    wristQuickControlsPanelEntity = null
    super.onDestroy()
    ViriViriApplication.playbackLifecycle.destroyed(this)
  }

  private fun attachImmersiveOutput(surface: Surface) {
    if (stageClosed) return
    if (shouldReattachImmersiveOutput) {
      immersiveMediaStageHost.attachOutputAfterHandoff(surface)
      shouldReattachImmersiveOutput = false
    } else {
      immersiveMediaStageHost.attachOutput(surface)
    }
    reportImmersiveStageClock()
  }

  private fun reportImmersiveStageClock() {
    if (::immersiveMediaStageHost.isInitialized) {
      immersiveMediaStageHost.updateClock(
          positionMs = player.currentPosition,
          durationMs = player.duration.takeIf { it >= 0L },
          isPlaying = player.isPlaying,
      )
    }
  }

  fun animateControllerVisibility(visible: Boolean) {
    if (playbackTool?.suppressesTransport == true) {
      // A focused tool needs the ray immediately; pause and slot updates cannot re-admit Transport.
      alphaAnimator?.cancel()
      alphaAnimator = null
      applyTransportOverlayVisibility(false)
      return
    }
    if (visible) syncTransportSpatialVisibility(true)
    if (!this::controllerView.isInitialized) {
      transportOverlayVisible = visible
      if (!visible) syncTransportSpatialVisibility(false)
      return
    }
    if (transportOverlayVisible == visible && controllerView.alpha == (if (visible) 1f else 0f)) {
      if (!visible) syncTransportSpatialVisibility(false)
      return
    }
    alphaAnimator?.cancel()
    transportOverlayVisible = visible
    if (visible) controllerView.visibility = View.VISIBLE
    controllerView.isClickable = visible
    controllerView.isFocusable = visible
    alphaAnimator =
        ObjectAnimator.ofFloat(controllerView, "alpha", controllerView.alpha, if (visible) 1.0f else 0.0f)
            .apply {
              duration = TRANSPORT_FADE_DURATION_MS
              if (!visible) {
                addListener(
                    object : AnimatorListenerAdapter() {
                      override fun onAnimationEnd(animation: Animator) {
                        if (!transportOverlayVisible) {
                          controllerView.visibility = View.INVISIBLE
                          syncTransportSpatialVisibility(false)
                        }
                      }
                    }
                )
              }
              start()
            }
  }


  private fun syncTransportSpatialVisibility(visible: Boolean) {
    if (::spatialPanelVisibilityController.isInitialized) {
      spatialPanelVisibilityController.setRenderAllowed(Entity(R.id.controls_id), visible)
    }
  }

  private fun applyTransportOverlayVisibility(requestedVisible: Boolean) {
    val visible = requestedVisible && playbackTool?.suppressesTransport != true
    syncTransportSpatialVisibility(visible)
    transportOverlayVisible = visible
    if (!::controllerView.isInitialized) return
    controllerView.visibility = if (visible) View.VISIBLE else View.INVISIBLE
    controllerView.alpha = if (visible) 1.0f else 0.0f
    controllerView.isClickable = visible
    controllerView.isFocusable = visible
  }

  private fun showTransportOverlay() = animateControllerVisibility(true)

  /**
   * The ANALOG half of the stage control (thumbstick scale / curvature) belongs to the user only while
   * the workbench is away.
   *
   * With the panels up the user is working them, and the stage sits right in the middle of that
   * interaction volume, so a live stick underneath the panels made them unusable.
   *
   * This is NOT the gate for the trigger half — see [isStagePrimaryActionEnabled].
   */
  private fun hasOpenImmersivePanels(): Boolean =
      if (isCockpit) cockpitDockSelection.value.isNotEmpty()
      else ::immersiveWorkbenchHost.isInitialized && immersiveWorkbenchHost.state.visible

  private fun isStageInputEnabled(): Boolean = playbackTool == null && !hasOpenImmersivePanels()

  /**
   * The TRIGGER half of the stage control, split from [isStageInputEnabled] on purpose.
   *
   * The stage is the workbench's toggle, so the trigger has to keep working while the panels are up.
   * Under the old single gate the whole system self-disabled the moment the workbench appeared, which is
   * why a second stage tap could neither reach [onStagePrimaryAction] nor close anything: the workbench
   * was openable from the stage and never closable from it.
   *
   * A trigger added to an ongoing grip drag must not also toggle the stage. Outside an owned
   * controller drag, the canvas reducer decides the stage action in every canvas state.
   * Consumption is checked per controller by AnalogMediaStageTuningSystem.
   */
  private fun isStagePrimaryActionEnabled(): Boolean = !isSeeking &&
      (playbackTool == null || playbackTool == ImmersiveTool.FRAME_HIDDEN || playbackMenuOpen)

  private fun persistWorkbenchHeightAfterManipulation(root: Entity) {
    val anchorY = worldPoseOf(root)?.t?.y ?: return
    val stageY = anchorY + currentStageAnchorOffsetY()
    if (stageY.isFinite() && stageY > 0f) {
      ViriViriApplication.appState.persistWorkbenchStageY(stageY)
    }
  }


  /**
   * The stage tap's void outcome: the trigger was pressed while the ray pointed at NO object at all.
   *
   * This is the gesture the user asked for — "click any void with no entity" — and it exists because the
   * old `WorkbenchOuterDismiss` slab, which used to own "click outside the workbench", can no longer be
   * the target without the SDK drawing a target-dot indicator over empty space. See
   * [hideOuterDismissHitLayer].
   *
   * Dismissal goes through [dismissWorkbenchFromCenterContent] like every other dismissal, so the state
   * transition still has exactly one owner. `source` is only there to tell the paths apart in a trace.
   */
  private fun onStageVoidTap() {
    if (Looper.myLooper() != Looper.getMainLooper()) {
      canvasHandler.post(::onStageVoidTap)
      return
    }
    if (stageClosed) return
    if (playbackMenuOpen) {
      closePlaybackTool()
      return
    }
    val visible = hasOpenImmersivePanels()
    Log.i(STAGE_TAP_TAG, "voidTap dismiss workbenchVisible=$visible")
    if (visible && !inFrameMode) {
      dismissWorkbenchFromCenterContent("voidTap")
    }
  }

  /**
   * World-space stage plane and scaled footprint, used by the geometric stage targeting.
   *
   * Built from the stage ROOT (`R.id.spatialized_video_panel`) rather than from the render carrier: the
   * root is the entity that never receives a curvature offset, and its plane is where the compensated
   * picture lands. See [StageRayTargeting] for why targeting must not be driven by
   * `PointerInfoSystem.rightEntity`.
   *
   * The pose MUST be resolved through the parent chain. `Transform` holds the LOCAL pose, and the stage
   * root hangs under `workbenchRootEntity`, so its raw transform reads `(0, currentStageAnchorOffsetY(),
   * 0)` — z = 0 — while the stage actually sits at the anchor's world z (about 2 m). Feeding that local
   * pose to the targeting made every ray miss, because the controller ray crosses z = 0 behind its own
   * origin (s < 0).
   */
  private fun handTargetsStage(source: Entity): Boolean {
    val screen = currentStageFrame() ?: return false
    val pose = worldPoseOf(source) ?: return false
    val origin = pose.t
    val end = pose * Vector3(0f, 0f, 5f)
    val point = StageRayTargeting.intersection(screen, origin.stageRayPoint(), end.stageRayPoint()) ?: return false
    val screenDistance = origin.distanceTo(Vector3(point.x, point.y, point.z))
    val root = workbenchRootEntity
    if (root != null && grabBarEntity?.tryGetComponent<Visible>()?.isVisible == true) {
      if (spatialManipulationSystem.isGrabbed(root)) return false
      val grabDistance = spatialManipulationSystem.grabBarHitFraction(root, origin, end)?.times(origin.distanceTo(end))
      if (grabDistance != null && grabDistance <= screenDistance) return false
    }
    val hit = scene.lineSegmentIntersect(origin, end)
    val hitPanel = hit?.entity?.takeIf { it != Entity.nullEntity() }
    val interactive = hitPanel?.tryGetComponent<Panel>()
        ?.takeIf { it.hittable != MeshCollision.NoCollision && hitPanel.tryGetComponent<Visible>()?.isVisible != false }
    return hit == null || interactive == null || hit.point.distanceTo(origin) >= screenDistance
  }

  private fun Vector3.stageRayPoint() = StageRayTargeting.Vec3(x, y, z)

  private fun currentStageFrame(): StageRayTargeting.Frame? = currentStageFrame(fitted = false)

  private fun currentStageFrame(fitted: Boolean): StageRayTargeting.Frame? {
    val applied = playbackStageController.appliedLayout ?: return null
    val pose = worldPoseOf(Entity(R.id.spatialized_video_panel)) ?: return null
    val centre = pose.t
    val footprint = if (fitted) applied.geometry.videoShape else applied.geometry.viewport
    fun axis(x: Float, y: Float, z: Float): StageRayTargeting.Vec3 {
      val world = pose * Vector3(x, y, z)
      return StageRayTargeting.Vec3(world.x - centre.x, world.y - centre.y, world.z - centre.z)
    }
    return StageRayTargeting.Frame(
        centre = StageRayTargeting.Vec3(centre.x, centre.y, centre.z),
        normal = axis(0f, 0f, 1f),
        right = axis(1f, 0f, 0f),
        up = axis(0f, 1f, 0f),
        halfWidth = footprint.halfWidth,
        halfHeight = footprint.halfHeight,
        radius = applied.geometry.curvature.radiusOrNull(),
    )
  }

  /**
   * Composes [entity]'s [Transform] with every `TransformParent` above it into a world pose.
   *
   * Needed because the SDK exposes only the local pose here — there is no world-transform accessor on
   * `Transform` or `Entity` in 0.13.2 (checked with javap). The depth guard covers a self-parenting or
   * cyclic scene graph rather than trusting the chain to terminate.
   */
  private fun worldPoseOf(entity: Entity): Pose? {
    var pose = entity.tryGetComponent<Transform>()?.transform ?: return null
    var parent: Entity? = entity.tryGetComponent<TransformParent>()?.entity
    var depth = 0
    while (parent != null && parent != Entity.nullEntity() && depth++ < MAX_PARENT_DEPTH) {
      val parentPose = parent.tryGetComponent<Transform>()?.transform ?: break
      pose = parentPose * pose
      parent = parent.tryGetComponent<TransformParent>()?.entity
    }
    return pose
  }

  /** Stage trigger and controller A share the same workbench action. */
  private fun onStagePrimaryAction() {
    if (Looper.myLooper() != Looper.getMainLooper()) {
      canvasHandler.post(::onStagePrimaryAction)
      return
    }
    if (stageClosed) return
    if (playbackMenuOpen) {
      closePlaybackTool()
      return
    }
    if (playbackTool == ImmersiveTool.FRAME_HIDDEN) {
      showPlaybackTool(ImmersiveTool.FRAME)
      return
    }
    if (playbackTool?.suppressesTransport == true) return
    if (isCockpit) {
      val hasVideo = ViriViriApplication.appState.state.value.selected != null
      applyCockpitWorkbench(cockpitWorkbench.onPrimaryAction(hasVideo))
      return
    }
    val wasPlaybackCanvas =
        ::immersivePlaybackCanvasHost.isInitialized &&
            immersivePlaybackCanvasHost.state.canvas == PlaybackCanvas.PLAYBACK
    if (wasPlaybackCanvas && !transportOverlayVisible) {
      showTransportOverlay()
      return
    }
    dispatchPlaybackCanvas(PlaybackCanvasEvent.PrimaryStageAction)
    if (wasPlaybackCanvas) {
      // Closing: the transport panel goes with the workbench, exactly as it does on every other
      // dismissal (`dismissWorkbenchFromCenterContent`). Its Android root is faded too, so a hidden
      // transport can never keep accepting input behind a dismissed workbench.
      animateControllerVisibility(false)
    } else {
      showTransportOverlay()
    }
  }

  private fun dispatchPlaybackCanvas(event: PlaybackCanvasEvent) {
    if (::immersivePlaybackCanvasHost.isInitialized) immersivePlaybackCanvasHost.dispatch(event)
  }

  fun openHomeCanvas() {
    if (isCockpit) {
      openBrowseCanvas()
      return
    }
    val appState = ViriViriApplication.appState
    centerHistoryVisible = false
    appState.closeAccountWorkspace()
    val wasShowingSearchResults = appState.state.value.isShowingSearchResults
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.closeSearchWorkspace()
    appState.closeUserProfile()
    appState.openRecommendationList()
    if (wasShowingSearchResults) appState.returnToRecommendationsFeed()
    else appState.returnToRecommendations()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  fun openBrowseCanvas() {
    val appState = ViriViriApplication.appState
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    if (isCockpit) {
      appState.openCockpitVideoList()
    } else {
      appState.closeSearchWorkspace()
      appState.returnToRecommendations()
    }
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  fun openSearchCanvas() {
    val appState = ViriViriApplication.appState
    if (!appState.supports(PlatformFeature.SEARCH)) return
    centerHistoryVisible = false
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.openSearchWorkspace()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  fun openOwnProfileCanvas() {
    val appState = ViriViriApplication.appState
    if (stageClosed || !appState.supports(PlatformFeature.LEGACY_ACCOUNT) || appState.accountController == null) return
    centerHistoryVisible = false
    appState.closeAccountWorkspace()
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.openOwnProfile()
    if (::immersivePlaybackCanvasHost.isInitialized) immersivePlaybackCanvasHost.revealBrowse()
    if (inFrameMode) closePlaybackTool()
  }

  internal fun openSettingsCanvas() {
    val app = ViriViriApplication.appState
    centerHistoryVisible = false
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(app.state.value.selected?.identity?.stableKey)
    app.openPlaybackSettings()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  internal fun openEngagementCanvas(identity: EngagementIdentity, mode: EngagementMode) {
    if (!engagementHostResumed || stageClosed || isFinishing || isDestroyed) return
    val app = ViriViriApplication.appState
    if (!::immersiveWorkbenchHost.isInitialized ||
        WorkbenchModule.DETAIL_RAIL !in ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state) ||
        app.state.value.accountOpen || app.state.value.profileOpen) return
    if (!app.openEngagement(identity, mode)) return
    // The already-visible detail rail owns the drawer; center content and canvas route stay intact.
  }

  fun openCreatorProfileCanvas() {
    val appState = ViriViriApplication.appState
    if (!appState.supports(PlatformFeature.CREATOR_PROFILES)) return
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.openSelectedCreator()
    if (appState.state.value.profileOpen) dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  fun openProfileReturnCanvas() {
    val appState = ViriViriApplication.appState
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.returnToRecommendations()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  fun openAccountCanvas() {
    val appState = ViriViriApplication.appState
    if (!appState.supports(PlatformFeature.LEGACY_ACCOUNT) || appState.accountController == null) return
    centerHistoryVisible = false
    appState.closeAccountWorkspace()
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.open(appState.state.value.selected?.identity?.stableKey)
    appState.openAccountWorkspace()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenBrowse)
  }

  private fun onWorkbenchVideoSelected() {
    if (isCockpit) applyCockpitWorkbench(cockpitWorkbench.onVideoSelected())
    else dismissWorkbenchFromCenterContent("videoSelected")
  }

  private fun returnToPlaybackFromCenterContent() {
    // UX: selection hides the center layer immediately; the existing app state continues sole-player playback resolution.
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.cancel(immersiveBrowseSession).session
    dispatchPlaybackCanvas(PlaybackCanvasEvent.OpenPlayback)
  }

  private fun returnVideoFromImmersivePage() {
    if (ViriViriApplication.appState.state.value.selected == null) return
    centerHistoryVisible = false
    dismissWorkbenchFromCenterContent("returnVideo")
  }

  fun closeCenterContentFromNavigation() {
    val app = ViriViriApplication.appState
    when {
      playbackTool != null -> closePlaybackTool()
      app.state.value.inputUi.visible -> app.inputController.hide()
      centerHistoryVisible -> centerHistoryVisible = false
      app.state.value.accountOpen -> app.backFromAccountWorkspace()
      app.state.value.settingsOpen -> app.closePlaybackSettings()
      app.state.value.profileOpen || app.state.value.guestProfileOpen -> app.closeUserProfile()
      else -> returnToPlaybackFromCenterContent()
    }
  }

  /**
   * Collapses the Workbench. [source] only exists for the trace, so a logcat capture can tell
   * the two entry points apart: `outerDismiss` (scene hit layer) vs `centerPanelBlank`
   * (WORKBENCH_EMPTY blank space inside the centre panel).
   */
  private fun dismissWorkbenchFromCenterContent(source: String) {
    if (inFrameMode) return
    Log.i(WORKBENCH_TRACE_TAG, "dismissWorkbench source=$source")
    // UX: non-action center content clicks share the established canvas dismissal behavior.
    immersiveBrowseSession = ImmersiveBrowseSessionReducer.cancel(immersiveBrowseSession).session
    if (isCockpit) clearCockpitDock()
    dispatchPlaybackCanvas(PlaybackCanvasEvent.Dismiss)
    if (!isCockpit) animateControllerVisibility(false)
    // UX: reset the centre route at dismissal time so the next summon opens straight into the
    // video list instead of visibly switching route on open.
    //
    // The reset used to happen only via `applyPlaybackCanvasSlots`, whose condition
    // (`BROWSE !in slots && TRANSPORT in slots && selected != null`) cannot hold right after a
    // dismissal: `PlaybackCanvasEvent.Dismiss` moves the canvas to QUIET_WATCH, whose visible
    // slots are MEDIA_STAGE only. So the route stayed stale until the next summon flipped the
    // canvas back to PLAYBACK -- which is the route switch the user saw on open.
    //
    // Gated on a selected video on purpose: with no video there is no list to fall back to, so
    // the route must be left untouched. The `applyPlaybackCanvasSlots` call stays because it
    // serves the summon-time path (e.g. a route left dirty by video selection).
    if (ViriViriApplication.appState.state.value.selected != null) {
      ViriViriApplication.appState.openWorkbenchEmpty()
    }
  }

  private fun applyPlaybackCanvasSlots(visibleSlots: Set<PanelSlot>) {
    Log.d(WORKBENCH_TRACE_TAG, "applyPlaybackCanvasSlots slots=$visibleSlots")
    val previousDock = cockpitWorkbench
    if (isCockpit) {
      cockpitWorkbench = cockpitWorkbench.onDockAction(CockpitDockAction.VIDEO_LIST, PanelSlot.BROWSE in visibleSlots)
    }
    if (::immersiveWorkbenchHost.isInitialized) {
      immersiveWorkbenchHost.applyCanvasSlots(visibleSlots, forceApply = cockpitWorkbench != previousDock)
    }
    val appState = ViriViriApplication.appState
    if (isCockpit) {
      if (PanelSlot.BROWSE !in visibleSlots) appState.closeAccountWorkspace()
      return
    }
    if (PanelSlot.TRANSPORT in visibleSlots) {
      showTransportOverlay()
    } else if (!inFrameMode) {
      closePlaybackTool()
    }
    if (PanelSlot.BROWSE !in visibleSlots) appState.closeAccountWorkspace()
    if (PanelSlot.BROWSE !in visibleSlots && PanelSlot.TRANSPORT in visibleSlots && appState.state.value.selected != null && !appState.state.value.engagementOpen) {
      appState.openWorkbenchEmpty()
    }
  }


  private fun applyWorkbenchModules(visibleModules: Set<WorkbenchModule>) {
    Log.d(WORKBENCH_TRACE_TAG, "applyWorkbenchModules modules=$visibleModules")
    if (!::spatialPanelVisibilityController.isInitialized) return
    if (!inFrameMode && !isCockpit && WorkbenchModule.DETAIL_RAIL !in visibleModules) {
      ViriViriApplication.appState.hideEngagement()
    }
    val moduleEntities =
        mapOf(
            WorkbenchModule.NAVIGATION to Entity(R.id.mr_panel),
            WorkbenchModule.TRANSPORT to Entity(R.id.controls_id),
            WorkbenchModule.DETAIL_RAIL to Entity(R.id.video_selector_panel),
            WorkbenchModule.VIDEO_CONTEXT to Entity(R.id.mode_panel),
        )
    // Isolate presentation only, so closing frame mode restores the existing route and Dock selection.
    val showPanels = !inFrameMode
    moduleEntities.forEach { (module, entity) ->
      val requested = if (isCockpit) when (module) {
        WorkbenchModule.NAVIGATION -> true
        WorkbenchModule.TRANSPORT -> CockpitDockAction.PLAYBACK in cockpitDockSelection.value
        else -> false
      } else shouldShowWorkbenchModule(module, visibleModules, hasWorkbenchDataSource)
      spatialPanelVisibilityController.setVisible(
          module.toPanelSlot(),
          entity,
          showPanels && requested,
      )
    }
    val centerVisible = showPanels && WorkbenchModule.CENTER_CONTENT in visibleModules &&
        (!isCockpit || CockpitDockAction.VIDEO_LIST in cockpitWorkbench.visible &&
            immersiveWorkbenchHost.state.content != WorkbenchContent.WORKBENCH_EMPTY)
    centerMessageHostVisible = centerContentEntity != null && centerVisible
    centerContentEntity?.let { entity ->
      spatialPanelVisibilityController.setVisible(PanelSlot.BROWSE, entity, centerVisible)
    }
    syncStageBackdropVisibility(visibleModules)
    syncCockpitPanels()
    syncImageViewerPanel()
  }

  private fun syncStageBackdropVisibility(visibleModules: Set<WorkbenchModule>) {
    val entity = stageBackdropEntity ?: return
    // The only translucent layer: dim MediaStage while the Workbench is on screen.
    val requested = if (isCockpit) CockpitDockAction.VIDEO_LIST in cockpitDockSelection.value
        else visibleModules.isNotEmpty()
    spatialPanelVisibilityController.setVisible(PanelSlot.MEDIA_STAGE, entity, !inFrameMode && requested)
  }

  private fun WorkbenchModule.toPanelSlot(): PanelSlot =
      when (this) {
        WorkbenchModule.TRANSPORT, WorkbenchModule.SHORTS_ACTIONS -> PanelSlot.TRANSPORT
        WorkbenchModule.CENTER_CONTENT -> PanelSlot.BROWSE
        WorkbenchModule.DETAIL_RAIL, WorkbenchModule.VIDEO_CONTEXT -> PanelSlot.CONTEXT
        WorkbenchModule.NAVIGATION, WorkbenchModule.PLAYBACK_CONFIG -> PanelSlot.SYSTEM_TOOLBAR
      }

  fun togglePlay() {
    scene.playSound(audio, 1f)
    player.togglePlayback()
  }

  public fun setVideo(video: Uri) {
    setUri = video
    ViriViriApplication.appState.playerSession.setMediaItem(MediaItem.fromUri(video))
  }

  public fun playVideo() {
    player.play()
  }

  public fun pauseVideo() {
    player.pause()
  }

  private fun syncPlaybackSpeedLabel() {
    speedButton.thenAccept { it.text = PlaybackSpeedControl.label(player.playbackParameters.speed) }
  }

  private fun syncPlaybackVolumeLabel() {
    volumeSliderValue = player.volume
    volumeButton.thenAccept { it.text = PlaybackVolumeControl.compactLabel(player.volume) }
  }

  private fun syncPlaybackQualityLabel(quality: PlaybackQuality) {
    qualityButton.thenAccept { it.text = quality.label }
  }

  /** The existing native/app-state emission is the only owner of stage tuning parameters. */
  private fun applyPlaybackStageParameters(
      displayRatio: PlaybackDisplayRatio,
      stageScale: Float,
      curvature: PlaybackStageCurvature,
  ) {
    if (stageClosed) return
    val target = SpatialVideoAspectProbeTarget.from(displayRatio)
    if (spatialVideoAspectProbeState.appliedTarget != target) {
      spatialVideoAspectProbeState = spatialVideoAspectProbeState.copy(pendingTarget = target, appliedTarget = target)
    }
    val effectiveScale = if (isCockpit) CockpitStageLimits.constrainScale(cockpitSize ?: stageScale) else stageScale
    val effectiveCurvature = if (isCockpit) CockpitStageLimits.constrainCurvature(cockpitCurve ?: curvature) else curvature
    playbackStageController.setParameters(PlaybackStageParameters(effectiveScale, target.displayAspectRatio, effectiveCurvature))
    if (isCockpit) immersiveEnvironmentUi.value = immersiveEnvironmentUi.value.copy(
        cockpitStageScale = effectiveScale, cockpitStageCurvature = effectiveCurvature,
    )
  }

  /**
   * Debug escape hatch: puts every stage layer back to [PlaybackStageCurvature.Flat].
   *
   * Routed through [ViriViriAppState.setPlaybackCurvature] so the PERSISTED value is overwritten
   * too. A curvature bad enough to swallow the stage hit survives a relaunch otherwise, which left
   * clearing app data as the only recovery.
   */
  private fun resetPlaybackCurvatureToFlat() {
    if (isCockpit) {
      cockpitCurve = PlaybackStageCurvature.Flat
      updateEnvironmentStageParameters()
      return
    }
    ViriViriApplication.appState.setPlaybackCurvature(PlaybackStageCurvature.Flat)
    val state = ViriViriApplication.appState.state.value
    applyPlaybackStageParameters(state.playbackDisplayRatio, state.playbackStageScale, PlaybackStageCurvature.Flat)
    Log.i("ViriViriCurve", "curvature reset to flat for every stage layer")
  }

  /** Debug-rail formatting for a curvature: "flat", or the cylinder radius in metres. */
  private fun curvatureLabel(curvature: PlaybackStageCurvature): String =
      curvature.radiusOrNull()?.let { "r=%.2f m".format(it) } ?: "flat"

  private fun transportAnchorX(anchor: View?): Float {
    if (anchor == null || !::controllerView.isInitialized || controllerView.width <= 0 ||
        anchor.rootView !== controllerView.rootView) return 0f
    val origin = IntArray(2)
    val target = IntArray(2)
    controllerView.getLocationInWindow(origin)
    anchor.getLocationInWindow(target)
    val fraction = (target[0] - origin[0] + anchor.width / 2f) / controllerView.width
    return (fraction.coerceIn(0f, 1f) - 0.5f) * 1.32f
  }

  private fun <T> showPlaybackOptions(
      anchor: View, title: String, options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit,
  ) {
    if (options.isEmpty()) return
    playbackOptions = ImmersiveOptionMenu(title, options.map(label), options.indexOf(selected)) { index ->
      if (index in options.indices) {
        closePlaybackTool()
        onSelect(options[index])
      }
    }
    showPlaybackTool(ImmersiveTool.TRANSPORT_OPTIONS, anchor)
  }

  private fun updateDanmakuButton(root: View, visible: Boolean) {
    val button = root.findViewById<Button>(R.id.danmaku_button)
    button.isSelected = visible
    button.setCompoundDrawablesWithIntrinsicBounds(0,
        if (visible) R.drawable.ic_danmaku else R.drawable.ic_danmaku_off, 0, 0)
    val action = getString(if (visible) R.string.danmaku_turn_off else R.string.danmaku_turn_on)
    button.contentDescription = action
    button.tooltipText = action
  }

  private fun showStageSettingsMenu(anchor: View) {
    val actions = linkedMapOf<String, () -> Unit>()
    actions[getString(R.string.playback_captions)] = { showPlaybackTool(ImmersiveTool.CAPTIONS, anchor) }
    actions.putAll(linkedMapOf(
        getString(R.string.playback_seek) to ::openImmersiveSeek,
        getString(R.string.playback_info) to { showPlaybackInformation(anchor) },
        getString(R.string.playback_display_ratio) to { showPlaybackDisplayRatioMenu(anchor) },
        getString(R.string.playback_canvas_size) to { showPlaybackCanvasSizeMenu(anchor) },
        getString(R.string.playback_reset_stage_height) to ::resetStageYToDefault,
        getString(R.string.cockpit_stage_make_flat) to ::resetPlaybackCurvatureToFlat,
    ))
    if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_DEBUG_STAGE_PLAYBACK_TOOLS, false)) {
      actions["弹幕 Z：" + stageDanmakuBaseLocalZ] = {
        danmakuBaseLocalZIndex = (danmakuBaseLocalZIndex + 1) % DANMAKU_BASE_LOCAL_Z_CANDIDATES.size
        playbackStageController.setDanmakuDepth(stageDanmakuBaseLocalZ)
      }
      actions["合成顺序：" + cycleBackdropOrderCandidateLabel()] = { cycleBackdropOrderCandidate() }
      actions["舞台遮挡保护：" + stagePrimaryActionOcclusionGuardEnabled] = { toggleStagePrimaryActionOcclusionGuard() }
    }
    showPlaybackOptions(anchor, getString(R.string.playback_settings), actions.keys.toList(), null, { it }) { actions.getValue(it)() }
  }

  private fun showPlaybackDisplayRatioMenu(anchor: View) {
    val app = ViriViriApplication.appState
    showPlaybackOptions(anchor, getString(R.string.playback_display_ratio), PlaybackDisplayRatio.entries, app.state.value.playbackDisplayRatio,
        { it.label ?: getString(R.string.playback_ratio_auto) }, app::selectPlaybackDisplayRatio)
  }

  private fun showPlaybackCanvasSizeMenu(anchor: View) {
    val app = ViriViriApplication.appState
    showPlaybackOptions(anchor, getString(R.string.playback_canvas_size), PlaybackCanvasSize.entries, app.state.value.playbackCanvasSize,
        { getString(it.labelRes) }, app::selectPlaybackCanvasSize)
  }

  private fun showPlaybackQualityMenu(anchor: View) {
    val app = ViriViriApplication.appState
    showPlaybackOptions(anchor, getString(R.string.playback_quality), PlaybackQuality.entries, app.state.value.playbackQuality,
        { it.label }, app::selectPlaybackQuality)
  }

  private fun showPlaybackVolumeMenu(anchor: View) {
    if (playbackTool == ImmersiveTool.TRANSPORT_OPTIONS && playbackOptions == null) {
      closePlaybackTool()
      return
    }
    playbackOptions = null
    volumeSliderValue = player.volume
    showPlaybackTool(ImmersiveTool.TRANSPORT_OPTIONS, anchor)
  }

  private fun showSpatialVideoAspectTargetMenu(anchor: View) {
    showPlaybackOptions(anchor, "画面调试目标", SpatialVideoAspectProbeTarget.entries, spatialVideoAspectProbeState.pendingTarget, { it.label }) {
      spatialVideoAspectProbeState = SpatialVideoAspectProbeReducer.selectTarget(spatialVideoAspectProbeState, it)
    }
  }

  private fun applySpatialVideoAspectProbe() {
    ViriViriApplication.appState.selectPlaybackDisplayRatio(
        spatialVideoAspectProbeState.pendingTarget.displayRatio
    )
  }

  private fun currentPlaybackStageGeometry(): PlaybackStageGeometry = playbackStageController.layout.geometry

  /** Only panel identity resolution lives in the host; the controller owns readiness and replay. */
  private fun resolveStagePanel(role: PlaybackStageLayer): SceneObject? {
    val entity = when (role) {
      PlaybackStageLayer.BACKDROP -> stageBackdropEntity
      PlaybackStageLayer.DANMAKU -> danmakuOverlayEntity
      PlaybackStageLayer.VIDEO -> return productionVideo?.presentation?.sceneObject
    } ?: return null
    return systemManager.findSystem<SceneObjectSystem>().getSceneObject(entity)?.getNow(null) as? PanelSceneObject
  }

  private fun requestStageGeometry() = playbackStageController.invalidate()

  private fun updateSpatialVideoContentQuad(
      videoWidth: Int,
      videoHeight: Int,
      pixelWidthHeightRatio: Float,
  ) {
    playbackStageController.setVideoSize(videoWidth, videoHeight, pixelWidthHeightRatio)
  }

  private fun startTransportTimelineUpdates() {
    if (transportTimelineUpdatesStarted) return
    transportTimelineUpdatesStarted = true
    canvasHandler.post(transportTimelineUpdater)
  }

  private fun syncTransportTimeline() {
    val timeline =
        immersiveTransportTimeline(
            playerPositionMs = player.currentPosition,
            playerDurationMs = player.duration,
            dragPositionMs = seekDragPositionMs.takeIf { isSeeking },
        )
    seekBar.thenAccept { seek ->
      seek.isEnabled = timeline.canSeek
      seek.max = timeline.maxMs
      if (!isSeeking) seek.progress = timeline.positionMs
    }
    elapsedTime.thenAccept { it.text = timeline.elapsedLabel }
    durationTime.thenAccept { it.text = timeline.durationLabel }
  }

  private fun showPlaybackInformation(anchor: View) {
    playbackOptions = ImmersiveOptionMenu(getString(R.string.playback_info), ViriViriApplication.appState.currentPlaybackInfo(this).lines(),
        selected = -1, readOnly = true, choose = {})
    showPlaybackTool(ImmersiveTool.TRANSPORT_OPTIONS, anchor)
  }

  private fun showPlaybackSpeedMenu(anchor: View) {
    val speeds = ViriViriApplication.appState.state.value.playbackPreferences.speeds
    val options: List<Float?> = listOf(null) + speeds
    showPlaybackOptions(anchor, getString(R.string.playback_speed), options, PlaybackSpeedControl.normalizedForDisplay(player.playbackParameters.speed),
        { speed -> speed?.let(PlaybackSpeedControl::label) ?: getString(R.string.playback_frame_mode) }) {
      if (it == null) openImmersiveFrame() else player.playbackParameters = player.playbackParameters.withSpeed(it)
    }
  }

  private fun syncPlaybackControls() {
    val state = immersivePlaybackControlState(player.playWhenReady, player.isPlaying)
    isPlaying = state.isActuallyPlaying
    playPauseButton.thenAccept { button ->
      button.setCompoundDrawablesWithIntrinsicBounds(
          0,
          if (state.showPauseIcon) R.drawable.pause else R.drawable.play,
          0,
          0,
      )
    }
    if (!state.isActuallyPlaying) {
      val restoreTransport = if (isCockpit) CockpitDockAction.PLAYBACK in cockpitDockSelection.value
          else ::immersivePlaybackCanvasHost.isInitialized &&
              immersivePlaybackCanvasHost.state.canvas != PlaybackCanvas.QUIET_WATCH
      if (restoreTransport) animateControllerVisibility(true)
      if (::immersivePlaybackCanvasHost.isInitialized) immersivePlaybackCanvasHost.applyCurrentState()
    }
  }

  // Movies List Panel
  private fun selectorPanelSettings(): PanelSettings =
      UIPanelSettings(
          // UX: the left Detail rail mirrors the right context rail width so the
          // two are vertically symmetric; its body scrolls within the shorter height.
          shape = QuadShapeOptions(width = layout.railWidth, height = layout.leftRailHeight),
          display = DpDisplayOptions(width = 361f, height = 464f, dpi = 800),
          rendering = uiPanelRenderOptions(),
          input =
              // want to disable left hand pinch so we can drag the panel around with hands
              PanelInputOptions(
                  ButtonBits.ButtonA or ButtonBits.ButtonTriggerL or ButtonBits.ButtonTriggerR
              ),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun selectorPanelRegistration(): PanelRegistration {
    return ActivityPanelRegistration(
        R.id.video_selector_panel,
        classIdCreator = { MoviePanel::class.java },
        settingsCreator = { selectorPanelSettings() },
    )
  }

  // Passthrough (MR) panel
  private fun mrPanelSettings(): PanelSettings =
      UIPanelSettings(
          // UX: top-stack keeps GlobalNavigation and ContentNavigation in one existing Spatial panel.
          shape = QuadShapeOptions(width = 1.24f, height = 0.384375f),
          display = DpDisplayOptions(width = 520f, height = 164f, dpi = 600),
          rendering = uiPanelRenderOptions(),
      ).withLayerOrder(BackdropOrderLayer.UI_PANEL)

  private fun mrPanelRegistration(): PanelRegistration {
    return IntentPanelRegistration(
        registrationId = R.id.mr_panel,
        intentCreator = { Intent(spatialContext, MRPanel::class.java) },
        settingsCreator = { mrPanelSettings() },
    )
  }

  internal fun selectImmersiveEnvironment(environment: ImmersiveEnvironment) {
    if (stageClosed || !environment.isAvailable(environmentSceneResolved && immersiveEnvironmentUi.value.cockpitAvailable)) return
    if (environmentSelectionReady) applyImmersiveEnvironmentSelection(environment)
    ViriViriApplication.appState.persistImmersiveEnvironment(environment)
  }

  private fun finishEnvironmentSceneLoad(cockpitAvailable: Boolean) {
    environmentSceneResolved = true
    immersiveEnvironmentUi.value = immersiveEnvironmentUi.value.copy(cockpitAvailable = cockpitAvailable)
    syncInitialImmersiveEnvironment()
  }

  private fun syncInitialImmersiveEnvironment() {
    if (stageClosed) return
    // The authored scene, sky, and runtime stage may become ready in any order.
    if (!environmentSelectionReady && environmentSceneResolved && skydome != null && isFirstReadyDone) {
      environmentSelectionReady = true
      val restored = ViriViriApplication.appState.restoreImmersiveEnvironment(immersiveEnvironmentUi.value.cockpitAvailable)
      if (restored != activeEnvironment) {
        applyImmersiveEnvironmentSelection(restored)
        return
      }
    }
    applyImmersiveEnvironment()
  }

  private fun applyImmersiveEnvironmentSelection(environment: ImmersiveEnvironment) {
    if (stageClosed || environment == activeEnvironment) return
    if (!environment.isAvailable(immersiveEnvironmentUi.value.cockpitAvailable)) return
    val previous = activeEnvironment
    spatialManipulationSystem.cancel()
    if (previous == ImmersiveEnvironment.COCKPIT) clearCockpitDock()
    closePlaybackTool()
    if (environment == ImmersiveEnvironment.COCKPIT) {
      previousStageAnchor = workbenchRootEntity?.tryGetComponent<Transform>()?.transform
      previousStageOffsetY = currentStageAnchorOffsetY()
      ViriViriApplication.appState.hideEngagement()
    }
    activeEnvironment = environment
    requestStageGeometry() // Crossing the cockpit boundary changes the retained text render mode.
    immersiveEnvironmentUi.value = immersiveEnvironmentUi.value.copy(environment = environment)
    updateEnvironmentStageParameters()
    if (isCockpit) {
      resetCockpitStage()
    } else if (previous == ImmersiveEnvironment.COCKPIT) {
      previousStageAnchor?.let { pose ->
        val offset = previousStageOffsetY - targetStageAnchorOffsetY()
        workbenchRootEntity?.setComponent(Transform(Pose(pose.t + pose.q * Vector3(0f, offset, 0f), pose.q)))
      }
      previousStageAnchor = null
    }
    placeEnvironmentPanels()
    if (::immersivePlaybackCanvasHost.isInitialized) {
      if (isCockpit && immersivePlaybackCanvasHost.state.canvas == PlaybackCanvas.BROWSE) {
        cockpitWorkbench = cockpitWorkbench.onDockAction(CockpitDockAction.VIDEO_LIST, open = true)
      }
      immersivePlaybackCanvasHost.applyCurrentState()
    }
    refreshWorkbenchModules()
    applyImmersiveEnvironment()
  }

  internal fun setCockpitDanmakuMode(mode: CockpitDanmakuMode) {
    if (!isCockpit || stageClosed) return
    cockpitDanmakuMode.value = mode
    syncDanmakuOutput()
    syncCockpitPanels()
  }

  private fun syncDanmakuOutput() {
    cockpitDanmakuFrames.setMode(
        if (isCockpit && !inFrameMode) cockpitDanmakuMode.value else CockpitDanmakuMode.STAGE
    )
  }

  internal fun setImmersiveBrightness(level: Float) {
    if (stageClosed) return
    val state = immersiveEnvironmentUi.value
    val next = state.withSceneBrightness(level)
    if (next === state) return
    immersiveEnvironmentUi.value = next
    applyEnvironmentLighting()
  }

  internal fun setImmersiveVideoBrightness(level: Float) {
    if (stageClosed || !level.isFinite()) return
    val state = immersiveEnvironmentUi.value
    val brightness = level.coerceIn(MIN_IMMERSIVE_VIDEO_BRIGHTNESS, 1f)
    if (brightness == state.videoBrightness) return
    immersiveEnvironmentUi.value = state.copy(videoBrightness = brightness)
    productionVideo?.presentation?.let(::applyVideoBrightness)
  }

  private fun applyVideoBrightness(presentation: PlaybackStageVideoPresentation) {
    val brightness = immersiveEnvironmentUi.value.videoBrightness
    presentation.shape.layer?.setColorScaleBias(Vector4(brightness, brightness, brightness, 1f), Vector4(0f))
  }

  private fun onSceneLightsPressed() {
    immersiveEnvironmentUi.value.sceneLightsTarget?.let(::setImmersiveBrightness)
  }

  internal fun toggleImmersivePassthrough() {
    if (stageClosed) return
    val state = immersiveEnvironmentUi.value
    immersiveEnvironmentUi.value = state.copy(passthrough = !state.passthrough)
    applyEnvironmentVisibility()
  }

  private fun applyImmersiveEnvironment() {
    syncDanmakuOutput()
    skydome?.select(activeEnvironment)
    applyEnvironmentVisibility()
  }

  private fun applyEnvironmentVisibility() {
    val passthrough = immersiveEnvironmentUi.value.passthrough
    val showRoom = !passthrough && activeEnvironment == ImmersiveEnvironment.MEDIA_ROOM
    val showCockpit = !passthrough && isCockpit
    environmentGLXF?.setComponent(Visible(showRoom))
    skydome?.setVisible(!passthrough)
    cockpitHull?.setComponent(Visible(showCockpit))
    cockpitResetCover?.setComponent(Visible(showCockpit))
    syncCockpitPanels()
    scene.enablePassthrough(passthrough)
    applyEnvironmentLighting()
  }


  private fun applyEnvironmentLighting() {
    val state = immersiveEnvironmentUi.value
    if (state.passthrough) return
    skydome?.setBrightness(.02f + .98f * state.brightness)
    val ambient = .002f + .158f * state.brightness
    val sun = if (isCockpit) .004f + .416f * state.brightness else 0f
    scene.setLightingEnvironment(Vector3(ambient, ambient, ambient),
        Vector3(sun, sun, sun), Vector3(-.35f, -.85f, -.38f), .012f + .988f * state.brightness)
  }

  private fun cockpitPanelRegistration(
      id: Int,
      width: Float,
      height: Float,
      dpWidth: Float,
      dpHeight: Float,
      interactive: Boolean = true,
      worldDepth: Boolean = false,
      curvature: PlaybackStageCurvature = PlaybackStageCurvature.Flat,
      content: @androidx.compose.runtime.Composable () -> Unit,
  ): PanelRegistration = ComposeViewPanelRegistration(
      id,
      composeViewCreator = { _, context -> ComposeView(context).apply {
        setThemedContent {
          if (worldDepth) {
            val environment by immersiveEnvironmentUi.collectAsState()
            Box(Modifier.fillMaxSize().immersiveMeshBrightness(environment.videoBrightness)) { content() }
          } else content()
        }
      } },
      settingsCreator = {
        val settings = UIPanelSettings(
            shape = PlaybackStagePanelShapeOptions(width, height, curvature),
            display = DpDisplayOptions(width = dpWidth, height = dpHeight, dpi = 512),
            rendering = if (worldDepth) UIPanelRenderOptions(PanelRenderMode.Mesh()) else uiPanelRenderOptions(),
            input = if (interactive) PanelInputOptions() else PanelInputOptions(0),
        )
        if (worldDepth) object : PanelSettings {
          override fun toPanelConfigOptions() = settings.toPanelConfigOptions().apply {
            enableTransparent = true
            includeGlass = false
          }
        } else settings.withLayerOrder(BackdropOrderLayer.UI_PANEL)
      },
  )

  private fun createCockpitPanels() {
    fun panel(id: Int, interactive: Boolean = true) {
      cockpitPanels[id] = Entity.createPanelEntity(id, Transform(Pose()), Visible(false))
          .also { if (!interactive) it.setComponent(Panel(id, MeshCollision.NoCollision)) }
    }
    panel(R.id.cockpit_dock)
    panel(R.id.cockpit_details)
    panel(R.id.cockpit_right)
    panel(R.id.cockpit_console_controls)
    panel(R.id.cockpit_left_danmaku, interactive = false)
    panel(R.id.cockpit_right_danmaku, interactive = false)
    panel(R.id.cockpit_helmet_hud, interactive = false)
    cockpitHud = cockpitPanels[R.id.cockpit_helmet_hud]
  }

  private fun mediaRoomTransportPose(): Pose {
    val rotation = Quaternion(layout.transportPitchDegrees, 0f, 0f)
    // Trim the empty bottom while preserving the original top edge in the media room.
    val centreOffset = (TRANSPORT_PANEL_HEIGHT_METERS - .38f) / 2f
    return Pose(Vector3(0f, layout.transportLocalY, layout.transportLocalZ) +
        rotation * Vector3(0f, centreOffset, 0f), rotation)
  }

  private fun placeEnvironmentPanels() {
    val header = Entity(R.id.mr_panel)
    if (header.tryGetComponent<Transform>() == null) return
    val headerAnchor = cockpitAnchors[R.id.mr_panel].takeIf { isCockpit }
    header.setComponent(TransformParent(headerAnchor ?: Entity(R.id.spatialized_video_panel)))
    header.setComponent(Transform(
        if (headerAnchor != null) Pose()
        else Pose(Vector3(0f, layout.navLocalY, layout.navLocalZ), Quaternion(layout.navPitchDegrees, 0f, 0f)),
    ))
    val transport = Entity(R.id.controls_id)
    val transportAnchor = cockpitAnchors[R.id.controls_id].takeIf { isCockpit }
    transport.setComponent(TransformParent(transportAnchor ?: Entity(R.id.spatialized_video_panel)))
    transport.setComponent(Transform(
        if (transportAnchor != null) Pose()
        else mediaRoomTransportPose(),
    ))
    for ((id, panel) in cockpitPanels) {
      val anchor = cockpitAnchors[id] ?: continue
      panel.setComponent(TransformParent(anchor))
      val axisZ = if (id == R.id.cockpit_dock) cockpitDockCurvature.surfaceAnchorOffsetMeters() else 0f
      panel.setComponent(Transform(Pose(Vector3(0f, 0f, axisZ))))
    }
    bindCenterContentPanel()
    bindImageViewerPanel()
  }

  internal fun onCockpitDockAction(action: CockpitDockAction) =
      setCockpitDockAction(action, action !in cockpitWorkbench.visible)

  private fun setCockpitDockAction(action: CockpitDockAction, open: Boolean) {
    if (!isCockpit || inFrameMode || stageClosed) return
    applyCockpitWorkbench(cockpitWorkbench.onDockAction(action, open))
  }

  private fun applyCockpitWorkbench(next: CockpitWorkbenchState, routeBrowse: Boolean = true) {
    if (next == cockpitWorkbench) return
    val previous = cockpitWorkbench.visible
    val visible = next.visible
    cockpitWorkbench = next
    if (CockpitDockAction.COMMENTS in previous && CockpitDockAction.COMMENTS !in visible) {
      ViriViriApplication.appState.hideEngagement()
    }
    if (routeBrowse) {
      val browse = CockpitDockAction.VIDEO_LIST in visible
      if (browse && CockpitDockAction.VIDEO_LIST !in previous) {
        openBrowseCanvas()
      } else if (!browse && CockpitDockAction.VIDEO_LIST in previous) {
        immersiveBrowseSession = ImmersiveBrowseSessionReducer.cancel(immersiveBrowseSession).session
        dispatchPlaybackCanvas(PlaybackCanvasEvent.Dismiss)
      }
    }
    val playback = CockpitDockAction.PLAYBACK in visible
    if (!playback && CockpitDockAction.PLAYBACK in previous) {
      closePlaybackTool()
      animateControllerVisibility(false)
    }
    refreshWorkbenchModules()
    if (playback && CockpitDockAction.PLAYBACK !in previous) showTransportOverlay()
  }

  private fun clearCockpitDock() {
    applyCockpitWorkbench(cockpitWorkbench.dismiss(), routeBrowse = false)
  }

  private fun refreshWorkbenchModules() {
    if (::immersiveWorkbenchHost.isInitialized) {
      applyWorkbenchModules(ImmersiveWorkbenchReducer.modules(immersiveWorkbenchHost.state))
    }
  }

  private fun syncCockpitPanels() {
    val selection = cockpitDockSelection.value
    val details = CockpitDockAction.DETAILS in selection
    val right = CockpitDockAction.PLAYLIST in selection || CockpitDockAction.COMMENTS in selection
    val showPanels = isCockpit && !inFrameMode
    fun visible(id: Int, show: Boolean) {
      cockpitPanels[id]?.setComponent(Visible(showPanels && show))
    }
    visible(R.id.cockpit_dock, true)
    visible(R.id.cockpit_details, details)
    visible(R.id.cockpit_right, right)
    visible(R.id.cockpit_console_controls, !immersiveEnvironmentUi.value.passthrough)
    val sideDanmaku = cockpitDanmakuMode.value == CockpitDanmakuMode.SIDE
    visible(R.id.cockpit_left_danmaku, sideDanmaku && !details)
    visible(R.id.cockpit_right_danmaku, sideDanmaku && !right)
  }

  private fun cockpitManipulationConfig(): ManipulationConfig {
    val stage = playbackStageController.appliedLayout ?: playbackStageController.layout
    return ManipulationConfig(
        axes = ManipulationAxes.TRANSLATION,
        depthFromThumbstick = true,
        limits = CockpitStageLimits.dragLimits(stage, currentStageAnchorOffsetY()),
    )
  }

  internal fun resetCockpitStage() {
    if (!isCockpit) return
    spatialManipulationSystem.cancel()
    val y = CockpitStageLimits.DEFAULT_Y - currentStageAnchorOffsetY()
    workbenchRootEntity?.setComponent(Transform(Pose(Vector3(0f, y, CockpitStageLimits.DEFAULT_Z))))
  }

  private fun targetStageAnchorOffsetY(): Float =
      currentStageAnchorOffsetY() - grabBarContentHalfHeight + currentPlaybackStageGeometry().viewport.halfHeight

  private fun updateEnvironmentStageParameters() {
    val state = ViriViriApplication.appState.state.value
    applyPlaybackStageParameters(state.playbackDisplayRatio, state.playbackStageScale, state.playbackCurvature)
  }

  internal fun setCockpitStageSize(size: PlaybackCanvasSize) {
    if (!isCockpit || stageClosed) return
    val scale = CockpitStageLimits.constrainScale(size.scale)
    if (scale == immersiveEnvironmentUi.value.cockpitStageScale) return
    spatialManipulationSystem.cancel()
    cockpitSize = scale
    updateEnvironmentStageParameters()
  }

  internal fun resetCockpitStageCurvature() {
    if (isCockpit && !stageClosed) resetPlaybackCurvatureToFlat()
  }

  internal fun adjustCockpitCurvature(delta: Float) {
    if (isCockpit && !stageClosed) adjustImmersiveStageCurvature(delta)
  }

  private fun adjustImmersiveStageScale(delta: Float) {
    val app = ViriViriApplication.appState
    if (!isCockpit) {
      app.adjustPlaybackStageScale(delta)
      return
    }
    val current = CockpitStageLimits.constrainScale(cockpitSize ?: app.state.value.playbackStageScale)
    val next = CockpitStageLimits.constrainScale(current + delta)
    if (next == current) return
    spatialManipulationSystem.cancel()
    cockpitSize = next
    updateEnvironmentStageParameters()
  }

  private fun adjustImmersiveStageCurvature(delta: Float) {
    val app = ViriViriApplication.appState
    if (!isCockpit) {
      app.adjustPlaybackCurvature(delta)
      return
    }
    val current = CockpitStageLimits.constrainCurvature(cockpitCurve ?: app.state.value.playbackCurvature)
    cockpitCurve = CockpitStageLimits.constrainCurvature(current.adjustedBy(delta))
    updateEnvironmentStageParameters()
  }

  companion object {
    private val COCKPIT_ANCHORS = mapOf(
        R.id.mr_panel to "CockpitHeaderAnchor",
        R.id.controls_id to "CockpitTransportAnchor",
        R.id.center_content_panel to "CockpitBrowseAnchor",
        R.id.cockpit_dock to "CockpitDockAnchor",
        R.id.cockpit_details to "CockpitDetailsAnchor",
        R.id.cockpit_right to "CockpitRightAnchor",
        R.id.cockpit_console_controls to "CockpitControlAnchor",
        R.id.cockpit_left_danmaku to "CockpitLeftDanmakuAnchor",
        R.id.cockpit_right_danmaku to "CockpitRightDanmakuAnchor",
    )
    private const val PRODUCTION_GEOMETRY_INTERVAL_MS = 33L
    const val TAG = "SpatialVideoSampleActivity"
    const val WORKBENCH_TRACE_TAG = "ViriViriWorkbench"

    /** Fixed tag for the DEBUG-only backdrop-order candidates. */
    const val BACKDROP_ORDER_TAG = "ViriViriBackdrop"

    const val EXTRA_REATTACH_IMMERSIVE_OUTPUT =
        "com.m0e_n00b.viriviri.extra.REATTACH_IMMERSIVE_OUTPUT"
    private const val EXTRA_DEBUG_STAGE_PLAYBACK_TOOLS = "debugStagePlaybackTools"
    lateinit var appContext: Context
    lateinit var appPackageName: String

    const val LIGHTS_UP_SCALE: Float = 1.0f
    const val LIGHTS_DOWN_SCALE: Float = 0.25f
    const val TRANSPORT_FADE_DURATION_MS: Long = 200L
    const val TRANSPORT_TIMELINE_UPDATE_INTERVAL_MS: Long = 500L
    // Workbench spatial tuning lives in WorkbenchLayoutConfig (bind it to future
    // settings presets / preferences instead of hardcoding positions here).
    /**
     * Opt-in stage diagnostics step through these authored separations from video/backdrop.
     * The shared radius correction is applied identically to every carrier by
     * [PlaybackStagePanelRenderer].
     */
    val DANMAKU_BASE_LOCAL_Z_CANDIDATES: FloatArray = floatArrayOf(-0.01f, 0.01f, -0.05f, 0.05f)

    /** Depth guard for world-pose resolution over the `TransformParent` chain. */
    const val MAX_PARENT_DEPTH: Int = 8

    /**
     * Compositor layer order: video (1), backdrop (2), danmaku (3), workbench UI (4).
     * Each settings factory assigns its own LayerConfig; there is no shared compositor stage group.
     * These values sort compositor layers only. Panel shape and carrier transforms
     * independently own physical dimensions, curvature and placement.
     */
    const val VIDEO_LAYER_Z_INDEX: Int = 1

    /** DEBUG-only backdrop-order candidates; see [uiPanelRenderOptions] for why they exist. */
    const val BACKDROP_ORDER_BASELINE: Int = 0
    const val BACKDROP_ORDER_ZINDEX: Int = 1
    const val BACKDROP_ORDER_BACKDROP_MESH: Int = 2
    const val BACKDROP_ORDER_ALL_UI_MESH: Int = 3
    const val BACKDROP_ORDER_CANDIDATE_COUNT: Int = 4

    val BACKDROP_ORDER_CANDIDATE_LABELS: Array<String> =
        arrayOf("BASELINE", "ZINDEX", "BACKDROP_MESH", "ALL_UI_MESH")

    /**
     * `LayerConfig.zIndex` used by the ZINDEX candidate. `LayerConfig()` defaults the field to 0, so the
     * ordering is written explicitly for every role instead of letting two roles share that default:
     * video [VIDEO_LAYER_Z_INDEX] (1) < backdrop [BACKDROP_LAYER_Z_INDEX] < workbench UI panels
     * [UI_PANEL_LAYER_Z_INDEX].
     */
    const val BACKDROP_LAYER_Z_INDEX: Int = 2

    const val UI_PANEL_LAYER_Z_INDEX: Int = 4

    private const val TRANSPORT_PANEL_HEIGHT_METERS = .276f
    private const val PLAYBACK_TOOLS_HEIGHT_METERS = .83f
    private const val TRANSPORT_MENU_GAP_METERS = .06f
    private const val TRANSPORT_MENU_DEPTH_METERS = .10f

    const val MR_SCREEN_WIDTH: Float = 16.0f / 10.0f
    const val MR_SCREEN_HEIGHT: Float = 9.0f / 10.0f
    const val VR_SCREEN_RATIO: Float = 2.5f

    // Visual grab bar under the video stage (indicates the ISDK bottom-edge grab zone).
    const val GRAB_BAR_WIDTH_METERS: Float = 1.0f
    const val GRAB_BAR_HEIGHT_METERS: Float = 0.08f
    /** Bar world Z offset toward the user so the grab ray hits the bar, not the stage surface. */
    const val GRAB_BAR_FRONT_OFFSET: Float = 0.06f
    /** Idle (non-hovered) grab-bar alpha — fades up on hover. */
    const val GRAB_BAR_IDLE_ALPHA: Float = 0.45f
    /** Extra outward expansion of the grab hit colliders (m), so the whole strip is grabbable. */
    const val GRAB_BAR_HIT_OUTSET: Float = 0.02f
    /** Depth (m) of the whole-strip box collider on the anchor. */
    const val GRAB_BAR_HIT_DEPTH_METERS: Float = 0.05f
    /** Forward offset (m, panel-local, toward the user) of the box collider vs the visual bar. */
    const val GRAB_BAR_HIT_FORWARD_OFFSET: Float = 0.0f
    /** Bar vertical gap below the stage bottom edge (stage local, negative = down). */
    const val GRAB_BAR_BOTTOM_GAP_METERS: Float = 0.02f

    // spawns debug menu if true
    const val DEBUG: Boolean = false
  }
}

class CustomRenderersFactory : DefaultRenderersFactory {
  private val context_: Context
  private val audioSink_: AudioSink

  constructor(context: Context, audioSink: AudioSink) : super(context) {
    context_ = context
    audioSink_ = audioSink
  }

  override fun createRenderers(
      eventHandler: Handler,
      videoRendererEventListener: VideoRendererEventListener,
      audioRendererEventListener: AudioRendererEventListener,
      textRendererOutput: TextOutput,
      metadataRendererOutput: MetadataOutput,
  ): Array<Renderer> {
    val renderers =
        super.createRenderers(
            eventHandler,
            videoRendererEventListener,
            audioRendererEventListener,
            textRendererOutput,
            metadataRendererOutput,
        )
    var rendererList = renderers.toMutableList()
    val audioRenderer = MediaCodecAudioRenderer(
        context_,
        getCodecAdapterFactory(),
        MediaCodecSelector.DEFAULT,
        false,
        eventHandler,
        audioRendererEventListener,
        audioSink_,
    )
    rendererList.add(0, audioRenderer)
    return rendererList.toTypedArray()
  }
}
