package com.m0e_n00b.viriviri

import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import java.util.Date
import kotlinx.coroutines.delay
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.ColorFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Switch
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Search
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
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchIconHint
import com.meta.spatial.toolkit.SpatialActivityManager

@Composable
fun GlobalNavigation(isMrModeDefault: Boolean) {
  val theme = LocalWorkbenchTheme.current
  val navigationStyle = theme.panel
  val appState = ViriViriApplication.appState
  val clockVisible by ViriViriApplication.appearance.clockVisible.collectAsState()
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
          elevation = null,
          colors = ButtonDefaults.buttonColors(backgroundColor = Color.Transparent, contentColor = navigationStyle.text),
          contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
      ) {
        Image(
            painter = painterResource(R.drawable.viriviri_wordmark),
            contentDescription = stringResource(R.string.nav_brand),
            colorFilter = ColorFilter.tint(navigationStyle.text),
            modifier = Modifier.size(width = 70.dp, height = 15.dp),
        )
      }
      Spacer(Modifier.weight(1f))
      if (clockVisible) NavigationClock()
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
      PanelIconButton(
          if (theme.dark) Icons.Default.LightMode else Icons.Default.DarkMode,
          if (theme.dark) "切换浅色主题" else "切换深色主题",
          navigationStyle,
      ) {
        ViriViriApplication.appearance.setDark(!theme.dark)
      }
      val sceneLabel = if (isMrMode) "切换到虚拟场景" else "切换到混合现实"
      WorkbenchIconHint(sceneLabel) {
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
  val theme = LocalWorkbenchTheme.current
  Text(time, color = theme.panel.text, maxLines = 1, modifier = Modifier.padding(end = theme.pageSpacing))
}

class MRPanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    setThemedContent { GlobalNavigation(intent.getStringExtra("isMrMode").toBoolean()) }
  }
}
