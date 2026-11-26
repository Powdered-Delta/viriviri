package com.m0e_n00b.viriviri

import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme

class PancakeActivity : ComponentActivity() {
  internal var seekStickInput: ((horizontal: Int, vertical: Int) -> Unit)? = null

  override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
    val input = seekStickInput
    if (input != null && event.isFromSource(InputDevice.SOURCE_JOYSTICK) &&
        event.actionMasked == MotionEvent.ACTION_MOVE) {
      fun direction(primary: Int, secondary: Int): Int {
        val left = event.getAxisValue(primary)
        val right = event.getAxisValue(secondary)
        val value = if (kotlin.math.abs(left) >= kotlin.math.abs(right)) left else right
        return when {
          value >= 0.5f -> 1
          value <= -0.5f -> -1
          else -> 0
        }
      }
      input(direction(MotionEvent.AXIS_X, MotionEvent.AXIS_RX),
          -direction(MotionEvent.AXIS_Y, MotionEvent.AXIS_RY))
      return true
    }
    return super.dispatchGenericMotionEvent(event)
  }

  override fun onWindowFocusChanged(hasFocus: Boolean) {
    super.onWindowFocusChanged(hasFocus)
    if (!hasFocus) seekStickInput?.invoke(0, 0)
  }

  override fun onStart() {
    super.onStart()
    ViriViriApplication.appState.playerSession.beginOutputHandoff(to2d = true)
    ViriViriApplication.appState.restorePancakeBrowseRoute()
  }

  override fun onResume() {
    super.onResume()
    ViriViriApplication.playbackLifecycle.show(this, PlaybackHostMode.PANEL)
  }

  override fun onStop() {
    super.onStop()
    ViriViriApplication.playbackLifecycle.stopped(this)
  }

  override fun onDestroy() {
    super.onDestroy()
    ViriViriApplication.playbackLifecycle.destroyed(this)
  }

  override fun onPause() {
    ViriViriApplication.appState.localWatchHistory.save()
    ViriViriApplication.appState.imageViewer.pauseHost(this)
    super.onPause()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setTheme(R.style.PanelAppThemeTransparent)
    setThemedContent {
      PancakeScreen(ViriViriApplication.appState) {
        if (!ViriViriApplication.playbackLifecycle.handoff(this, PlaybackHostMode.IMMERSIVE)) return@PancakeScreen
        ViriViriApplication.appState.playerSession.beginOutputHandoff(to2d = false)
        startActivity(
            Intent(this, SpatialVideoSampleActivity::class.java).apply {
              action = Intent.ACTION_MAIN
              putExtra(SpatialVideoSampleActivity.EXTRA_REATTACH_IMMERSIVE_OUTPUT, true)
              addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        finishAndRemoveTask()
      }
    }
  }
}

@Composable
private fun PancakeScreen(appState: ViriViriAppState, onReturnToImmersive: () -> Unit) {
  val state by appState.state.collectAsState()
  val viewer by appState.imageViewer.state.collectAsState()
  val context = androidx.compose.ui.platform.LocalContext.current
  var miniPlayer by rememberSaveable { mutableStateOf(false) }
  var fullscreen by rememberSaveable { mutableStateOf(false) }
  var historyVisible by rememberSaveable { mutableStateOf(false) }
  var historyPlayback by rememberSaveable { mutableStateOf(false) }
  var historyOriginUid by rememberSaveable { mutableStateOf<Long?>(null) }
  var historyRefresh by rememberSaveable { mutableStateOf(0) }
  fun showHistory(fromProfile: Boolean = false) {
    historyOriginUid = if (fromProfile) appState.accountController?.state?.value?.account?.uid else null
    historyRefresh++
    historyVisible = true
  }
  val viewerVisible = !miniPlayer && state.destination == ViriViriDestination.VIEWER
  val fullscreenVisible = fullscreen && viewerVisible
  val listHeader = !viewerVisible && !state.accountOpen && !state.profileOpen && !state.guestProfileOpen && !state.settingsOpen && !state.engagementOpen &&
      state.searchWorkspace.route in listOf(SearchWorkspaceRoute.RECOMMENDATIONS, SearchWorkspaceRoute.SEARCH_RESULTS, SearchWorkspaceRoute.SEARCH_EMPTY)
  val searchRoute = state.searchWorkspace.route
  val account = appState.accountController?.state?.collectAsState()?.value?.account
  androidx.activity.compose.BackHandler(listHeader && !state.inputUi.visible && searchRoute != SearchWorkspaceRoute.RECOMMENDATIONS) {
    if (searchRoute == SearchWorkspaceRoute.SEARCH_RESULTS) appState.returnToSearchEmpty() else appState.closeSearchWorkspace()
  }
  val browseActions: @Composable () -> Unit = {
    // Only app-wide shortcuts belong to this trailing header group.
    if (listHeader && searchRoute == SearchWorkspaceRoute.RECOMMENDATIONS && appState.supports(PlatformFeature.SEARCH)) {
      PancakeIcon(Icons.Default.Search, stringResource(R.string.nav_search), onClick = appState::openSearchWorkspace)
    }
    if (account == null && appState.supports(PlatformFeature.PLAYBACK)) {
      PancakeIcon(Icons.Default.History, stringResource(R.string.history_title)) { showHistory() }
    }
    if (appState.supports(PlatformFeature.LEGACY_ACCOUNT) && appState.accountController != null) {
      AccountAvatarButton(appState, MaterialTheme.colors.onSurface, onClick = appState::openOwnProfile)
    } else {
      PancakeIcon(Icons.Default.Settings, stringResource(R.string.nav_settings), onClick = appState::openPlaybackSettings)
    }
    PancakeImmersiveAction(onClick = onReturnToImmersive)
  }
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val keyboardHeightLimit = minOf(348.dp, maxHeight * 0.5f)
    val dockAccountKeyboard = state.accountOpen && state.inputUi.visible
    val accountKeyboardHeight = minOf(320.dp, maxHeight * 0.42f)
    Column(
        modifier = Modifier.fillMaxSize().background(if (fullscreenVisible) LocalWorkbenchTheme.current.mediaBackground else LocalWorkbenchTheme.current.panel.background)
            .padding(if (viewerVisible && !fullscreenVisible) LocalWorkbenchTheme.current.pageInset else 0.dp)
            .then(if (state.accountOpen) Modifier.imePadding() else Modifier),
        verticalArrangement = Arrangement.spacedBy(LocalWorkbenchTheme.current.pageSpacing),
    ) {
      if (!historyVisible && !viewerVisible && !listHeader && !state.profileOpen && !state.accountOpen && !state.guestProfileOpen && !state.settingsOpen) Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        browseActions()
      }
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        RecommendationContent(
            if (miniPlayer) state.copy(destination = ViriViriDestination.RECOMMENDATIONS) else state,
            appState,
            showPlayer = true,
            profileActions = { PancakeImmersiveAction(onClick = onReturnToImmersive) },
            onOpenHistory = { showHistory(fromProfile = account != null) },
            listActions = if (listHeader) browseActions else null,
            onVideoSelected = { fullscreen = false; miniPlayer = false; historyPlayback = false },
            pancakeViewer = {
              PancakeViewer(
                  state, appState, fullscreenVisible,
                  onFullscreenChange = { appState.hideEngagement(); fullscreen = it },
                  onDetailBack = {
                    appState.localWatchHistory.save()
                    appState.hideEngagement()
                    miniPlayer = true
                    if (historyPlayback) historyVisible = true
                    else if (state.profilePlaybackReturn) appState.openPlaybackReturnRoute()
                  },
                  onMinimize = { appState.localWatchHistory.save(); appState.hideEngagement(); miniPlayer = true },
                  onHome = {
                    historyPlayback = false
                    appState.returnToRecommendationsFeed()
                    fullscreen = false
                    miniPlayer = true
                  },
                  onReturnToImmersive = { appState.hideEngagement(); onReturnToImmersive() },
              )
            },
        )
        WatchHistoryScreen(appState, historyVisible, historyRefresh, miniPlayer && state.selected != null, onBack = {
          historyVisible = false
          if (historyOriginUid != null && !appState.state.value.profileOpen &&
              historyOriginUid == appState.accountController?.state?.value?.account?.uid) appState.openOwnProfile()
        }, onImmersive = onReturnToImmersive, onSelect = { record ->
          if (appState.selectWatchRecord(record)) {
            historyVisible = false
            historyPlayback = true
            fullscreen = false
            miniPlayer = false
          }
        })
        if (miniPlayer && state.selected != null && !state.accountOpen && !state.profileOpen && !state.guestProfileOpen && !state.settingsOpen && !state.inputUi.visible) {
          androidx.compose.material.Surface(
              modifier = Modifier.align(Alignment.BottomEnd).width(250.dp).clickable(
                  interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() },
                  indication = null,
              ) {},
              color = LocalWorkbenchTheme.current.panel.surface,
          ) {
            Column {
              PlayerOutput(appState.playerSession, Modifier.fillMaxWidth().height(140.dp), state.playbackDisplayRatio)
              PancakeMiniActions(
                  appState.playerSession.player,
                  onFullscreen = { historyVisible = false; fullscreen = true; miniPlayer = false },
                  onClose = {
                    appState.playerSession.player.pause()
                    appState.returnToRecommendations()
                    fullscreen = false
                    miniPlayer = false
                  },
              )
            }
          }
        }
        if (viewer.source != null) {
          Box(Modifier.fillMaxSize().background(LocalWorkbenchTheme.current.overlayScrim)
              .clickable(interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }, indication = null) {},
              contentAlignment = Alignment.Center) {
            ImageViewerPanel(appState.imageViewer, onShare = { intent ->
              try { context.startActivity(intent); true } catch (_: android.content.ActivityNotFoundException) { false }
              catch (_: SecurityException) { false }
            }, modifier = Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.95f))
          }
        }
        if (state.inputUi.visible && !dockAccountKeyboard) {
          Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(keyboardHeightLimit)
              .background(LocalWorkbenchTheme.current.panel.surface)) {
            AppInputConsole(appState.inputController)
          }
        }
      }
      if (dockAccountKeyboard) {
        Box(Modifier.fillMaxWidth().height(accountKeyboardHeight).background(MaterialTheme.colors.surface)) {
          AppInputConsole(appState.inputController)
        }
      }
    }
    AppMessageOverlay(appState, PlaybackHostMode.PANEL,
        Modifier.align(if (state.inputUi.visible) Alignment.TopCenter else Alignment.BottomCenter)
            .padding(LocalWorkbenchTheme.current.pageInset).widthIn(max = 480.dp))
  }
}
