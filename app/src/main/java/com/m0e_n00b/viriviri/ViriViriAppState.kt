package com.m0e_n00b.viriviri

import android.media.MediaCodecList
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import android.content.Context
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange

import android.view.Surface
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.m0e_n00b.spatialworkbench.core.DanmakuEvent
import com.m0e_n00b.spatialworkbench.core.TransientMessage
import com.m0e_n00b.spatialworkbench.core.TransientMessageEvent
import com.m0e_n00b.spatialworkbench.core.TransientMessageReducer
import com.m0e_n00b.spatialworkbench.core.TransientMessageSeverity
import com.m0e_n00b.spatialworkbench.core.TransientMessageState

private val DEFAULT_SEARCH_SUGGESTIONS =
    listOf("动画", "番剧", "音乐", "游戏", "科技", "美食", "影视", "知识")
private const val MAX_SEARCH_HISTORY = 12

private val AccountUiState.captionScope: CaptionAccountScope
  get() = CaptionAccountScope(guestMode, interactionUid, sessionRevision)

/** Authored default world Y (metres) of the immersive video stage, used when the user never adjusted it. */
const val STAGE_DEFAULT_WORLD_Y: Float = 2.14f

enum class ViriViriDestination { RECOMMENDATIONS, VIEWER }

internal fun enqueueErrorMessage(
    state: TransientMessageState,
    id: Long,
    text: String,
): TransientMessageState =
    TransientMessageReducer.reduce(
        state,
        TransientMessageEvent.Enqueue(
            TransientMessage(
                id = "error-$id",
                text = text,
                severity = TransientMessageSeverity.ERROR,
            )
        ),
    )

enum class SearchWorkspaceRoute {
  WORKBENCH_EMPTY,
  RECOMMENDATIONS,
  SEARCH_EMPTY,
  SEARCH_RESULTS,
}

enum class WorkbenchReturnTarget {
  VIDEO_LIST,
  SEARCH_RESULTS,
}

internal fun playbackReturnRoute(target: WorkbenchReturnTarget): SearchWorkspaceRoute =
    when (target) {
      WorkbenchReturnTarget.VIDEO_LIST -> SearchWorkspaceRoute.RECOMMENDATIONS
      WorkbenchReturnTarget.SEARCH_RESULTS -> SearchWorkspaceRoute.SEARCH_RESULTS
    }

data class SearchWorkspaceState(
    val category: SearchCategory = SearchCategory.ALL,
    val route: SearchWorkspaceRoute = SearchWorkspaceRoute.RECOMMENDATIONS,
    val inputRequestId: Long = 0L,
    val workbenchReturnTarget: WorkbenchReturnTarget = WorkbenchReturnTarget.VIDEO_LIST,
    val editor: TextFieldValue = TextFieldValue(),
    val history: List<String> = emptyList(),
    val suggestedQueries: List<String> = DEFAULT_SEARCH_SUGGESTIONS,
    val isHistoryExpanded: Boolean = false,
    val scrollPosition: ListScrollPosition = ListScrollPosition(),
    val options: VideoListFilterState = VideoListFilterState(),
)

internal fun SearchWorkspaceState.forPancakeHost(): SearchWorkspaceState =
    if (route == SearchWorkspaceRoute.WORKBENCH_EMPTY) {
      copy(route = SearchWorkspaceRoute.RECOMMENDATIONS)
    } else {
      this
    }

enum class CollectionPlaybackMode(val label: String) {
  LOOP("单P循环"), SEQUENCE("顺序播放"), STOP("播完暂停")
}

data class ViriViriUiState(
    val collectionPlaybackMode: CollectionPlaybackMode = CollectionPlaybackMode.STOP,
    val recommendations: List<Recommendation> = emptyList(),
    val selected: Recommendation? = null,
    val destination: ViriViriDestination = ViriViriDestination.RECOMMENDATIONS,
    val playbackQuality: PlaybackQuality = PlaybackQuality.AUTO,
    internal val playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
    val settingsPage: SettingsPage? = null,
    val guestProfileOpen: Boolean = false,
    val playbackDisplayRatio: PlaybackDisplayRatio = PlaybackDisplayRatio.AUTO,
    val playbackCanvasSize: PlaybackCanvasSize = PlaybackCanvasSize.STANDARD,
    val playbackStageScale: Float = PlaybackCanvasSize.STANDARD.scale,
    /**
     * Curvature of the WHOLE MediaStage — video, danmaku, backdrop, and every layer added later.
     *
     * Deliberately a single value. Per-layer curvature was implemented, wired to a debug layer
     * selector, and refuted on device: a backdrop on a different radius cannot dim a stage it does
     * not follow, and a danmaku plane on a different radius slices through the picture. It also made
     * every layer a separate owner of the same gesture, so one thumbstick sweep moved the layers
     * independently. The layers are separated by their AUTHORED local Z, not by their radius.
     */
    val playbackCurvature: PlaybackStageCurvature = PlaybackStageCurvature.Flat,
    val danmakuEvents: List<DanmakuEvent> = emptyList(),
    val danmakuLaneAssignments: Map<String, DanmakuLaneAssignment> = emptyMap(),
    val danmakuRenderMetrics: Map<String, DanmakuRenderMetrics> = emptyMap(),
    val isLoadingDanmaku: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingNextPage: Boolean = false,
    val canLoadMore: Boolean = true,
    val nextCursor: String? = null,
    val loadedPageCursors: Set<String> = emptySet(),
    val paginationError: String? = null,
    val paginationPaused: Boolean = false,
    val playbackGeneration: Long = 0L,
    val appliedPlaybackIdentity: MediaIdentity? = null,
    val appliedPlaybackGeneration: Long = 0L,
    val isResolvingPlayback: Boolean = false,
    val error: String? = null,
    val transientMessages: TransientMessageState = TransientMessageState(),
    val searchWorkspace: SearchWorkspaceState = SearchWorkspaceState(),
    val inputUi: InputUiState = InputUiState(),
    val accountOpen: Boolean = false,
    val profileOpen: Boolean = false,
    val engagementOpen: Boolean = false,
    val profilePlaybackReturn: Boolean = false,
    val profileReturnCreator: CreatorIdentity? = null,
    val recommendationScrollPosition: ListScrollPosition = ListScrollPosition(),
) {
  val settingsOpen: Boolean get() = settingsPage != null
}

data class ListScrollPosition(val firstVisibleItemIndex: Int = 0, val firstVisibleItemScrollOffset: Int = 0)

internal val ViriViriUiState.searchQuery: String
  get() = searchWorkspace.editor.text

internal val ViriViriUiState.isShowingSearchResults: Boolean
  get() = searchWorkspace.route == SearchWorkspaceRoute.SEARCH_RESULTS

internal val ViriViriUiState.isSearchEmpty: Boolean
  get() = searchWorkspace.route == SearchWorkspaceRoute.SEARCH_EMPTY

internal val ViriViriUiState.searchScrollPosition: ListScrollPosition
  get() = searchWorkspace.scrollPosition

internal val ViriViriUiState.searchOptions: VideoListFilterState
  get() = searchWorkspace.options

internal enum class ImmersiveBrowseCommand {
  RETURN_TO_PLAYBACK,
}

internal class SearchRequestTracker {
  private var latestRequestId = 0L

  fun beginRequest(): Long = ++latestRequestId

  fun isCurrent(requestId: Long): Boolean = requestId == latestRequestId
}

class PlayerSession(context: Context) {
  @Volatile private var preferHardware = true
  private var decoderName: String? = null
  private val codecs by lazy { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }
  private val videoCodecSelector = MediaCodecSelector { mime, secure, tunneling ->
    val candidates = MediaCodecSelector.DEFAULT.getDecoderInfos(mime, secure, tunneling)
    if (!mime.startsWith("video/")) candidates
    else candidates.sortedBy { if (preferHardware) !it.hardwareAccelerated else !it.softwareOnly }
  }
  val player = ExoPlayer.Builder(context, DefaultRenderersFactory(context)
      .setMediaCodecSelector(videoCodecSelector).setEnableDecoderFallback(true)).build()

