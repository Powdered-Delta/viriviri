package com.m0e_n00b.viriviri

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.m0e_n00b.spatialworkbench.compose.DefaultWorkbenchPanelStyle
import com.meta.spatial.toolkit.SpatialActivityManager

private val navigationStyle = DefaultWorkbenchPanelStyle

@Composable
internal fun GlobalNavigation() {
  val appState = ViriViriApplication.appState
  val environment by immersiveEnvironmentUi.collectAsState()
  val cockpit = environment.environment == ImmersiveEnvironment.COCKPIT
  val shape = RoundedCornerShape(8.dp)
  Row(
      modifier = Modifier.fillMaxSize().clip(shape).background(navigationStyle.surface)
          .then(if (cockpit) Modifier.border(1.dp, navigationStyle.border, shape) else Modifier)
          .padding(horizontal = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Button(
        onClick = {
          SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openHomeCanvas() }
        },
        colors = ButtonDefaults.buttonColors(backgroundColor = Color.Transparent, contentColor = navigationStyle.text),
        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp),
        elevation = null,
    ) {
      Image(
          painter = painterResource(R.drawable.viriviri_wordmark),
          contentDescription = stringResource(R.string.nav_brand),
          modifier = Modifier.size(width = 63.dp, height = 15.dp),
      )
    }
    Spacer(Modifier.weight(1f))
    if (appState.supports(PlatformFeature.SEARCH)) {
      PanelIconButton(Icons.Default.Search, stringResource(R.string.nav_search), navigationStyle) {
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openSearchCanvas() }
      }
    }
    if (appState.supports(PlatformFeature.LEGACY_ACCOUNT) && appState.accountController != null) {
      AccountAvatarButton(appState, navigationStyle.text) {
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openOwnProfileCanvas() }
      }
    }
    PanelIconButton(Icons.Default.DesktopWindows, stringResource(R.string.open_2d), navigationStyle) {
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.launchPanelModeInHome() }
    }
    EnvironmentSelector(environment) { target ->
      SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.selectImmersiveEnvironment(target) }
    }
    if (environment.environment != ImmersiveEnvironment.PASSTHROUGH) {
      val lightsOff = environment.lightsOff
      PanelIconButton(
          if (lightsOff) Icons.Outlined.Lightbulb else Icons.Filled.Lightbulb,
          stringResource(if (lightsOff) R.string.scene_lights_on else R.string.scene_lights_off),
          navigationStyle,
      ) {
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.toggleImmersiveLights() }
      }
    }
    if (cockpit) {
      PanelIconButton(Icons.Outlined.RestartAlt, stringResource(R.string.cockpit_reset_screen), navigationStyle) {
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.resetCockpitStage() }
      }
    }
  }
}

@Composable
private fun EnvironmentSelector(ui: ImmersiveEnvironmentUi, onSelect: (ImmersiveEnvironment) -> Unit) {
  val shape = RoundedCornerShape(7.dp)
  Row(
      modifier = Modifier.selectableGroup().background(navigationStyle.background, shape).padding(3.dp),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    ImmersiveEnvironment.entries.forEach { environment ->
      val selected = ui.environment == environment
      val enabled = environment != ImmersiveEnvironment.COCKPIT || ui.cockpitAvailable
      Text(
          text = stringResource(when (environment) {
            ImmersiveEnvironment.PASSTHROUGH -> R.string.scene_passthrough
            ImmersiveEnvironment.MEDIA_ROOM -> R.string.scene_media_room
            ImmersiveEnvironment.COCKPIT -> R.string.scene_cockpit
          }),
          modifier = Modifier.clip(shape)
              .background(if (selected) navigationStyle.surfaceStrong else Color.Transparent)
              .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
                onSelect(environment)
              }
              .padding(horizontal = 7.dp, vertical = 11.dp)
              .heightIn(min = 16.dp),
          color = when {
            selected -> navigationStyle.accent
            enabled -> navigationStyle.text
            else -> navigationStyle.secondaryText.copy(alpha = 0.58f)
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          fontSize = 13.sp,
      )
    }
  }
}

class MRPanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    setContent { GlobalNavigation() }
  }
}
