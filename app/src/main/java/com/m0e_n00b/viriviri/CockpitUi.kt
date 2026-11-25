package com.m0e_n00b.viriviri

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.m0e_n00b.spatialworkbench.compose.DefaultWorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelShell
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import kotlinx.coroutines.delay

internal enum class CockpitDockAction(@StringRes val label: Int, val icon: ImageVector) {
  VIDEO_LIST(R.string.nav_video_list, Icons.Outlined.VideoLibrary),
  DETAILS(R.string.cockpit_dock_details, Icons.Outlined.Description),
  PLAYBACK(R.string.cockpit_dock_playback, Icons.Outlined.PlayCircleOutline),
  PLAYLIST(R.string.cockpit_context_sequence, Icons.AutoMirrored.Outlined.PlaylistPlay),
  COMMENTS(R.string.detail_comments, Icons.AutoMirrored.Outlined.Comment),
}

@Composable
internal fun CockpitDock(actions: Set<CockpitDockAction>, onAction: (CockpitDockAction) -> Unit) {
  val style = DefaultWorkbenchPanelStyle
  val shape = RoundedCornerShape(8.dp)
  Row(
      modifier = Modifier.fillMaxSize().clip(shape).background(style.background)
          .border(1.dp, style.border, shape).padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    CockpitDockAction.entries.forEach { action ->
      if (action != CockpitDockAction.VIDEO_LIST) {
        Box(Modifier.width(1.dp).fillMaxHeight(0.5f).background(style.border))
      }
      CockpitDockButton(action, action in actions, Modifier.weight(1f)) { onAction(action) }
    }
  }
}

@Composable
private fun CockpitDockButton(
    action: CockpitDockAction,
    open: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
  val style = DefaultWorkbenchPanelStyle
  val source = remember { MutableInteractionSource() }
  val hovered by source.collectIsHoveredAsState()
  val shape = RoundedCornerShape(5.dp)
  val tint by animateColorAsState(
      targetValue = when {
        open -> style.accent
        hovered -> style.text
        else -> style.secondaryText
      },
      animationSpec = tween(135),
      label = "Cockpit dock icon tint",
  )
  val background by animateColorAsState(
      targetValue = when {
        open -> style.surfaceStrong
        hovered -> style.surface
        else -> Color.Transparent
      },
      animationSpec = tween(135),
      label = "Cockpit dock button surface",
  )
  val iconLift by animateDpAsState(
      targetValue = if (hovered || open) (-2).dp else 0.dp,
      animationSpec = tween(135),
      label = "Cockpit dock icon lift",
  )
  val underline by animateDpAsState(
      targetValue = if (open) 24.dp else 0.dp,
      animationSpec = tween(160),
      label = "Cockpit dock active mark",
  )
  Box(
      modifier.fillMaxHeight().clip(shape).background(background).hoverable(source)
          .toggleable(value = open, interactionSource = source, indication = null, role = Role.Button) { onClick() },
      contentAlignment = Alignment.Center,
  ) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(action.icon, contentDescription = null, tint = tint, modifier = Modifier.offset(y = iconLift).size(21.dp))
      Text(stringResource(action.label), color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).width(underline).height(1.dp).background(tint))
  }
}

@Composable
internal fun CockpitDetails(
    appState: ViriViriAppState,
    onOpenCreator: () -> Unit,
    onReturnProfile: () -> Unit,
    onOpenComments: () -> Unit,
) {
  val actions by cockpitDockSelection.collectAsState()
  val environment by immersiveEnvironmentUi.collectAsState()
  if (environment.environment != ImmersiveEnvironment.COCKPIT || CockpitDockAction.DETAILS !in actions) return

  ImmersiveLeftPanel(
      appState = appState,
      onOpenCreator = onOpenCreator,
      onReturnProfile = onReturnProfile,
      onShowComments = onOpenComments,
  )
}

@Composable
internal fun CockpitPlaylist(appState: ViriViriAppState) {
  val actions by cockpitDockSelection.collectAsState()
  val environment by immersiveEnvironmentUi.collectAsState()
  if (environment.environment != ImmersiveEnvironment.COCKPIT || CockpitDockAction.PLAYLIST !in actions) return

  ImmersiveRightPanel(appState, native = true, includeComments = false)
}

