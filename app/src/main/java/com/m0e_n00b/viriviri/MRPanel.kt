package com.m0e_n00b.viriviri

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.meta.spatial.toolkit.SpatialActivityManager

// UX: Workbench roots are opaque; consistent transparency is applied by SpatialPanelVisibilityController.
private val navigationStyle = com.m0e_n00b.spatialworkbench.compose.DefaultWorkbenchPanelStyle

@Composable
fun GlobalNavigation(isMrModeDefault: Boolean) {
  val appState = ViriViriApplication.appState
  val (isMrMode, setMrMode) = remember { mutableStateOf(isMrModeDefault) }

  Column(
      modifier =
          Modifier.fillMaxSize()
              .clip(androidx.compose.material.MaterialTheme.shapes.medium)
              .background(navigationStyle.surface)
              .padding(horizontal = 8.dp, vertical = 3.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    // UX: this is the Demo's GlobalNavigation role, not a route-specific button strip.
    Row(
        modifier = Modifier.fillMaxWidth().weight(1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Button(
          onClick = {
            SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openHomeCanvas() }
          },
          colors = ButtonDefaults.buttonColors(backgroundColor = Color.Transparent, contentColor = navigationStyle.text),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
      ) {
        Image(
            painter = painterResource(R.drawable.viriviri_wordmark),
            contentDescription = stringResource(R.string.nav_brand),
            modifier = Modifier.size(width = 70.dp, height = 15.dp),
        )
      }
      Spacer(Modifier.weight(1f))
      if (appState.supports(PlatformFeature.SEARCH)) {
        PanelIconButton(Icons.Default.Search, stringResource(R.string.nav_search), navigationStyle) {
          SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openSearchCanvas() }
        }
      }
      if (appState.supports(PlatformFeature.LEGACY_ACCOUNT) && appState.accountController != null) {
        PanelIconHint("我的主页", navigationStyle) {
          AccountAvatarButton(appState, navigationStyle.text) {
            SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openOwnProfileCanvas() }
          }
        }
      }
      PanelIconButton(Icons.Default.DesktopWindows, stringResource(R.string.open_2d), navigationStyle) {
        SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.launchPanelModeInHome() }
      }
      val sceneLabel = if (isMrMode) "切换到虚拟场景" else "切换到混合现实"
      PanelIconHint(sceneLabel, navigationStyle) {
        Switch(checked = isMrMode, modifier = Modifier.semantics { contentDescription = sceneLabel },
            onCheckedChange = { enabled ->
              setMrMode(enabled)
              SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.setMrMode(enabled) }
            })
      }
    }

    // Route navigation belongs to the center workspace header, so this panel remains global-only.
  }
}

class MRPanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    setContent { GlobalNavigation(intent.getStringExtra("isMrMode").toBoolean()) }
  }
}
