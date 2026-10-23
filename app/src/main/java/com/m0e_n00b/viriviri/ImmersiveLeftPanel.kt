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
import androidx.compose.material.icons.filled.Comment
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
) {
  val state by appState.state.collectAsState()
  // UX: the original angled left panel is always Detail; Search and VideoList belong to CenterContentPanel.
  ImmersiveVideoDetailPanel(selected = state.selected, palette = palette, appState = appState,
      onOpenCreator = onOpenCreator, onReturnProfile = onReturnProfile, onOpenEngagement = onOpenEngagement)
}

@Composable
private fun ImmersiveVideoDetailPanel(
    selected: Recommendation?,
    palette: CinemaPalette,
    appState: ViriViriAppState,
    onOpenCreator: (() -> Unit)?,
    onReturnProfile: (() -> Unit)?,
    onOpenEngagement: ((EngagementIdentity, EngagementMode) -> Unit)?,
) {
  val style = WorkbenchPanelStyle.fromPalette(palette)
  val engagement by appState.engagement.state.collectAsState()
  val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle

  Box(modifier = Modifier.fillMaxSize()) {
    // UX: the left panel is split into a scrollable body and one fixed comment footer; it has no header band.
    WorkbenchPanelShell(style = style) {
      Column(
          modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
      ) {
        WorkbenchSection(style = style) {
          WorkbenchTitle(selected?.title ?: stringResource(R.string.detail_no_video), style = style)
          WorkbenchSecondaryText(videoMetrics(selected), style = style)
          EngagementEntry(appState, palette, onOpenEngagement, includeComments = false)
        }
        CreatorProfileEntry(appState, palette, onOpenCreator)
        val ui by appState.state.collectAsState()
        if (ui.profilePlaybackReturn) androidx.compose.material.TextButton(onClick = {
          if (onReturnProfile != null) onReturnProfile() else appState.returnToRecommendations()
        }) { Text("返回用户主页", color = style.text) }
        WorkbenchSection(style = style) {
          WorkbenchSecondaryText(stringResource(R.string.detail_no_description), style = style)
        }
      }
      WorkbenchFooterAction(label = stringResource(R.string.detail_comments), icon = Icons.Default.Comment, style = style,
          onClick = {
            val id = engagement.identity
            if (id != null && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && appState.engagement.state.value.identity == id) {
              if (onOpenEngagement != null) onOpenEngagement(id, EngagementMode.COMMENTS)
              else appState.openEngagement(id, EngagementMode.COMMENTS)
            }
          })
    }
  }
}

@Composable
private fun videoMetrics(selected: Recommendation?): String {
  if (selected == null) return stringResource(R.string.detail_no_metrics)
  return listOfNotNull(
          selected.viewCount?.let { stringResource(R.string.detail_views, compactCount(it)) },
          selected.durationSeconds?.let { formatTransportTimecode(it * 1_000L) },
      )
      .ifEmpty { listOf(stringResource(R.string.detail_no_metrics)) }
      .joinToString(" · ")
}

private fun compactCount(value: Long?): String =
    when {
      value == null -> "--"
      value >= 100_000_000L -> "%.1f亿".format(value / 100_000_000f)
      value >= 10_000L -> "%.1f万".format(value / 10_000f)
      else -> value.toString()
    }