@Composable
internal fun CockpitComments(appState: ViriViriAppState) {
  val actions by cockpitDockSelection.collectAsState()
  val environment by immersiveEnvironmentUi.collectAsState()
  if (environment.environment != ImmersiveEnvironment.COCKPIT || CockpitDockAction.COMMENTS !in actions) return

  val state by appState.state.collectAsState()
  val context by appState.videoContext.collectAsState()
  val controller = appState.engagement
  val supported = appState.supports(PlatformFeature.LEGACY_INTERACTIONS) && controller != null
  val identity = controller?.state?.collectAsState()?.value?.identity
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val selected = state.selected?.identity
  var retry by remember(selected, identity) { mutableStateOf(0) }
  LaunchedEffect(lifecycle, selected, identity, state.accountOpen, state.profileOpen, state.engagementOpen, retry) {
    if (!supported || selected == null || identity == null || state.accountOpen || state.profileOpen) return@LaunchedEffect
    lifecycle.withResumed {
      val current = appState.state.value
      if (!current.engagementOpen && !current.accountOpen && !current.profileOpen &&
          current.selected?.identity == selected &&
          immersiveEnvironmentUi.value.environment == ImmersiveEnvironment.COCKPIT &&
          CockpitDockAction.COMMENTS in cockpitDockSelection.value) {
        appState.openEngagement(identity, EngagementMode.COMMENTS)
      }
    }
  }
  when {
    !supported -> CockpitCommentStatus(stringResource(R.string.comments_unavailable))
    selected == null -> CockpitCommentStatus(stringResource(R.string.cockpit_comments_select_video))
    state.engagementOpen && identity != null && !state.accountOpen && !state.profileOpen -> EngagementScreen(appState, CinemaPalette.DARK, inline = true)
    context.identity != selected || context.loadingDetails ->
      CockpitCommentStatus(stringResource(R.string.cockpit_comments_loading))
    else -> CockpitCommentStatus(
        context.detailsError ?: stringResource(R.string.cockpit_comments_no_identity),
        { if (identity == null) appState.retryVideoContext() else retry++ },
    )
  }
}

@Composable
private fun CockpitCommentStatus(message: String, retry: (() -> Unit)? = null) {
  val style = DefaultWorkbenchPanelStyle
  WorkbenchPanelShell(style = style) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(stringResource(R.string.detail_comments), color = style.text, fontWeight = FontWeight.Medium)
      Text(message, color = style.secondaryText)
      retry?.let { TextButton(onClick = it) { Text(stringResource(R.string.retry)) } }
    }
  }
}

@Composable
internal fun CockpitConsoleControls(
    lightsOff: Boolean,
    onToggleLights: () -> Unit,
    onReset: () -> Unit,
) {
  var resetArmed by remember(lightsOff) { mutableStateOf(false) }
  LaunchedEffect(resetArmed) {
    if (resetArmed) {
      delay(2_500)
      resetArmed = false
    }
  }
  Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
    ConsoleTarget(
        label = stringResource(if (resetArmed) R.string.cockpit_confirm_reset else R.string.cockpit_reset_screen),
        tint = Color(0xFFFFB56F),
        marked = lightsOff || resetArmed,
        showLabel = resetArmed,
        modifier = Modifier.weight(1f),
        onClick = {
          if (resetArmed) {
            resetArmed = false
            onReset()
          } else resetArmed = true
        },
    )
    Spacer(Modifier.weight(.50f))
    ConsoleTarget(
        label = stringResource(if (lightsOff) R.string.scene_lights_on else R.string.scene_lights_off),
        tint = Color(0xFF78D6D1),
        marked = lightsOff,
        showLabel = false,
        modifier = Modifier.weight(1f),
        onClick = onToggleLights,
    )
  }
}

@Composable
private fun ConsoleTarget(
    label: String,
    tint: Color,
    marked: Boolean,
    showLabel: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
  val alpha by animateFloatAsState(if (marked) .72f else 0f, tween(180), label = "Console locator")
  val shape = RoundedCornerShape(9.dp)
  Box(modifier.fillMaxWidth().clip(shape)
      .background(tint.copy(alpha = alpha * .14f))
      .border(2.dp, tint.copy(alpha = alpha), shape)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
    if (showLabel) Text(label, color = tint)
  }
}