  internal fun playbackInfo(context: Context): String {
    val format = player.videoFormat
    val size = format?.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width} × ${it.height}" } ?: context.getString(R.string.playback_waiting_track)
    val decoder = decoderName
    val codec = decoder?.let { name -> codecs.firstOrNull { it.name == name } }
    val kind = when {
      codec?.isHardwareAccelerated == true -> context.getString(R.string.playback_hardware_decoder)
      codec?.isSoftwareOnly == true -> context.getString(R.string.playback_software_decoder)
      else -> null
    }
    return listOf(size, format?.codecs ?: format?.sampleMimeType, listOfNotNull(kind, decoder).joinToString(" · ").ifBlank { null })
        .filterNotNull().joinToString("\n")
  }
  internal class RenderedFrame(val presentationTimeUs: Long, val generation: Long, val frameRate: Float?)
  private val mutableRenderedFrame = MutableStateFlow<RenderedFrame?>(null)
  internal val renderedFrame = mutableRenderedFrame.asStateFlow()
  private val mutableFrameSource = MutableStateFlow<PlaybackSource.Progressive?>(null)
  internal val frameSource = mutableFrameSource.asStateFlow()
  internal val captions = PlaybackCaptions(player)

  private val mutableDanmakuVisible = MutableStateFlow(true)
  internal val danmakuVisible = mutableDanmakuVisible.asStateFlow()
  private var activeSource: MediaSource? = null
  private var surface: Surface? = null

  internal fun setDanmakuVisible(visible: Boolean) {
    mutableDanmakuVisible.value = visible
  }

  init {
    player.setVideoScalingMode(IMMERSIVE_VIDEO_SCALING_MODE)
    player.addAnalyticsListener(object : AnalyticsListener {
      override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String,
          initializedTimestampMs: Long, initializationDurationMs: Long) {
        this@PlayerSession.decoderName = decoderName
      }

      override fun onVideoDecoderReleased(eventTime: AnalyticsListener.EventTime, decoderName: String) {
        if (this@PlayerSession.decoderName == decoderName) this@PlayerSession.decoderName = null
      }
    })
  }

  private fun observeFrames(generation: Long) {
    player.setVideoFrameMetadataListener { presentationTimeUs, _, format, _ ->
      // Each callback is distinct, including a repeat of the same frame after a seek.
      mutableRenderedFrame.value = RenderedFrame(
          presentationTimeUs, generation, format.frameRate.takeIf { it.isFinite() && it > 0f },
      )
    }
  }

  internal fun setMediaSource(
      source: MediaSource,
      description: PlaybackSource,
      generation: Long,
      startPositionMs: Long = 0L,
      playWhenReady: Boolean = true,
      preferHardware: Boolean = true,
      initialSpeed: Float? = null,
  ) {
    if (this.preferHardware != preferHardware) {
      this.preferHardware = preferHardware
      player.stop()
      decoderName = null
    }
    initialSpeed?.let { player.playbackParameters = player.playbackParameters.withSpeed(it) }
    mutableFrameSource.value = when (description) {
      is PlaybackSource.Progressive -> description
      is PlaybackSource.Merged -> description.video
    }
    mutableRenderedFrame.value = null
    activeSource = source
    player.setMediaSource(source, startPositionMs.coerceAtLeast(0L))
    observeFrames(generation)
    player.prepare()
    if (!playbackHostVisible) resumeOnHostReturn = playWhenReady
    player.playWhenReady = playbackHostVisible && playWhenReady
  }

  /** Restarts the current source at a paused target when an in-place seek fails to present it. */
  internal fun repreparePausedSource(positionMs: Long): Boolean {
    val source = activeSource ?: return false
    if (player.playWhenReady) return false
    mutableRenderedFrame.value = null
    player.setMediaSource(source, positionMs)
    player.prepare()
    return true
  }

  fun setMediaItem(item: MediaItem) {
    captions.setMedia(null, force = true)
    activeSource = null
    mutableFrameSource.value = null
    mutableRenderedFrame.value = null
    player.setMediaItem(item)
    observeFrames(0L)
    player.prepare()
  }

  private var outputIs2d = false
  private var playbackHostVisible = false
  private var resumeOnHostReturn = false

  internal fun setPlaybackHostVisible(visible: Boolean) {
    if (playbackHostVisible == visible) return
    playbackHostVisible = visible
    if (visible) {
      if (resumeOnHostReturn) player.play()
      resumeOnHostReturn = false
    } else {
      resumeOnHostReturn = player.playWhenReady
      player.pause()
    }
  }

  internal fun release() {
    try {
      captions.close()
    } finally {
      player.release()
    }
  }

  fun beginOutputHandoff(to2d: Boolean) {
    if (outputIs2d == to2d) return
    outputIs2d = to2d
    surface?.let(player::clearVideoSurface)
    surface = null
  }

  fun attachImmersiveSurface(newSurface: Surface) {
    if (!outputIs2d) attachSurface(newSurface)
  }

  /** Rebinds the SDK-owned output after an explicit 2D-to-immersive route handoff. */
  fun reattachImmersiveSurface(newSurface: Surface) {
    if (!outputIs2d) attachSurface(newSurface, force = true)
  }

  fun attach2dSurface(newSurface: Surface) {
    if (outputIs2d) attachSurface(newSurface)
  }

  fun detachSurface(oldSurface: Surface) {
    if (surface === oldSurface) {
      player.clearVideoSurface(oldSurface)
      surface = null
    }
  }

  private fun attachSurface(newSurface: Surface, force: Boolean = false) {
    if (!newSurface.isValid || (!force && surface === newSurface)) return
    if (surface !== newSurface) surface?.let(player::clearVideoSurface)
    surface = newSurface
    player.setVideoSurface(newSurface)
  }
}

