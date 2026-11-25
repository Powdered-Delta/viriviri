package com.m0e_n00b.viriviri

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.TransientMessageHost

@Composable
internal fun AppMessageOverlay(
    app: ViriViriAppState,
    mode: PlaybackHostMode,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
) {
  if (ViriViriApplication.playbackLifecycle.visibleMode.collectAsState().value != mode) return
  val state = app.state.collectAsState().value.transientMessages
  TransientMessageHost(
      state = state,
      palette = LocalWorkbenchTheme.current.palette,
      onEvent = app::dispatchTransientMessage,
      onAction = { _, _ -> },
      modifier = modifier,
      interactive = interactive,
  )
}
