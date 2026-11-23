package com.m0e_n00b.viriviri

import androidx.compose.runtime.*
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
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
    palette: CinemaPalette = CinemaPalette.DARK,
    onVideoSelected: () -> Unit = {},
    onReturnToPlayback: () -> Unit,
    onDismissWorkbench: () -> Unit = {},
) {
  var historyVisible by remember { mutableStateOf(false) }
  var historyRefresh by remember { mutableIntStateOf(0) }
  RecommendationPanel(
      appState = appState,
      palette = palette,
      showViewerContent = false,
      onVideoSelected = onVideoSelected,
      onReturnToPlayback = onReturnToPlayback,
      onDismissWorkbench = onDismissWorkbench,
      onOpenHistory = { historyRefresh++; historyVisible = true },
  )
  if (historyVisible) {
    val style = WorkbenchPanelStyle.fromPalette(palette)
    MaterialTheme(colors = darkColors(surface = style.surface, onSurface = style.text, primary = style.accent)) {
      WatchHistoryScreen(appState, visible = true, refreshRequest = historyRefresh,
          miniPlayerVisible = false, onBack = { historyVisible = false }, onImmersive = null,
          onSelect = { record ->
            if (appState.selectWatchRecord(record)) {
              historyVisible = false
              onVideoSelected()
            }
          })
    }
  }
}
