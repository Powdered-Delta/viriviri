package com.m0e_n00b.viriviri

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchFooterAction
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelShell
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSecondaryText
import com.m0e_n00b.spatialworkbench.compose.WorkbenchSection
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTitle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

@Composable
internal fun ImmersiveLeftPanel(
    // Required, not defaulted: see ImmersiveCenterContentPanel.
    appState: ViriViriAppState,
    palette: CinemaPalette = CinemaPalette.DARK,
    onOpenCreator: (() -> Unit)? = null,
    onReturnProfile: (() -> Unit)? = null,
    onOpenEngagement: ((EngagementIdentity, EngagementMode) -> Unit)? = null,
    onShowComments: (() -> Unit)? = null,
) {
  val state by appState.state.collectAsState()
  val detailScroll = androidx.compose.runtime.remember(state.selected?.identity) { androidx.compose.foundation.ScrollState(0) }
  if (onShowComments == null && state.engagementOpen && !state.accountOpen && !state.profileOpen) {
    EngagementScreen(appState, palette)
  } else {
    ImmersiveVideoDetailPanel(selected = state.selected, palette = palette, appState = appState,
        onOpenCreator = onOpenCreator, onReturnProfile = onReturnProfile, onOpenEngagement = onOpenEngagement,
        onShowComments = onShowComments, detailScroll = detailScroll)
  }
}

@Composable
private fun ImmersiveVideoDetailPanel(
    selected: Recommendation?,
    palette: CinemaPalette,
    appState: ViriViriAppState,
    onOpenCreator: (() -> Unit)?,
    onReturnProfile: (() -> Unit)?,
    onOpenEngagement: ((EngagementIdentity, EngagementMode) -> Unit)?,
    onShowComments: (() -> Unit)?,
    detailScroll: androidx.compose.foundation.ScrollState,
) {
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val controller = appState.engagement
  val engagement = controller?.state?.collectAsState()?.value
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle

  Box(modifier = Modifier.fillMaxSize()) {
    // UX: the left panel is split into a scrollable body and one fixed comment footer; it has no header band.
    WorkbenchPanelShell(style = style) {
      Column(
          modifier = Modifier.weight(1f).verticalScroll(detailScroll),
      ) {
        WorkbenchSection(style = style) {
          WorkbenchTitle(selected?.title ?: stringResource(R.string.detail_no_video), style = style)
          VideoMetadata(appState, palette)
          EngagementEntry(appState, palette, onOpenEngagement, includeComments = false,
              besideComments = onShowComments != null)
        }
        CreatorProfileEntry(appState, palette, onOpenCreator)
        val ui by appState.state.collectAsState()
        if (ui.profilePlaybackReturn) androidx.compose.material.TextButton(onClick = {
          if (onReturnProfile != null) onReturnProfile() else appState.returnToRecommendations()
        }) { Text("返回用户主页", color = style.text) }
        WorkbenchSection(style = style) {
          VideoDescription(appState, palette)
        }
      }
      if (controller != null && appState.supports(PlatformFeature.LEGACY_INTERACTIONS)) {
        WorkbenchFooterAction(label = stringResource(R.string.detail_comments), icon = Icons.AutoMirrored.Filled.Comment, style = style,
            onClick = {
              val id = engagement?.identity
              if (id != null && appState.currentLegacyMedia(id.videoId) == selected?.identity &&
                  lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && controller.state.value.identity == id) {
                if (onShowComments != null) onShowComments()
                else if (onOpenEngagement != null) onOpenEngagement(id, EngagementMode.COMMENTS)
                else appState.openEngagement(id, EngagementMode.COMMENTS)
              }
            })
      }
    }
  }
}
