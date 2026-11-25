package com.m0e_n00b.viriviri

import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.meta.spatial.toolkit.SpatialActivityManager
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class NavigationMorePage { ACTIONS, SCENE, STAGE }

@Composable
internal fun GlobalNavigation() {
  val theme = LocalWorkbenchTheme.current
  val style = theme.panel
  val app = ViriViriApplication.appState
  val environment by immersiveEnvironmentUi.collectAsState()
  val clockVisible by ViriViriApplication.appearance.clockVisible.collectAsState()
  val cockpit = environment.environment == ImmersiveEnvironment.COCKPIT
  val virtual = environment.environment != ImmersiveEnvironment.PASSTHROUGH
  var page by remember(environment.environment) { mutableStateOf<NavigationMorePage?>(null) }
  val shape = RoundedCornerShape(theme.controlRadius)
  val searchAvailable = app.supports(PlatformFeature.SEARCH)
  val rayTargets by cockpitRayTargets.collectAsState()
  val interactionSource = remember { MutableInteractionSource() }
  val hovered by interactionSource.collectIsHoveredAsState()
  var focused by remember { mutableStateOf(false) }
  val revealed = hovered || focused || R.id.mr_panel in rayTargets || page != null
  val opacity by animateFloatAsState(
      if (!cockpit || revealed) 1f else if (theme.dark) .56f else .77f,
      tween(170),
      label = "Cockpit header glass",
  )
  Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 2.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Row(
        modifier = Modifier.clip(shape)
            .background(style.surface.copy(alpha = opacity))
            .then(if (cockpit) Modifier.border(1.dp, Color(0xFF7BEDEB).copy(alpha = opacity * .48f), shape) else Modifier)
            .hoverable(interactionSource).onFocusChanged { focused = it.hasFocus }.focusGroup()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      PanelIconButton(Icons.Default.Search, stringResource(R.string.nav_search), style, enabled = searchAvailable) {
        page = null
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openSearchCanvas() }
      }
      if (app.supports(PlatformFeature.LEGACY_ACCOUNT) && app.accountController != null) {
        AccountAvatarButton(app, style.text) {
          page = null
          SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openOwnProfileCanvas() }
        }
      }
      PanelIconButton(Icons.Default.MoreHoriz, stringResource(R.string.nav_more), style) {
        page = if (page == null) NavigationMorePage.ACTIONS else null
      }
      PanelIconButton(Icons.Default.DesktopWindows, stringResource(R.string.open_2d), style) {
        page = null
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.launchPanelModeInHome() }
      }
    }
    if (page != null) {
      Column(
          modifier = Modifier.fillMaxWidth().clip(shape).background(style.surfaceStrong)
              .border(1.dp, style.border, shape).padding(horizontal = 5.dp, vertical = 2.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        when (page) {
          NavigationMorePage.ACTIONS -> Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.CenterVertically,
          ) {
            NavigationAction(stringResource(R.string.nav_home)) {
              page = null
              SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openHomeCanvas() }
            }
            NavigationAction(stringResource(R.string.nav_scene)) { page = NavigationMorePage.SCENE }
            if (virtual) {
              NavigationAction(stringResource(if (environment.lightsOff) R.string.scene_lights_on else R.string.scene_lights_off)) {
                SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.toggleImmersiveLights() }
              }
            }
            NavigationAction(stringResource(if (theme.dark) R.string.nav_switch_light else R.string.nav_switch_dark)) {
              ViriViriApplication.appearance.setDark(!theme.dark)
            }
            if (cockpit) {
              NavigationAction(stringResource(R.string.cockpit_stage_settings)) { page = NavigationMorePage.STAGE }
            }
            if (clockVisible) NavigationClock()
          }
          NavigationMorePage.SCENE -> EnvironmentSelector(
              ui = environment,
              onBack = { page = NavigationMorePage.ACTIONS },
              onSelect = { target ->
                page = null
                SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> {
                  it.selectImmersiveEnvironment(target)
                }
              },
          )
          NavigationMorePage.STAGE -> CockpitStageMenu(environment) { page = NavigationMorePage.ACTIONS }
          null -> Unit
        }
      }
    }
  }
}

