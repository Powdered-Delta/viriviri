package com.m0e_n00b.viriviri

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

class PancakeActivity : ComponentActivity() {
  override fun onPause() {
    ViriViriApplication.appState.imageViewer.pauseHost(this)
    super.onPause()
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    setTheme(R.style.PanelAppThemeTransparent)
    setContent {
      MaterialTheme {
        PancakeScreen(ViriViriApplication.appState) {
          ViriViriApplication.appState.playerSession.beginOutputHandoff()
          startActivity(
              Intent(this, SpatialVideoSampleActivity::class.java).apply {
                action = Intent.ACTION_MAIN
                putExtra(SpatialVideoSampleActivity.EXTRA_REATTACH_IMMERSIVE_OUTPUT, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
              }
          )
          finish()
        }
      }
    }
  }
}

@Composable
private fun PancakeScreen(appState: ViriViriAppState, onReturnToImmersive: () -> Unit) {
  val state by appState.state.collectAsState()
  val viewer by appState.imageViewer.state.collectAsState()
  val context = androidx.compose.ui.platform.LocalContext.current
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val keyboardHeightLimit = minOf(348.dp, maxHeight * 0.5f)
    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF102025)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("ViriViri", style = MaterialTheme.typography.h5, color = Color.White)
        if (appState.supports(PlatformFeature.LEGACY_ACCOUNT) && appState.accountController != null) Button(onClick = appState::openOwnProfile) { Text("我的主页") }
        Button(onClick = onReturnToImmersive) { Text("Return to immersive") }
      }
      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        RecommendationContent(state, appState, showPlayer = true)
        if (viewer.source != null) {
          Box(Modifier.fillMaxSize().background(com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle.fromPalette(
              com.m0e_n00b.spatialworkbench.core.CinemaPalette.DARK).surfaceStrong.copy(alpha = 0.8f))
              .clickable(interactionSource = androidx.compose.runtime.remember { MutableInteractionSource() }, indication = null) {},
              contentAlignment = Alignment.Center) {
            ImageViewerPanel(appState.imageViewer, onShare = { intent ->
              try { context.startActivity(intent); true } catch (_: android.content.ActivityNotFoundException) { false }
              catch (_: SecurityException) { false }
            }, modifier = Modifier.fillMaxWidth(0.9f).fillMaxHeight(0.95f))
          }
        }
      }
      if (state.inputUi.visible) {
        Box(Modifier.fillMaxWidth().heightIn(max = keyboardHeightLimit).verticalScroll(rememberScrollState())) {
          AppInputConsole(appState.inputController)
        }
      }
    }
  }
}