class ViriViriAppState internal constructor(
    context: Context,
    private val services: PlatformAppServices,
    internal val danmakuMergeConfig: DanmakuMergeConfig = DanmakuMergeConfig(),
    private val appPreferences: AppPreferences = SharedPreferencesAppPreferences(context),
) {
  private val appContext = context.applicationContext
  private val contentSession = PlatformContentSession(services.platform)
  internal val platformDescriptor get() = contentSession.descriptor
  internal fun supports(feature: PlatformFeature): Boolean = contentSession.supports(feature)
  internal fun loadCaptionTracks(identity: MediaIdentity?, accountRetryFrom: CaptionMenuState? = null) {
    if (identity == null || state.value.selected?.identity != identity || !supports(PlatformFeature.PLAYBACK)) return
    val legacy = legacyServices
    val account = legacy?.account
    val accountScope = account?.state?.value?.captionScope
    if (accountRetryFrom != null &&
        (!accountRetryFrom.canFetchWithAccount || accountRetryFrom.account != accountScope)) return

    val captions = playerSession.captions
    captions.bindAccount(accountScope)
    val isCurrent = { state.value.selected?.identity == identity && account?.state?.value?.captionScope == accountScope }
    if (legacy != null && accountScope != null && (accountRetryFrom != null || !accountScope.isAnonymous)) {
      val session = legacy.account.engagementSession()
          ?.takeIf { it.uid == accountScope.uid && it.revision == accountScope.revision }
          ?.forAction(isCurrent) ?: return
      captions.loadCatalog(identity, accountRetryFrom, isCurrent) { legacy.loadCaptionTracksWithAccount(it, session) }
    } else {
      captions.loadCatalog(identity, null, isCurrent, contentSession::loadCaptionTracks)
    }
  }
  private val mediaSourceFactory = PlatformMediaSourceFactory(context)
  val playerSession = PlayerSession(context)
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private val mutableState = MutableStateFlow(
      ViriViriUiState(
          isLoading = contentSession.supports(PlatformFeature.RECOMMENDATIONS),
          error = contentSession.descriptor.unavailableReason,
          playbackCanvasSize = PlaybackCanvasSize.STANDARD,
          playbackPreferences = appPreferences.loadPlaybackPreferences(),
          playbackStageScale = appPreferences.loadPlaybackStageScale(),
          playbackCurvature = appPreferences.loadPlaybackCurvature(),
          searchWorkspace =
              SearchWorkspaceState(
                  history = appPreferences.loadSearchHistory(),
                  suggestedQueries = if (contentSession.supports(PlatformFeature.HOT_SEARCH)) DEFAULT_SEARCH_SUGGESTIONS else emptyList(),
              ),
      )
  )
  internal val inputPanelPlacement = InputPanelPlacementSession()
  private var consumedSearchInputRequest = 0L

  private val inputControllerDelegate = lazy {
    AppInputController(context.applicationContext, onStateChanged = { input ->
      mutableState.value = mutableState.value.copy(inputUi = input)
    })
  }
  val inputController: AppInputController by inputControllerDelegate
  private val legacyServices: BilibiliLegacyServices?
  internal val localWatchHistory = LocalWatchHistory(context, scope, playerSession.player)
  private var playbackShutdown = false

  internal fun shutdownPlayback() {
    if (playbackShutdown) return
    playbackShutdown = true
    scope.cancel()
    try {
      localWatchHistory.flush()
    } finally {
      try {
        if (inputControllerDelegate.isInitialized()) inputController.close()
      } finally {
        playerSession.release()
      }
    }
  }
  internal val accountController get() = legacyServices?.account
  private val guestMode get() = accountController?.state?.value?.guestMode == true

  internal fun toggleGuestModeFromOwnProfile(expectedGuestMode: Boolean) {
    val account = accountController ?: return
    val accountUi = account.state.value
    if (accountUi.guestMode != expectedGuestMode || accountUi.busy) return
    val current = state.value
    if (current.accountOpen || current.settingsOpen) return
    val ownerUid = userProfiles.state.value.creator?.let(::legacyCreatorUid)
    val ownAccountProfile = current.profileOpen && ownerUid != null && ownerUid == accountUi.account?.uid
    if (!current.guestProfileOpen && !ownAccountProfile) return
    val enabled = !expectedGuestMode
    val player = playerSession.player
    val hasActiveMedia = current.selected != null && current.appliedPlaybackIdentity == current.selected.identity
    val position = if (hasActiveMedia) player.currentPosition else 0L
    val play = if (current.isResolvingPlayback) current.playbackPreferences.autoplay else player.playWhenReady
    localWatchHistory.save()
    localWatchHistory.bind(null)
    if (!account.setGuestMode(enabled)) return
    hideEngagement()
    mutableState.value = state.value.copy(appliedPlaybackIdentity = null)
    if (state.value.searchWorkspace.route == SearchWorkspaceRoute.SEARCH_EMPTY) refreshHotSearch()
    current.selected?.let { selected ->
      player.stop()
      player.clearMediaItems()
      mutableVideoContext.value = VideoContextState()
      loadVideoContext(selected.identity, force = true)
      startPlaybackResolution(selected, current.playbackQuality, position, play, newSelection = false)
    }
    openOwnProfile()
    if (enabled) {
      val message = if (account.state.value.interactionUid != null) R.string.guest_mode_on_with_account else R.string.guest_mode_on
      showMessage(appContext.getString(message))
    }
  }
  internal val follows get() = legacyServices?.follows?.takeIf { supports(PlatformFeature.LEGACY_INTERACTIONS) }
  internal val engagement get() = legacyServices?.engagement?.takeIf { supports(PlatformFeature.LEGACY_INTERACTIONS) }

  internal val userProfiles = UserProfileController(scope, contentSession)
  internal val avatars = AvatarImageLoader(scope, contentSession::imageRequestHeaders)
  internal val commentImages = AvatarImageLoader(scope, contentSession::imageRequestHeaders)
  internal val imageViewer = ImageViewerController(context.applicationContext, scope, contentSession::imageRequestHeaders)
  private var imageOrigin: Triple<MediaIdentity, EngagementIdentity, Long>? = null

  private val mutableImmersiveBrowseCommands = MutableSharedFlow<ImmersiveBrowseCommand>(extraBufferCapacity = 1)
  private var playbackRequestId = 0L
  private var transientMessageId = 0L
  private var playbackResolutionJob: Job? = null
  @Volatile private var danmakuStream: DanmakuStreamSource? = null
  private var danmakuStreamRequest: ContentPlaybackRequest? = null

  /** One request-bound stream is shared by every canvas; each canvas retains its own scheduler. */
  internal fun danmakuStreamSource(request: ContentPlaybackRequest): DanmakuStreamSource? = synchronized(this) {
    if (!supports(PlatformFeature.DANMAKU) || !contentSession.isCurrent(request) ||
        mutableState.value.appliedDanmakuRequest() != request) return@synchronized null
    if (danmakuStreamRequest == request) danmakuStream?.let { return@synchronized it }
    danmakuStream?.close()
    DanmakuStreamSource(source = contentSession.danmakuSource(request)).also {
      danmakuStreamRequest = request
      danmakuStream = it
    }
  }

  /** Never creates a stream for telemetry or a stale canvas. */
  internal fun danmakuStreamSourceOrNull(request: ContentPlaybackRequest): DanmakuStreamSource? =
      synchronized(this) { danmakuStream?.takeIf { danmakuStreamRequest == request &&
          contentSession.isCurrent(request) && mutableState.value.appliedDanmakuRequest() == request } }

  private fun resetDanmakuStream() {
    synchronized(this) {
      danmakuStream?.close()
      danmakuStream = null
      danmakuStreamRequest = null
    }
  }
  private var listJob: Job? = null
  private var nextCursorJob: Job? = null
  private var hotSearchJob: Job? = null
  private val mutableSeekStoryboard = MutableStateFlow<Pair<MediaIdentity, SeekStoryboard>?>(null)
  internal val seekStoryboard = mutableSeekStoryboard.asStateFlow()
  private var storyboardJob: Job? = null
  private var storyboardIdentity: MediaIdentity? = null

  private fun prepareSeekStoryboard(identity: MediaIdentity) {
    val load = services.loadSeekStoryboard ?: return
    if (storyboardIdentity == identity) return
    storyboardIdentity = identity
    storyboardJob?.cancel()
    mutableSeekStoryboard.value = null
    storyboardJob = scope.launch {
      val result = runCatching { withContext(Dispatchers.IO) { load(identity) } }.getOrNull()
      if (storyboardIdentity == identity && result != null && state.value.selected?.identity == identity) {
        mutableSeekStoryboard.value = identity to result
        requestThumbnail(result.images.firstOrNull())
      }
    }
  }

  internal val supportsSearchCategories get() = services.searchCategory != null
  private val videoCategoryFilters = mutableMapOf<SearchCategory, VideoListFilterState>()
  private val categoryFilters = mutableMapOf<SearchCategory, CategoryFilter>()
  private val mutableCategoryResults = MutableStateFlow(CategorySearchView())
  internal val categoryResults = mutableCategoryResults.asStateFlow()
  private var categoryJob: Job? = null
  private var categoryQuery = ""
  private var categoryRequest = 0L

  internal fun categoryFilter(category: SearchCategory): CategoryFilter = categoryFilters[category] ?: CategoryFilter()

  internal fun selectSearchCategory(category: SearchCategory, filter: CategoryFilter? = null) {
    val current = state.value
    if (!supportsSearchCategories || !current.isShowingSearchResults) return
    if (filter != null) categoryFilters[category] = filter
    if (current.searchWorkspace.category.hasVideoFilters) videoCategoryFilters[current.searchWorkspace.category] = current.searchOptions
    submitSearch(categoryQuery, videoCategoryFilters[category] ?: VideoListFilterState(), category, keepEditor = true)
  }

  internal fun loadMoreCategoryResults() {
    val current = state.value
    if (current.isShowingSearchResults && !current.searchWorkspace.category.hasVideoFilters) {
      val results = categoryResults.value
      if (!results.loading) loadCategoryResults(categoryQuery, current.searchWorkspace.category, results.nextPage ?: 1)
    }
  }

  private fun loadCategoryResults(query: String, category: SearchCategory, page: Int) {
    val search = services.searchCategory ?: return
    val request = ++categoryRequest
    val filter = categoryFilter(category)
    categoryJob?.cancel()
    mutableCategoryResults.value = categoryResults.value.copy(loading = true, error = false)
    categoryJob = scope.launch {
      val result = runCatching { withContext(Dispatchers.IO) { search(query, category, filter, page) } }
      if (request != categoryRequest) return@launch
      val previous = categoryResults.value
      mutableCategoryResults.value = result.fold(
          onSuccess = { response -> CategorySearchView(
              items = ((if (page == 1) emptyList() else previous.items) + response.items).distinctBy { it.stableKey },
              counts = previous.counts + response.counts,
              nextPage = (page + 1).takeIf { response.hasMore },
          ) },
          onFailure = { previous.copy(loading = false, error = true) },
      )
      categoryResults.value.items.forEach { requestThumbnail(it.cover) }
    }
  }

  private val searchRequestTracker = SearchRequestTracker()
  private val thumbnails = ThumbnailRepository(requestHeaders = contentSession::imageRequestHeaders)
  private val thumbnailDownloads = Semaphore(4)
  private val mutableThumbnailStates = MutableStateFlow<Map<String, ThumbnailState>>(emptyMap())
  private val mutableVideoContext = MutableStateFlow(VideoContextState())
  internal val videoContext: StateFlow<VideoContextState> = mutableVideoContext.asStateFlow()
  private val contextRequests = SearchRequestTracker()
  private var contextDetailsJob: Job? = null
  private var contextRelatedJob: Job? = null
  val state: StateFlow<ViriViriUiState> = mutableState.asStateFlow()
  internal val thumbnailStates: StateFlow<Map<String, ThumbnailState>> = mutableThumbnailStates.asStateFlow()
  internal val immersiveBrowseCommands: SharedFlow<ImmersiveBrowseCommand> =
      mutableImmersiveBrowseCommands.asSharedFlow()

  init {
    // Every state/flow above is ready before the only optional account factory can run.
    legacyServices = services.createLegacyServices(context, scope, BilibiliLegacyCallbacks(
        onSessionChanged = {
          scope.launch {
            val workspace = state.value.searchWorkspace
            if (workspace.route == SearchWorkspaceRoute.SEARCH_RESULTS && categoryQuery.isNotBlank()) {
              mutableCategoryResults.value = CategorySearchView()
              submitSearch(categoryQuery, workspace.options, workspace.category, keepEditor = true, recordHistory = false)
            } else refreshRecommendations()
          }
        },
        onLoginRequested = ::openAccountWorkspace,
        onAccepted = ::applyAcceptedEngagement,
    ))
    legacyServices?.account?.let { account ->
      scope.launch {
        account.state.collect { playerSession.captions.bindAccount(it.captionScope) }
      }
    }
    legacyServices?.takeIf { supports(PlatformFeature.LEGACY_INTERACTIONS) }?.let { legacy ->
      scope.launch {
        combine(state, legacy.account.state, videoContext) { ui, account, context -> Triple(ui.selected?.identity, account, context) }
            .collect { (identity, account, context) ->
              legacy.engagement.bind(identity?.videoId,
                  if (context.identity == identity) context.details else VideoContextDetails(), account)
              legacy.follows.bind(account.interactionUid, account.sessionRevision, account.guestMode)
            }
      }
      scope.launch {
        combine(state, legacy.engagement.state) { ui, comments -> ui to comments }.collect { (ui, comments) ->
          val origin = imageOrigin
          if (imageViewer.state.value.source != null && (origin == null || !ui.engagementOpen ||
              ui.accountOpen || ui.profileOpen || ui.selected?.identity != origin.first ||
              comments.identity != origin.second || comments.window != origin.third)) closeImageViewer()
        }
      }
    }
    playerSession.player.addListener(object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        val player = playerSession.player
        val ui = state.value
        if (playbackState != Player.STATE_ENDED || !player.playWhenReady || ui.isResolvingPlayback ||
            ui.selected?.identity != ui.appliedPlaybackIdentity) return
        player.pause()
        if (ui.collectionPlaybackMode == CollectionPlaybackMode.SEQUENCE) playNextInCollection()
      }
    })
    refreshRecommendations()
    refreshHotSearch()
  }

  private fun admit(feature: PlatformFeature): Boolean {
    val available = supports(feature) && when (feature) {
      PlatformFeature.LEGACY_ACCOUNT -> accountController != null
      PlatformFeature.LEGACY_INTERACTIONS -> engagement != null
      else -> true
    }
    if (!available) {
      val message = contentSession.unavailableMessage(feature)
      mutableState.value = mutableState.value.copy(transientMessages = enqueueError(message))
    }
    return available
  }

  internal fun legacyCreatorUid(identity: CreatorIdentity): Long? = legacyServices?.creatorUid(identity)

  internal fun currentLegacyMedia(videoId: String?): MediaIdentity? =
      mutableState.value.selected?.identity?.takeIf {
        engagement != null && it.videoId == videoId && contentSession.accepts(it)
      }

  fun refreshHotSearch() {
    if (!supports(PlatformFeature.HOT_SEARCH)) return
    hotSearchJob?.cancel()
    hotSearchJob =
        scope.launch {
          val keywords =
              runCatching { withContext(Dispatchers.IO) { contentSession.hotSearchKeywords() } }
                  .getOrDefault(emptyList())
          if (keywords.isNotEmpty()) {
            val current = mutableState.value
            mutableState.value =
                current.copy(
                    searchWorkspace = current.searchWorkspace.copy(suggestedQueries = keywords)
                )
          }
        }
  }

  internal fun showMessage(text: String) {
    dispatchTransientMessage(TransientMessageEvent.Enqueue(TransientMessage(
        id = "notice-${++transientMessageId}", text = text, severity = TransientMessageSeverity.INFO,
    )))
  }

  fun dispatchTransientMessage(event: TransientMessageEvent) {
    mutableState.value =
        mutableState.value.copy(
            transientMessages = TransientMessageReducer.reduce(mutableState.value.transientMessages, event)
        )
  }

  fun refreshRecommendations() {
    if (!supports(PlatformFeature.RECOMMENDATIONS)) {
      val message = contentSession.unavailableMessage(PlatformFeature.RECOMMENDATIONS)
      mutableState.value = mutableState.value.copy(isLoading = false, isLoadingNextPage = false, canLoadMore = false,
          nextCursor = null, error = message, transientMessages = enqueueError(message))
      return
    }
    inputController.hide()
    listJob?.cancel()
    nextCursorJob?.cancel()
    val requestId = searchRequestTracker.beginRequest()
    listJob =
        scope.launch {
          mutableState.value =
              mutableState.value.copy(
                  recommendations = emptyList(),
                  isLoading = true,
                  isLoadingNextPage = false,
                  canLoadMore = true,
                  nextCursor = null,
                  loadedPageCursors = emptySet(),
                  paginationError = null,
                  paginationPaused = false,
                  error = null,
                  searchWorkspace =
                      mutableState.value.searchWorkspace.copy(
                          route = SearchWorkspaceRoute.RECOMMENDATIONS,
                      ),
                  recommendationScrollPosition = ListScrollPosition(),
              )
          runCatching { withContext(Dispatchers.IO) { contentSession.loadRecommendations() } }
              .onSuccess { response ->
                if (searchRequestTracker.isCurrent(requestId)) {
                  mutableState.value = mutableState.value.applyVideoPage(response, reset = true)
                  requestThumbnails(mutableState.value.recommendations)
                }
              }
              .onFailure { error ->
                if (searchRequestTracker.isCurrent(requestId)) {
                  val message = providerError(error, R.string.browse_recommendations_failed)
                  mutableState.value =
                      mutableState.value.copy(
                          isLoading = false,
                          canLoadMore = false,
                          error = message,
                          transientMessages = enqueueError(message),
                      )
                }
              }
        }
  }

  /** The cockpit center list may coexist with the right-hand comment session. */
  internal fun openCockpitVideoList() {
    closeUserProfile()
    closeAccountWorkspace()
    val current = mutableState.value
    if (!current.engagementOpen) inputController.hide()
    mutableState.value = current.copy(
        destination = ViriViriDestination.RECOMMENDATIONS,
        error = null,
        profilePlaybackReturn = false,
        profileReturnCreator = null,
        searchWorkspace = current.searchWorkspace.copy(route = SearchWorkspaceRoute.RECOMMENDATIONS),
    )
  }

  fun openRecommendationList() {
    hideEngagement()
    closeUserProfile()
    mutableState.value = mutableState.value.copy(profilePlaybackReturn = false, profileReturnCreator = null)
    closeAccountWorkspace()
    inputController.hide()
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = SearchWorkspaceRoute.RECOMMENDATIONS,
                )
        )
  }

  fun openPlaybackReturnRoute() {
    if (mutableState.value.profilePlaybackReturn) {
      mutableState.value.profileReturnCreator?.let {
        openUserProfile(it)
        return
      }
    }
    inputController.hide()
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = playbackReturnRoute(current.searchWorkspace.workbenchReturnTarget),
                )
        )
  }

  internal fun restorePancakeBrowseRoute() {
    val current = mutableState.value
    val workspace = current.searchWorkspace.forPancakeHost()
    if (workspace !== current.searchWorkspace) {
      mutableState.value = current.copy(
          searchWorkspace = workspace,
          destination = if (current.selected != null) ViriViriDestination.VIEWER else ViriViriDestination.RECOMMENDATIONS,
      )
    }
  }

  fun openWorkbenchEmpty() {
    hideEngagement()
    closeUserProfile()
    closeAccountWorkspace()
    inputController.hide()
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = SearchWorkspaceRoute.WORKBENCH_EMPTY,
                )
        )
  }

  fun openSearchWorkspace() {
    if (!admit(PlatformFeature.SEARCH)) return
    hideEngagement()
    closeUserProfile()
    mutableState.value = mutableState.value.copy(profilePlaybackReturn = false, profileReturnCreator = null)
    closeAccountWorkspace()
    inputController.hide()
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = SearchWorkspaceRoute.SEARCH_EMPTY,
                    inputRequestId = current.searchWorkspace.inputRequestId + 1,
                )
        )
  }

  /** One foreground search field consumes each explicit navigation request. */
  internal fun claimSearchInputRequest(requestId: Long): Boolean {
    val current = mutableState.value
    if (!supports(PlatformFeature.SEARCH) || requestId <= 0L || current.accountOpen || current.profileOpen || current.engagementOpen ||
        current.searchWorkspace.route != SearchWorkspaceRoute.SEARCH_EMPTY ||
        current.searchWorkspace.inputRequestId != requestId || consumedSearchInputRequest == requestId) return false
    consumedSearchInputRequest = requestId
    inputPanelPlacement.requestReopen()
    return true
  }

  fun returnToSearchEmpty() {
    if (!admit(PlatformFeature.SEARCH)) return
    inputController.hide()
    val current = mutableState.value
    if (current.searchWorkspace.route != SearchWorkspaceRoute.SEARCH_RESULTS) return
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = SearchWorkspaceRoute.SEARCH_EMPTY,
                    inputRequestId = current.searchWorkspace.inputRequestId + 1,
                )
        )
  }

  fun closeSearchWorkspace() {
    closeAccountWorkspace()
    inputController.hide()
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(
                    route = SearchWorkspaceRoute.RECOMMENDATIONS,
                )
        )
  }

  fun submitSearchQuery(query: String) {
    val normalized = normalizeSearchQuery(query)
    if (normalized.isNotBlank()) submitSearch(normalized, mutableState.value.searchOptions)
  }

  internal fun textPlaybackTarget(identity: MediaIdentity?): TextPlaybackTarget? {
    val selected = state.value.selected?.takeIf { it.identity == identity } ?: return null
    val request = contentSession.currentPlayback()?.takeIf { it.identity == selected.identity } ?: return null
    return TextPlaybackTarget(request.identity, request.generation)
  }

  internal fun seekText(target: TextPlaybackTarget, seconds: Long): Boolean {
    val ui = state.value
    val selected = ui.selected ?: return false
    if (target.identity != selected.identity || !contentSession.isCurrent(ContentPlaybackRequest(target.identity, target.request)) ||
        target.request != playbackRequestId || ui.isResolvingPlayback || ui.error != null) return false
    val player = playerSession.player
    val duration = player.duration
    if (seconds < 0 || seconds > Long.MAX_VALUE / 1000 || duration <= 0 || seconds * 1000 >= duration) return false
    player.seekTo(seconds * 1000)
    return true
  }

  internal fun openEngagement(id: EngagementIdentity, mode: EngagementMode): Boolean {
    if (!admit(PlatformFeature.LEGACY_INTERACTIONS) || mode != EngagementMode.COMMENTS) return false
    val controller = engagement ?: return false
    if (currentLegacyMedia(id.videoId) == null || !controller.open(id, mode)) return false
    closeAccountWorkspace()
    userProfiles.clearView()
    inputController.hide()
    mutableState.value = mutableState.value.copy(engagementOpen = true, profileOpen = false)
    return true
  }
  internal fun openCommentImage(view: EngagementView, comment: VideoComment, picture: CommentPicture) {
    val controller = engagement ?: return
    if (!supports(PlatformFeature.LEGACY_INTERACTIONS) || !state.value.engagementOpen || !controller.valid(view) || picture !in comment.pictures) return
    val media = currentLegacyMedia(view.identity.videoId) ?: return
    val comments = controller.state.value
    if (comments.root != comment && comments.comments.none { it == comment }) return
    inputController.hide()
    imageOrigin = Triple(media, view.identity, view.window)
    imageViewer.open(ImageSource("${media.stableKey}:${view.identity.generation}:${comment.id}:${picture.url}", picture.url))
  }
  internal fun closeImageViewer() {
    imageOrigin = null
    if (imageViewer.state.value.source != null) imageViewer.close()
  }
  internal fun closeEngagement(view: EngagementView) {
    if (engagement?.valid(view) != true) return
    hideEngagement()
  }
  internal fun closeUnavailableEngagement(expectedIdentity: MediaIdentity?) {
    if (!state.value.engagementOpen || state.value.selected?.identity != expectedIdentity || engagement?.state?.value?.identity != null) return
    hideEngagement()
  }
  internal fun hideEngagement() {
    closeImageViewer()
    if (!mutableState.value.engagementOpen) return
    inputController.hide()
    engagement?.closeView()
    mutableState.value = mutableState.value.copy(engagementOpen = false)
  }
  internal fun openEngagementLogin(view: EngagementView) {
    if (engagement?.valid(view) == true) openAccountWorkspace()
  }

  internal fun openUserProfile(identity: CreatorIdentity, seed: CreatorProfile? = null) {
    if (!admit(PlatformFeature.CREATOR_PROFILES) || identity.platformId != platformDescriptor.id) return
    hideEngagement()
    closeAccountWorkspace()
    inputController.hide()
    userProfiles.open(identity, seed)
    mutableState.value = mutableState.value.copy(profileOpen = true, guestProfileOpen = false, settingsPage = null)
  }

  internal fun openOwnProfile() {
    if (!admit(PlatformFeature.LEGACY_ACCOUNT)) return
    val legacy = legacyServices ?: return
    val accountUi = legacy.account.state.value
    val account = accountUi.account.takeUnless { accountUi.guestMode }
    val identity = account?.let { legacy.creatorIdentity(it.uid) }
    if (account != null && identity != null) {
      openUserProfile(identity, CreatorProfile(identity, account.name, account.avatarUrl))
    } else {
      hideEngagement()
      closeAccountWorkspace()
      inputController.hide()
      userProfiles.clearView()
      mutableState.value = mutableState.value.copy(guestProfileOpen = true, profileOpen = false, settingsPage = null)
    }
  }

  internal fun openSelectedCreator() {
    if (!admit(PlatformFeature.CREATOR_PROFILES)) return
    val selected = mutableState.value.selected ?: return
    val creator = mutableVideoContext.value.takeIf { it.identity == selected.identity }?.details?.creator
        ?: selected.creatorIdentity?.let { CreatorProfile(it, selected.authorName, selected.authorAvatarUrl) }
    creator?.let { openUserProfile(it.identity, it) }
  }

  internal fun closeUserProfile() {
    userProfiles.clearView()
    mutableState.value = mutableState.value.copy(profileOpen = false, guestProfileOpen = false, settingsPage = null)
  }

  internal fun selectProfileVideo(view: UserProfileView, video: Recommendation, position: ListScrollPosition): Boolean {
    if (!admit(PlatformFeature.CREATOR_PROFILES) || !admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(video.identity) ||
        !mutableState.value.profileOpen || !userProfiles.isCurrentView(view) ||
        userProfiles.state.value.videos.none { it == video }) return false
    selectSequenceSource(related = false)
    userProfiles.saveScroll(view, position)
    userProfiles.suspendUploadsForPlayback(view)
    inputController.hide()
    userProfiles.clearView()
    mutableState.value = mutableState.value.copy(profileOpen = false, profilePlaybackReturn = true,
        profileReturnCreator = view.identity.creator,
        selected = video, destination = ViriViriDestination.VIEWER, error = null)
    startPlaybackResolution(video)
    loadVideoContext(video.identity)
    return true
  }

  internal fun currentPlaybackInfo(context: Context): String {
    val ui = mutableState.value
    if (ui.selected == null || ui.selected.identity != ui.appliedPlaybackIdentity || ui.isResolvingPlayback) return context.getString(R.string.playback_waiting_track)
    return playerSession.playbackInfo(context)
  }

  private var settingsProfileUid: Long? = null

  internal fun openPlaybackSettings() {
    settingsProfileUid = accountController?.state?.value?.account?.uid.takeIf { state.value.profileOpen }
    inputController.hide()
    mutableState.value = mutableState.value.copy(settingsPage = SettingsPage.ROOT)
  }

  internal fun openSettingsPage(page: SettingsPage) {
    if (!state.value.settingsOpen) return
    inputController.hide()
    mutableState.value = mutableState.value.copy(settingsPage = page)
  }

  internal fun closePlaybackSettings() {
    if (state.value.inputUi.visible) {
      inputController.hide()
      return
    }
    if (state.value.settingsPage != SettingsPage.ROOT) {
      openSettingsPage(SettingsPage.ROOT)
      return
    }
    val originalUid = settingsProfileUid
    settingsProfileUid = null
    mutableState.value = mutableState.value.copy(settingsPage = null)
    if (originalUid != null && accountController?.state?.value?.account?.uid != originalUid) openOwnProfile()
  }

  internal fun updatePlaybackPreferences(update: (PlaybackPreferences) -> PlaybackPreferences) {
    val current = mutableState.value
    val next = update(current.playbackPreferences).normalized()
    if (next == current.playbackPreferences) return
    appPreferences.savePlaybackPreferences(next)
    mutableState.value = current.copy(playbackPreferences = next)
  }

  private var accountReturnUid: Long? = null

  internal fun manageOwnProfile(uid: Long) {
    if (!state.value.profileOpen || accountController?.state?.value?.account?.uid != uid) return
    openAccountWorkspace()
    accountReturnUid = uid
  }

  internal fun backFromAccountWorkspace() {
    val uid = accountReturnUid
    closeAccountWorkspace()
    if (state.value.settingsOpen) return
    if (uid != null && accountController?.state?.value?.account?.uid == uid) openOwnProfile()
  }

  fun openAccountWorkspace() {
    accountReturnUid = null
    if (!admit(PlatformFeature.LEGACY_ACCOUNT)) return
    hideEngagement()
    val current = mutableState.value
    if (!current.settingsOpen) userProfiles.clearView()
    inputController.hide()
    mutableState.value = mutableState.value.copy(accountOpen = true, profileOpen = current.settingsOpen && current.profileOpen)
  }

  fun closeAccountWorkspace() {
    accountReturnUid = null
    if (!mutableState.value.accountOpen) return
    inputController.hide()
    accountController?.cancelChallenge()
    mutableState.value = mutableState.value.copy(accountOpen = false)
  }

  fun selectSearchHistory(query: String) {
    submitSearchQuery(query)
  }

  fun removeSearchHistory(query: String) {
    if (!admit(PlatformFeature.SEARCH)) return
    updateSearchHistory(mutableState.value.searchWorkspace.history - query)
  }

  fun clearSearchHistory() {
    if (!admit(PlatformFeature.SEARCH)) return
    updateSearchHistory(emptyList())
  }

  private fun updateSearchHistory(history: List<String>) {
    val current = mutableState.value
    val workspace = current.searchWorkspace
    if (workspace.history == history) return
    appPreferences.saveSearchHistory(history)
    mutableState.value = current.copy(searchWorkspace = workspace.copy(
        history = history,
        isHistoryExpanded = workspace.isHistoryExpanded && history.isNotEmpty(),
    ))
  }

  fun toggleSearchHistoryExpanded() {
    if (!admit(PlatformFeature.SEARCH)) return
    val current = mutableState.value
    mutableState.value =
        current.copy(
            searchWorkspace =
                current.searchWorkspace.copy(isHistoryExpanded = !current.searchWorkspace.isHistoryExpanded)
        )
  }

  fun refreshSearchSuggestions() {
    // UX: the discovery section shows live hot searches from the selected platform.
    refreshHotSearch()
  }

  fun selectSearchSuggestion(query: String) {
    if (!admit(PlatformFeature.HOT_SEARCH)) return
    // UX: tapping a hot-search keyword jumps straight to its results, like search history.
    submitSearchQuery(query)
  }

  fun updateSearchEditorValue(value: TextFieldValue) {
    if (!supports(PlatformFeature.SEARCH)) return
    mutableState.value = mutableState.value.copy(searchWorkspace = mutableState.value.searchWorkspace.copy(editor = value))
  }

  fun updateSearchQuery(query: String) = updateSearchEditorValue(TextFieldValue(query, TextRange(query.length)))

  fun submitSearch() {
    if (!admit(PlatformFeature.SEARCH)) return
    if (inputController.state.value.targetId != "search" || !inputController.submit()) performSearchFromEditor()
  }

  fun performSearchFromEditor() = submitSearch(mutableState.value.searchQuery, mutableState.value.searchOptions)

  fun submitSearch(options: VideoListFilterState) {
    if (!admit(PlatformFeature.SEARCH)) return
    if (state.value.isShowingSearchResults && categoryQuery.isNotBlank()) {
      submitSearch(categoryQuery, options, keepEditor = true)
    } else {
      mutableState.value = state.value.copy(searchWorkspace = state.value.searchWorkspace.copy(options = options))
      submitSearch()
    }
  }

  fun returnToSearchEmptyFromResults() {
    returnToSearchEmpty()
  }

  private fun submitSearch(query: String, options: VideoListFilterState,
      category: SearchCategory = state.value.searchWorkspace.category, keepEditor: Boolean = false,
      recordHistory: Boolean = true) {
    if (!admit(PlatformFeature.SEARCH)) return
    inputController.releaseTarget("search")
    inputController.hide()
    val normalizedQuery = normalizeSearchQuery(query)
    val changedQuery = categoryQuery != normalizedQuery
    val targetCategory = if (changedQuery) SearchCategory.ALL else category
    categoryQuery = normalizedQuery
    categoryJob?.cancel()
    ++categoryRequest
    mutableCategoryResults.value = CategorySearchView(
        counts = if (changedQuery) emptyMap() else categoryResults.value.counts,
    )
    listJob?.cancel()
    nextCursorJob?.cancel()
    val requestId = searchRequestTracker.beginRequest()
    if (normalizedQuery.isBlank()) {
      mutableState.value =
          mutableState.value.copy(
              searchWorkspace =
                  mutableState.value.searchWorkspace.copy(
                      editor = TextFieldValue(),
                      route = SearchWorkspaceRoute.SEARCH_EMPTY,
                  ),
              isLoading = false,
              isLoadingNextPage = false,
              canLoadMore = false,
              nextCursor = null,
              loadedPageCursors = emptySet(),
              paginationError = null,
              paginationPaused = false,
              error = null,
          )
      return
    }
    if (recordHistory) {
      val history = mutableState.value.searchWorkspace.history
      updateSearchHistory((listOf(normalizedQuery) + history).distinct().take(MAX_SEARCH_HISTORY))
    }
    listJob =
        scope.launch {
          mutableState.value =
              mutableState.value.copy(
                  recommendations = emptyList(),
                  isLoading = true,
                  isLoadingNextPage = false,
                  canLoadMore = true,
                  nextCursor = null,
                  loadedPageCursors = emptySet(),
                  paginationError = null,
                  paginationPaused = false,
                  error = null,
                  searchWorkspace =
                      mutableState.value.searchWorkspace.copy(
                          editor = if (keepEditor) state.value.searchWorkspace.editor
                              else TextFieldValue(normalizedQuery, TextRange(normalizedQuery.length)),
                          route = SearchWorkspaceRoute.SEARCH_RESULTS,
                          scrollPosition = ListScrollPosition(),
                          options = options,
                          category = targetCategory,
                      ),
              )
          if (!targetCategory.hasVideoFilters || targetCategory == SearchCategory.ALL && options == VideoListFilterState()) {
            loadCategoryResults(normalizedQuery, targetCategory, 1)
          }
          if (!targetCategory.hasVideoFilters) {
            mutableState.value = state.value.copy(isLoading = false, canLoadMore = false)
            return@launch
          }
          runCatching { withContext(Dispatchers.IO) { contentSession.searchVideos(normalizedQuery, options) } }
              .onSuccess { response ->
                if (searchRequestTracker.isCurrent(requestId)) {
                  mutableState.value = mutableState.value.applyVideoPage(response, reset = true)
                  requestThumbnails(mutableState.value.recommendations)
                }
              }
              .onFailure { error ->
                if (searchRequestTracker.isCurrent(requestId)) {
                  val message = providerError(error, R.string.browse_search_failed)
                  mutableState.value =
                      mutableState.value.copy(
                          isLoading = false,
                          canLoadMore = false,
                          error = message,
                          transientMessages = enqueueError(message),
                      )
                }
              }
        }
  }

  fun loadNextPage(retryFailed: Boolean = false) {
    val current = mutableState.value
    if (!current.canRequestNextVideoPage(retryFailed)) return
    val cursor = current.nextCursor ?: return
    val requestId = searchRequestTracker.beginRequest()
    val searchQuery = categoryQuery.takeIf { current.isShowingSearchResults }
    mutableState.value = current.copy(isLoadingNextPage = true, error = null,
        paginationError = null, paginationPaused = false)
    nextCursorJob =
        scope.launch {
          val result =
              runCatching {
                withContext(Dispatchers.IO) {
                  if (searchQuery == null) {
                    contentSession.loadRecommendations(VideoPageRequest(cursor))
                  } else {
                    contentSession.searchVideos(searchQuery, current.searchOptions, VideoPageRequest(cursor))
                  }
                }
              }
          if (!searchRequestTracker.isCurrent(requestId)) return@launch
          result
              .onSuccess { response ->
                val latest = mutableState.value
                mutableState.value = latest.applyVideoPage(response, requestCursor = cursor)
                requestThumbnails(
                    mutableState.value.recommendations.filter { recommendation ->
                      latest.recommendations.none { it.identity == recommendation.identity }
                    }
                )
              }
              .onFailure { error ->
                val message = providerError(error, R.string.browse_more_failed)
                mutableState.value =
                    mutableState.value.copy(
                        isLoadingNextPage = false,
                        paginationError = message,
                        error = message,
                        transientMessages = enqueueError(message),
                    )
              }
        }
  }

  private fun requestThumbnails(recommendations: List<Recommendation>) {
    recommendations.mapNotNull { normalizedThumbnailUrl(it.coverUrl) }.distinct().forEach {
      requestThumbnail(it)
    }
  }

  /** Called when a lazy row enters composition, including after publication/cache eviction. */
  internal fun requestThumbnail(coverUrl: String?, retryFailed: Boolean = false) {
    val url = normalizedThumbnailUrl(coverUrl) ?: return
    if (!thumbnails.markLoading(url, retryFailed)) {
      // A repository hit may have been evicted from the separately bounded UI snapshot.
      publishThumbnailState(url)
      return
    }
    publishThumbnailState(url, ThumbnailState.Loading)
    scope.launch {
      val bitmap = thumbnailDownloads.withPermit {
        withContext(Dispatchers.IO) { thumbnails.download(url) }
      }
      thumbnails.store(url, bitmap)
      publishThumbnailState(url)
    }
  }

  private fun publishThumbnailState(url: String, state: ThumbnailState? = null) {
    val next = ((mutableThumbnailStates.value - url) +
        (url to (state ?: thumbnails.state(url) ?: ThumbnailState.Failed)))
    mutableThumbnailStates.value =
        if (next.size <= THUMBNAIL_CACHE_SIZE) {
          next
        } else {
          next.entries.toList().takeLast(THUMBNAIL_CACHE_SIZE).associate { it.toPair() }
        }
  }

  fun returnToRecommendationsFeed() {
    hideEngagement()
    closeUserProfile()
    mutableState.value = mutableState.value.copy(profilePlaybackReturn = false, profileReturnCreator = null)
    inputController.hide()
    mutableState.value =
        mutableState.value.copy(
            searchWorkspace =
                mutableState.value.searchWorkspace.copy(
                    editor = TextFieldValue(),
                    route = SearchWorkspaceRoute.RECOMMENDATIONS,
                )
        )
    refreshRecommendations()
  }

  fun selectRecommendation(recommendation: Recommendation, scrollPosition: ListScrollPosition): Boolean {
    if (!admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(recommendation.identity) ||
        mutableState.value.recommendations.none { it.identity == recommendation.identity }) return false
    hideEngagement()
    mutableState.value = mutableState.value.copy(profilePlaybackReturn = false, profileReturnCreator = null, profileOpen = false)
    val current = mutableState.value
    mutableState.value =
        if (current.isShowingSearchResults) {
          current.copy(
              selected = recommendation,
              destination = ViriViriDestination.VIEWER,
              isResolvingPlayback = true,
              error = null,
              searchWorkspace =
                  current.searchWorkspace.copy(
                      scrollPosition = scrollPosition,
                      workbenchReturnTarget = WorkbenchReturnTarget.SEARCH_RESULTS,
                  ),
          )
        } else {
          current.copy(
              selected = recommendation,
              destination = ViriViriDestination.VIEWER,
              isResolvingPlayback = true,
              error = null,
              recommendationScrollPosition = scrollPosition,
              searchWorkspace =
                  current.searchWorkspace.copy(
                      workbenchReturnTarget = WorkbenchReturnTarget.VIDEO_LIST,
                  ),
          )
        }
    selectSequenceSource(related = false)
    startPlaybackResolution(recommendation)
    loadVideoContext(recommendation.identity)
    return true
  }

  internal suspend fun deleteCloudWatchHistory(uid: Long, revision: Long, key: String) {
    val legacy = requireNotNull(legacyServices)
    val session = legacy.account.historySession()?.takeIf { it.uid == uid && it.revision == revision }
        ?: throw PlaybackProviderException("登录已变化")
    legacy.deleteWatchHistory(key, session)
  }

  internal suspend fun clearCloudWatchHistory(uid: Long, revision: Long) {
    val legacy = requireNotNull(legacyServices)
    val session = legacy.account.historySession()?.takeIf { it.uid == uid && it.revision == revision }
        ?: throw EngagementFailure("登录已变化")
    legacy.clearWatchHistory(session)
  }

  internal suspend fun loadCloudWatchHistory(uid: Long, revision: Long, cursor: WatchCursor?): WatchPage {
    val legacy = requireNotNull(legacyServices)
    val session = legacy.account.historySession()?.takeIf { it.uid == uid && it.revision == revision }
        ?: throw PlaybackProviderException("登录已变化")
    return withContext(Dispatchers.IO) { legacy.loadWatchHistory(session, cursor) }
  }

  internal fun selectWatchRecord(record: WatchRecord): Boolean {
    val video = record.video
    if (!admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(video.identity)) return false
    hideEngagement()
    closeUserProfile()
    inputController.hide()
    mutableState.value = state.value.copy(selected = video, destination = ViriViriDestination.VIEWER,
        profilePlaybackReturn = false, profileReturnCreator = null)
    selectSequenceSource(related = false)
    startPlaybackResolution(video, startPositionMs = record.resumeMs)
    loadVideoContext(video.identity)
    return true
  }

  /** Context selection preserves the center browse return target and scroll position. */
  internal fun selectContextVideo(video: Recommendation, expectedContext: MediaIdentity, fromRelated: Boolean = false) {
    if (!admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(video.identity)) return
    val current = mutableState.value
    if (current.selected?.identity == video.identity) return
    val context = mutableVideoContext.value
    if (current.selected?.identity != expectedContext || context.identity != expectedContext) return
    val related = supports(PlatformFeature.RELATED) && context.related.any { it == video }
    val collection = supports(PlatformFeature.DETAILS) && context.details.sections.any { section -> section.videos.any { it == video } }
    if (!related && !collection) return
    selectSequenceSource(fromRelated)
    if (fromRelated) {
      val queue = relatedSequence(context, expectedContext)
      relatedSequenceOwner = video.identity
      relatedSequenceQueue = queue.dropWhile { it.identity != video.identity }.drop(1)
    }
    mutableState.value = current.copy(selected = video, destination = ViriViriDestination.VIEWER)
    startPlaybackResolution(video)
    loadVideoContext(video.identity)
  }

  private var sequenceUsesRelated = false
  internal val isRelatedSequenceActive get() = sequenceUsesRelated
  private var relatedSequenceOwner: MediaIdentity? = null
  private var relatedSequenceQueue = emptyList<Recommendation>()

  internal fun selectSequenceSource(related: Boolean) {
    sequenceUsesRelated = related
    if (!related) {
      relatedSequenceOwner = null
      relatedSequenceQueue = emptyList()
    }
  }

  private fun relatedSequence(context: VideoContextState, selected: MediaIdentity): List<Recommendation> =
      context.related.filter { it.identity.videoIdentity() != selected.videoIdentity() }.distinctBy { it.identity }

  internal fun selectCollectionPlaybackMode(mode: CollectionPlaybackMode, related: Boolean) {
    selectSequenceSource(related)
    mutableState.value = state.value.copy(collectionPlaybackMode = mode)
    playerSession.player.repeatMode = if (mode == CollectionPlaybackMode.LOOP) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
  }

  private fun playNextInCollection() {
    val ui = state.value
    val selected = ui.selected ?: return
    val context = videoContext.value
    if (ui.isResolvingPlayback || ui.error != null || context.identity != selected.identity) return
    if (sequenceUsesRelated) {
      val queue = if (relatedSequenceOwner == selected.identity) relatedSequenceQueue else relatedSequence(context, selected.identity)
      val next = queue.firstOrNull() ?: return
      relatedSequenceOwner = next.identity
      relatedSequenceQueue = queue.drop(1)
      mutableState.value = ui.copy(selected = next, destination = ViriViriDestination.VIEWER)
      startPlaybackResolution(next)
      loadVideoContext(next.identity)
      return
    }
    val parts = context.details.parts
    val index = parts.indexOfFirst(selected::matchesPart)
    if (parts.isNotEmpty() && index < 0) return
    parts.getOrNull(index + 1)?.let {
      selectContextPart(it.identity, selected.identity)
      return
    }
    val videos = context.details.sections.flatMap { it.videos }
    val current = videos.indexOfFirst { it.identity.videoIdentity() == selected.identity.videoIdentity() }
    if (current >= 0) videos.getOrNull(current + 1)?.let { selectContextVideo(it, selected.identity) }
  }

  internal fun selectContextPart(identity: MediaIdentity, expectedContext: MediaIdentity) {
    if (!admit(PlatformFeature.DETAILS) || !admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(identity)) return
    val current = mutableState.value
    val selected = current.selected ?: return
    if (selected.identity != expectedContext) return
    val context = mutableVideoContext.value.takeIf { it.identity == selected.identity } ?: return
    val part = context.details.parts.firstOrNull { it.identity == identity } ?: return
    if (selected.matchesPart(part)) return
    selectSequenceSource(related = false)
    val next = selected.withPart(part)
    mutableState.value = current.copy(selected = next)
    startPlaybackResolution(next)
    loadVideoContext(next.identity)
  }

  private fun applyAcceptedEngagement(id: EngagementIdentity, before: EngagementRelation, after: EngagementRelation) {
    val account = accountController?.state?.value ?: return
    val context = mutableVideoContext.value
    val selected = mutableState.value.selected?.identity ?: return
    if (engagement == null || selected.videoId != id.videoId || context.identity != selected ||
        !context.detailsLoaded || account.interactionUid != id.uid || account.sessionRevision != id.revision) return
    val likeDelta = (if (after.liked) 1 else 0) - (if (before.liked) 1 else 0)
    val coinDelta = after.coins - before.coins
    fun Long.adjust(delta: Int) = if (delta > 0 && this > Long.MAX_VALUE - delta) Long.MAX_VALUE else (this + delta).coerceAtLeast(0)
    mutableVideoContext.value = context.copy(details = context.details.copy(
        likes = context.details.likes?.adjust(likeDelta), coins = context.details.coins?.adjust(coinDelta)))
  }

  internal fun retryVideoContext() {
    mutableState.value.selected?.identity?.let { loadVideoContext(it, force = true) }
  }

  private fun loadVideoContext(identity: MediaIdentity, force: Boolean = false) {
    if (!contentSession.accepts(identity) || (!force && mutableVideoContext.value.identity == identity)) return
    contextDetailsJob?.cancel()
    contextRelatedJob?.cancel()
    val requestId = contextRequests.beginRequest()
    val previous = mutableVideoContext.value
    val detailsSupported = supports(PlatformFeature.DETAILS)
    val relatedSupported = supports(PlatformFeature.RELATED)
    mutableVideoContext.value =
        (previous.takeIf { it.identity == identity } ?: VideoContextState(identity)).copy(
            loadingDetails = detailsSupported, loadingRelated = relatedSupported,
            detailsLoaded = detailsSupported && previous.identity == identity && previous.detailsLoaded,
            detailsError = if (detailsSupported) null else contentSession.unavailableMessage(PlatformFeature.DETAILS),
            relatedError = if (relatedSupported) null else contentSession.unavailableMessage(PlatformFeature.RELATED))
    fun isCurrent() = contextRequests.isCurrent(requestId) && mutableState.value.selected?.identity == identity
    if (detailsSupported) contextDetailsJob = scope.launch {
      try {
        val details = awaitPlatformOperation(scope) { contentSession.loadVideoContext(identity) }
        if (isCurrent()) {
          mutableVideoContext.value = mutableVideoContext.value.copy(
              details = details, loadingDetails = false, detailsLoaded = true)
        }
      } catch (_: CancellationException) {
        if (isCurrent()) mutableVideoContext.value = mutableVideoContext.value.copy(
            loadingDetails = false, detailsError = appContext.getString(R.string.browse_details_timeout))
      } catch (error: Exception) {
        if (isCurrent()) mutableVideoContext.value = mutableVideoContext.value.copy(
            loadingDetails = false, detailsError = providerError(error, R.string.browse_details_failed))
      }
    }
    if (relatedSupported) contextRelatedJob = scope.launch {
      try {
        val related = awaitPlatformOperation(scope) { contentSession.loadRelatedVideos(identity) }
        if (isCurrent()) {
          mutableVideoContext.value = mutableVideoContext.value.copy(related = related, loadingRelated = false)
        }
      } catch (_: CancellationException) {
        if (isCurrent()) mutableVideoContext.value = mutableVideoContext.value.copy(
            loadingRelated = false, relatedError = appContext.getString(R.string.browse_related_timeout))
      } catch (error: Exception) {
        if (isCurrent()) mutableVideoContext.value = mutableVideoContext.value.copy(
            loadingRelated = false, relatedError = providerError(error, R.string.browse_related_failed))
      }
    }
  }

  fun retrySelectedVideo() {
    val current = mutableState.value
    val selected = current.selected ?: return
    if (!canRetryImmersiveMedia(current.destination, selected, current.error, current.isResolvingPlayback)) return
    val retryCurrentSource = current.appliedPlaybackIdentity == selected.identity
    startPlaybackResolution(selected, quality = current.playbackQuality,
        startPositionMs = playerSession.player.currentPosition.takeIf { retryCurrentSource },
        playWhenReady = if (retryCurrentSource) playerSession.player.playWhenReady else current.playbackPreferences.autoplay,
        newSelection = !retryCurrentSource)
  }

  fun selectPlaybackQuality(quality: PlaybackQuality) = applyPlaybackQuality(quality, pausedFrame = null)

  internal fun reloadPausedFrameAtQuality(quality: PlaybackQuality, frame: PlayerSession.RenderedFrame) {
    val current = mutableState.value
    if (current.isResolvingPlayback || current.selected?.identity != current.appliedPlaybackIdentity ||
        frame.generation != current.appliedPlaybackGeneration || playerSession.player.playWhenReady) return
    applyPlaybackQuality(quality, pausedFrame = frame)
  }

  private fun applyPlaybackQuality(quality: PlaybackQuality, pausedFrame: PlayerSession.RenderedFrame?) {
    if (!admit(PlatformFeature.PLAYBACK)) return
    val current = mutableState.value
    if (current.playbackQuality == quality && (pausedFrame == null || current.error == null)) return
    mutableState.value = current.copy(playbackQuality = quality)
    current.selected?.let { selected ->
      startPlaybackResolution(
          recommendation = selected,
          quality = quality,
          startPositionMs = pausedFrame?.let { videoFrameSeekPositionMs(it.presentationTimeUs) }
              ?: playerSession.player.currentPosition.coerceAtLeast(0L),
          playWhenReady = pausedFrame == null && playerSession.player.playWhenReady,
          newSelection = false,
      )
    }
  }

  fun selectPlaybackDisplayRatio(displayRatio: PlaybackDisplayRatio) {
    val current = mutableState.value
    if (current.playbackDisplayRatio == displayRatio) return
    mutableState.value = current.copy(playbackDisplayRatio = displayRatio)
  }

  fun selectPlaybackCanvasSize(canvasSize: PlaybackCanvasSize) {
    val current = mutableState.value
    if (current.playbackCanvasSize == canvasSize && current.playbackStageScale == canvasSize.scale) return
    appPreferences.savePlaybackStageScale(canvasSize.scale)
    mutableState.value =
        current.copy(
            playbackCanvasSize = canvasSize,
            playbackStageScale = canvasSize.scale,
        )
  }

  fun setPlaybackStageScale(stageScale: Float) {
    val current = mutableState.value
    val nextScale = PlaybackCanvasSize.clampStageScale(stageScale)
    if (nextScale == current.playbackStageScale) return
    appPreferences.savePlaybackStageScale(nextScale)
    mutableState.value = current.copy(playbackStageScale = nextScale)
  }

  fun adjustPlaybackStageScale(delta: Float) {
    setPlaybackStageScale(mutableState.value.playbackStageScale + delta)
  }

  /**
   * Persists and publishes the stage curvature — ONE value shared by every layer.
   *
   * Video, danmaku and backdrop are kept in lockstep. They have to be: the backdrop exists to dim the
   * MediaStage, so a backdrop on a different radius cannot dim it, and a danmaku plane on a different
   * radius slices through it. A layer added later (subtitles, for instance) inherits the same value by
   * simply reading [ViriViriUiState.playbackCurvature] — there is nothing per-layer to opt into.
   */
  fun setPlaybackCurvature(curvature: PlaybackStageCurvature) {
    val current = mutableState.value
    if (current.playbackCurvature == curvature) return
    appPreferences.savePlaybackCurvature(curvature)
    mutableState.value = current.copy(playbackCurvature = curvature)
  }

  /**
   * Thumbstick curvature step for the whole stage. [curveDelta] follows
   * [PlaybackStageCurvature.adjustedBy]: positive bends tighter, negative flattens back towards
   * [PlaybackStageCurvature.Flat].
   */
  fun adjustPlaybackCurvature(curveDelta: Float) {
    setPlaybackCurvature(mutableState.value.playbackCurvature.adjustedBy(curveDelta))
  }

  internal fun restoreImmersiveEnvironment(cockpitAvailable: Boolean): ImmersiveEnvironment =
      ImmersiveEnvironment.restore(appPreferences.loadImmersiveEnvironmentId(), cockpitAvailable)

  internal fun persistImmersiveEnvironment(environment: ImmersiveEnvironment) {
    appPreferences.saveImmersiveEnvironmentId(environment.id)
  }

  /**
   * Loads the user-adjusted immersive stage world Y. Returns the authored default height
   * when the user never grabbed the stage. Only the height survives restarts; horizontal
   * position and yaw are reset to their authored defaults every launch.
   */
  fun loadWorkbenchStageYOrDefault(defaultY: Float = STAGE_DEFAULT_WORLD_Y): Float =
      appPreferences.loadWorkbenchStageY() ?: defaultY

  /** Persists the user-adjusted immersive stage world Y after a grab finishes. */
  fun persistWorkbenchStageY(y: Float) {
    appPreferences.saveWorkbenchStageY(y)
  }

  /**
   * Clears the persisted stage Y so the next launch uses the authored default again.
   * Returns the default height so callers can also snap the stage back immediately.
   */
  fun resetWorkbenchStageY(): Float {
    appPreferences.clearWorkbenchStageY()
    return STAGE_DEFAULT_WORLD_Y
  }

  private fun startPlaybackResolution(
      recommendation: Recommendation,
      quality: PlaybackQuality = mutableState.value.playbackPreferences.quality,
      startPositionMs: Long? = null,
      playWhenReady: Boolean = mutableState.value.playbackPreferences.autoplay,
      newSelection: Boolean = true,
  ) {
    if (!admit(PlatformFeature.PLAYBACK) || !contentSession.accepts(recommendation.identity)) return
    val preferences = mutableState.value.playbackPreferences
    localWatchHistory.save()
    val targetPosition = when {
      !newSelection -> startPositionMs ?: 0L
      !preferences.resume || guestMode -> 0L
      startPositionMs != null -> startPositionMs
      else -> localWatchHistory.records.value.firstOrNull { sameWatchPart(it.video, recommendation) }?.resumeMs ?: 0L
    }
    localWatchHistory.bind(null)
    val request = contentSession.beginPlayback(recommendation.identity)
    playerSession.captions.setMedia(request.identity)
    playbackRequestId = request.generation
    playbackResolutionJob?.cancel()
    resetDanmakuStream()
    mutableState.value =
        mutableState.value.copy(
            playbackGeneration = request.generation,
            playbackQuality = quality,
            playbackDisplayRatio = if (newSelection) preferences.ratio else mutableState.value.playbackDisplayRatio,
            isResolvingPlayback = true,
            isLoadingDanmaku = supports(PlatformFeature.DANMAKU),
            danmakuEvents = emptyList(),
            danmakuLaneAssignments = emptyMap(),
            danmakuRenderMetrics = emptyMap(),
            error = null,
        )
    fun isCurrent() = contentSession.isCurrent(request) && mutableState.value.selected?.identity == request.identity
    playbackResolutionJob =
        scope.launch {
          try {
            val description = awaitPlatformOperation(scope) {
              contentSession.resolvePlaybackSource(request, quality, preferences.tryGuest1080p)
            }
            if (isCurrent()) {
              val source = mediaSourceFactory.create(description)
              playerSession.setMediaSource(source, description, request.generation, targetPosition, playWhenReady,
                  preferHardware = preferences.preferHardware, initialSpeed = preferences.speed.takeIf { newSelection })
              if (!guestMode) localWatchHistory.bind(recommendation)
              prepareSeekStoryboard(request.identity)
              mutableState.value =
                  mutableState.value.copy(isResolvingPlayback = false, isLoadingDanmaku = false,
                      appliedPlaybackIdentity = request.identity, appliedPlaybackGeneration = request.generation)
            }
          } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            if (isCurrent()) {
              val message = playbackResolutionError(error, appContext::getString)
              mutableState.value =
                  mutableState.value.copy(
                      isResolvingPlayback = false, isLoadingDanmaku = false,
                      error = message,
                      transientMessages = enqueueError(message),
                  )
            }
          } catch (_: CancellationException) {
            // A newer selection or retry owns the current loading/error state.
          } catch (error: Throwable) {
            if (isCurrent()) {
              val message = playbackResolutionError(error, appContext::getString)
              mutableState.value =
                  mutableState.value.copy(
                      isResolvingPlayback = false, isLoadingDanmaku = false,
                      error = message,
                      transientMessages = enqueueError(message),
                  )
            }
          }
        }
  }

  private fun providerError(error: Throwable, @androidx.annotation.StringRes fallback: Int): String =
      (error as? PlaybackProviderException)?.platformMessage ?: appContext.getString(fallback)

  private fun enqueueError(text: String): TransientMessageState =
      enqueueErrorMessage(mutableState.value.transientMessages, ++transientMessageId, text)

  fun returnToRecommendations() {
    hideEngagement()
    if (mutableState.value.profilePlaybackReturn) {
      mutableState.value.profileReturnCreator?.let {
        openUserProfile(it)
        return
      }
    }
    mutableState.value = mutableState.value.copy(destination = ViriViriDestination.RECOMMENDATIONS, error = null)
  }

  fun requestImmersiveBrowseReturn() {
    mutableImmersiveBrowseCommands.tryEmit(ImmersiveBrowseCommand.RETURN_TO_PLAYBACK)
  }

  fun selectAdjacentRecommendation(direction: Int) {
    val current = mutableState.value
    val index = current.recommendations.indexOfFirst { it.identity == current.selected?.identity }
    if (index >= 0 && current.recommendations.isNotEmpty()) {
      selectRecommendation(
          current.recommendations[(index + direction + current.recommendations.size) % current.recommendations.size],
          if (current.isShowingSearchResults) current.searchScrollPosition else current.recommendationScrollPosition,
      )
    }
  }
}

internal fun Player.togglePlayback() {
  if (playbackState == Player.STATE_ENDED) {
    seekTo(0L)
    play()
  } else if (playWhenReady) {
    pause()
  } else {
    play()
  }
}