@Composable
private fun EnvironmentSelector(
    ui: ImmersiveEnvironmentUi,
    onBack: () -> Unit,
    onSelect: (ImmersiveEnvironment) -> Unit,
) {
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    NavigationAction(stringResource(R.string.nav_back), onClick = onBack)
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      ImmersiveEnvironment.entries.forEach { environment ->
        NavigationChoice(
            label = stringResource(when (environment) {
              ImmersiveEnvironment.PASSTHROUGH -> R.string.scene_passthrough
              ImmersiveEnvironment.MEDIA_ROOM -> R.string.scene_media_room
              ImmersiveEnvironment.COCKPIT -> R.string.scene_cockpit
            }),
            selected = ui.environment == environment,
            enabled = environment != ImmersiveEnvironment.COCKPIT || ui.cockpitAvailable,
        ) { onSelect(environment) }
      }
    }
  }
}

@Composable
private fun CockpitStageMenu(ui: ImmersiveEnvironmentUi, onBack: () -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    NavigationAction(stringResource(R.string.nav_back), onClick = onBack)
    Text(
        stringResource(R.string.cockpit_stage_size, (ui.cockpitStageScale * 100f).roundToInt()),
        color = style.secondaryText,
        fontSize = 13.sp,
    )
    Row(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      PlaybackCanvasSize.entries.forEach { size ->
        NavigationChoice(size.label, selected = abs(ui.cockpitStageScale - size.scale) < .01f) {
          SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.setCockpitStageSize(size) }
        }
      }
    }
  }
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val radius = ui.cockpitStageCurvature.radiusOrNull()
    val curvatureLabel = if (radius == null) stringResource(R.string.cockpit_stage_flat)
        else stringResource(R.string.cockpit_stage_radius, radius)
    Text(curvatureLabel, color = style.secondaryText, fontSize = 13.sp)
    NavigationAction(stringResource(R.string.cockpit_stage_curve_less), enabled = radius != null) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.adjustCockpitCurvature(-.45f) }
    }
    NavigationAction(stringResource(R.string.cockpit_stage_curve_more),
        enabled = radius == null || radius > CockpitStageLimits.MIN_CURVATURE_RADIUS) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.adjustCockpitCurvature(.45f) }
    }
    NavigationAction(stringResource(R.string.cockpit_stage_make_flat), enabled = radius != null) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.resetCockpitStageCurvature() }
    }
    NavigationAction(stringResource(R.string.cockpit_reset_screen)) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.resetCockpitStage() }
    }
  }
}

@Composable
private fun NavigationAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  Row(
      modifier = Modifier.height(34.dp)
          .clip(RoundedCornerShape(6.dp))
          .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
          .padding(horizontal = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, maxLines = 1, fontSize = 13.sp, color = if (enabled) style.text else style.secondaryText)
  }
}

@Composable
private fun NavigationChoice(label: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  Row(
      modifier = Modifier.height(34.dp).clip(RoundedCornerShape(6.dp))
          .background(if (selected) style.background else style.surfaceStrong)
          .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
          .padding(horizontal = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, maxLines = 1, fontSize = 13.sp, color = when {
      selected -> style.accent
      enabled -> style.text
      else -> style.secondaryText.copy(alpha = .58f)
    })
  }
}

@Composable
private fun NavigationClock() {
  val context = LocalContext.current
  fun readTime(now: Long) = DateFormat.getTimeFormat(context).format(Date(now))
  val time by produceState(readTime(System.currentTimeMillis()), context) {
    while (true) {
      val now = System.currentTimeMillis()
      value = readTime(now)
      delay(60_000L - Math.floorMod(now, 60_000L))
    }
  }
  Text(time, color = LocalWorkbenchTheme.current.panel.secondaryText, maxLines = 1, fontSize = 12.sp)
}

class MRPanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    setThemedContent { GlobalNavigation() }
  }
}
