package com.m0e_n00b.viriviri

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.m0e_n00b.spatialworkbench.compose.LocalTransparentWorkbenchPage
import androidx.compose.runtime.*
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/**
 * Hosts the center route from SearchWorkspaceState; it does not own a second route bridge.
 *
 * Dismissal ownership: outside the Workbench, `WorkbenchOuterDismiss` (see
 * `attachOuterDismissInput`) owns dismissal. Within the center panel, only the
 * `WORKBENCH_EMPTY` route is dismissible from blank space -- the empty list is effectively a
 * background surface. In a content route (list / search / detail) blank space stays inert so a
 * stray click cannot close the Workbench mid-browse.
 */
@Composable
internal fun ImmersiveCenterContentPanel(
    // Required, not defaulted: a composable must not reach for the host singleton itself. The host
    // passes its state in, which is what keeps this file an adapter rather than a second state owner.
    appState: ViriViriAppState,
    palette: CinemaPalette = LocalWorkbenchTheme.current.palette,
    onVideoSelected: () -> Unit = {},
    historyVisible: Boolean,
    onHistoryVisibilityChange: (Boolean) -> Unit,
    onDismissWorkbench: () -> Unit,
    onReturnToPlayback: () -> Unit,
    showMessages: Boolean,
) {
  val state by appState.state.collectAsState()
  val savedPages = rememberSaveableStateHolder()
  val theme = LocalWorkbenchTheme.current
  var historyRefresh by remember { mutableIntStateOf(0) }
  val transparentPage = !historyVisible && !state.accountOpen &&
      !state.profileOpen && !state.guestProfileOpen && !state.settingsOpen
  ImmersivePanelFrame(transparentPage = transparentPage) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(theme.pageSpacing)) {
      if (state.selected != null) {
        Surface(
            modifier = Modifier.align(Alignment.End).padding(end = theme.pageInset),
            shape = MaterialTheme.shapes.medium,
            color = theme.panel.surface,
        ) {
          PanelIconButton(Icons.Default.OndemandVideo, stringResource(R.string.viewer_back_video), theme.panel, onClick = onReturnToPlayback)
        }
      }
      Box(Modifier.weight(1f).fillMaxWidth().clip(MaterialTheme.shapes.large)) {
        if (historyVisible) {
          WatchHistoryScreen(appState, visible = true, refreshRequest = historyRefresh,
              miniPlayerVisible = false, palette = palette, onBack = { onHistoryVisibilityChange(false) }, onImmersive = null,
              onSelect = { record ->
                if (appState.selectWatchRecord(record)) {
                  onHistoryVisibilityChange(false)
                  onVideoSelected()
                }
              })
        } else {
          savedPages.SaveableStateProvider("center") {
            RecommendationPanel(
                appState = appState,
                palette = palette,
                showViewerContent = false,
                onVideoSelected = onVideoSelected,
                onDismissWorkbench = onDismissWorkbench,
                onOpenHistory = { historyRefresh++; onHistoryVisibilityChange(true) },
            )
          }
        }
      }
    }
    if (showMessages) {
      AppMessageOverlay(appState, PlaybackHostMode.IMMERSIVE,
          Modifier.align(Alignment.BottomCenter).padding(theme.pageInset))
    }
  }
}

@Composable
internal fun ImmersivePanelFrame(transparentPage: Boolean = false, content: @Composable BoxScope.() -> Unit) {
  val theme = LocalWorkbenchTheme.current
  Box(Modifier.fillMaxSize().padding(top = theme.pageSpacing).clip(MaterialTheme.shapes.large)) {
    CompositionLocalProvider(LocalTransparentWorkbenchPage provides transparentPage) { content() }
  }
}
