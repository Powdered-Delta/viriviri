package com.m0e_n00b.viriviri

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Slider
import androidx.compose.material.SliderDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.CenterFocusWeak
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
    Box(
        modifier = Modifier.fillMaxWidth().height(48.dp).clip(shape)
            .background(style.surface.copy(alpha = opacity))
            .then(if (cockpit) Modifier.border(1.dp, Color(0xFF7BEDEB).copy(alpha = opacity * .48f), shape) else Modifier)
            .hoverable(interactionSource).onFocusChanged { focused = it.hasFocus }.focusGroup()
            .padding(horizontal = 8.dp),
    ) {
      IconButton(
          onClick = {
            page = null
            SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openHomeCanvas() }
          },
          modifier = Modifier.align(Alignment.CenterStart).width(90.dp).fillMaxHeight(),
      ) {
        Image(
            painter = painterResource(R.drawable.viriviri_wordmark),
            contentDescription = stringResource(R.string.nav_home),
            colorFilter = ColorFilter.tint(style.text),
            modifier = Modifier.width(76.dp).height(18.dp),
        )
      }
      NavigationDeviceStatus(clockVisible, Modifier.align(Alignment.Center))
      Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
        PanelIconButton(Icons.Default.Search, stringResource(R.string.nav_search), style, enabled = searchAvailable) {
          page = null
          SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openSearchCanvas() }
        }
        if (app.supports(PlatformFeature.LEGACY_ACCOUNT) && app.accountController != null) {
          AccountAvatarButton(app, style.text) {
            page = null
            SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openOwnProfileCanvas() }
          }
        } else {
          PanelIconButton(Icons.Default.Settings, stringResource(R.string.nav_settings), style) {
            page = null
            SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openSettingsCanvas() }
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
    }
    if (page != null) {
      Column(
          modifier = Modifier.fillMaxWidth().clip(shape).background(style.surfaceStrong)
              .border(1.dp, style.border, shape).padding(horizontal = 5.dp, vertical = 2.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        when (page) {
          NavigationMorePage.ACTIONS -> NavigationMoreActions(
              ui = environment,
              onScene = { page = NavigationMorePage.SCENE },
              onStage = if (cockpit) ({ page = NavigationMorePage.STAGE }) else null,
          )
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
private fun NavigationMoreActions(
    ui: ImmersiveEnvironmentUi,
    onScene: () -> Unit,
    onStage: (() -> Unit)?,
) {
  val theme = LocalWorkbenchTheme.current
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    NavigationAction(stringResource(R.string.nav_scene), onClick = onScene)
    NavigationToggle(ui.passthrough, Icons.Outlined.Visibility, stringResource(R.string.scene_passthrough)) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.toggleImmersivePassthrough() }
    }
    NavigationAction(stringResource(if (theme.dark) R.string.nav_switch_light else R.string.nav_switch_dark)) {
      ViriViriApplication.appearance.setDark(!theme.dark)
    }
    if (onStage != null) {
      NavigationAction(stringResource(R.string.cockpit_stage_settings), onClick = onStage)
      val appearance = ViriViriApplication.appearance
      val helmetLinesVisible by appearance.cockpitHelmetLinesVisible.collectAsState()
      NavigationToggle(helmetLinesVisible, Icons.Outlined.CenterFocusWeak, stringResource(R.string.cockpit_helmet_lines)) {
        appearance.setCockpitHelmetLinesVisible(!helmetLinesVisible)
      }
    }
  }
  NavigationBrightnessSlider(R.string.nav_scene_brightness, ui.brightness, 0f) { level ->
    SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.setImmersiveBrightness(level) }
  }
  NavigationBrightnessSlider(R.string.nav_video_brightness, ui.videoBrightness, MIN_IMMERSIVE_VIDEO_BRIGHTNESS) { level ->
    SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.setImmersiveVideoBrightness(level) }
  }
}

@Composable
private fun NavigationBrightnessSlider(labelId: Int, value: Float, minimum: Float, onValueChange: (Float) -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  val label = stringResource(labelId)
  Row(
      modifier = Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(label, color = style.text, fontSize = 13.sp, maxLines = 1)
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = minimum..1f,
        modifier = Modifier.weight(1f).semantics { contentDescription = label },
        colors = SliderDefaults.colors(thumbColor = style.accent, activeTrackColor = style.accent),
    )
    Text(
        stringResource(R.string.nav_percentage, (value * 100f).roundToInt()),
        color = style.text,
        fontSize = 13.sp,
        maxLines = 1,
        modifier = Modifier.width(48.dp),
        textAlign = TextAlign.End,
    )
  }
}

@Composable
private fun NavigationToggle(enabled: Boolean, icon: ImageVector, label: String, onToggle: () -> Unit) {
  val theme = LocalWorkbenchTheme.current
  val color = if (enabled) theme.onMainColor else theme.panel.text
  Row(
      modifier = Modifier.height(34.dp).clip(RoundedCornerShape(6.dp))
          .background(if (enabled) theme.mainColor else Color.Transparent)
          .toggleable(enabled, role = Role.Switch) { onToggle() }
          .padding(horizontal = 7.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
    Text(label, color = color, fontSize = 13.sp, maxLines = 1)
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
              ImmersiveEnvironment.MEDIA_ROOM -> R.string.scene_media_room
              ImmersiveEnvironment.COCKPIT -> R.string.scene_cockpit
            }),
            selected = ui.environment == environment,
            enabled = environment.isAvailable(ui.cockpitAvailable),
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
        NavigationChoice(stringResource(size.labelRes), selected = abs(ui.cockpitStageScale - size.scale) < .01f) {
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

private data class NavigationStatus(val localTime: String, val batteryPercent: Int?)

@Composable
private fun NavigationDeviceStatus(clockVisible: Boolean, modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val style = LocalWorkbenchTheme.current.panel
  fun readStatus(now: Long) = NavigationStatus(
      if (clockVisible) DateFormat.getTimeFormat(context).format(Date(now)) else "",
      currentHeadsetBatteryPercent(context),
  )
  val status by produceState(NavigationStatus("", null), context, clockVisible) {
    while (true) {
      val now = System.currentTimeMillis()
      value = readStatus(now)
      delay(60_000L - Math.floorMod(now, 60_000L))
    }
  }
  val battery = status.batteryPercent
  val batteryDescription = if (battery != null) stringResource(R.string.nav_headset_battery_percent, battery)
      else stringResource(R.string.nav_headset_battery_unavailable)
  Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    if (clockVisible) {
      Text(status.localTime, color = style.text, maxLines = 1, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = batteryDescription },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Outlined.BatteryStd, contentDescription = null, tint = style.secondaryText, modifier = Modifier.size(12.dp))
      Text(
          battery?.let { stringResource(R.string.nav_percentage, it) } ?: "—",
          color = style.secondaryText,
          maxLines = 1,
          fontSize = 11.sp,
      )
    }
  }
}

private fun currentHeadsetBatteryPercent(context: Context): Int? {
  // Reading the sticky status with a null receiver does not keep a receiver registered.
  val battery = runCatching {
    context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
  }.getOrNull() ?: return null
  val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
  val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
  return if (scale > 0 && level in 0..scale) (100f * level / scale).roundToInt() else null
}

class MRPanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    setThemedContent { GlobalNavigation() }
  }
}
