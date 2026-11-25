package com.m0e_n00b.viriviri

import androidx.compose.runtime.collectAsState
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.m0e_n00b.spatialworkbench.compose.DefaultWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchThemeTokens
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.core.RgbColor

internal fun resolveAppTheme(auditTheme: Boolean): WorkbenchThemeTokens =
    if (auditTheme) {
      DefaultWorkbenchTheme.copy(
          palette = CinemaPalette.LIGHT.copy(
              background = RgbColor(231, 240, 228),
              surface = RgbColor(255, 250, 237),
              primaryButton = RgbColor(111, 38, 134),
              highlightText = RgbColor(40, 96, 52),
          ),
          dark = false,
          pageInset = 22.dp,
          pageSpacing = 10.dp,
          cardInset = 12.dp,
          controlRadius = 10.dp,
          cardRadius = 16.dp,
          dialogRadius = 24.dp,
          transportRadius = 24.dp,
          titleSize = 20.sp,
          transportLabelSize = 11.sp,
          transportOpacity = 0.76f,
          mediaAccent = Color(0xFFE2ADEE),
      )
    } else resolveAppearanceTheme(dark = true, AppearanceColors.defaults(dark = true))

private val tooltipProperties = PopupProperties(
    flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
    dismissOnBackPress = false,
    dismissOnClickOutside = false,
)

internal fun ComponentActivity.setThemedContent(content: @Composable () -> Unit) {
  setContent {
    val theme = ViriViriApplication.appearance.theme.collectAsState().value
    WorkbenchTheme(theme, tooltipProperties, content)
  }
}

internal fun ComposeView.setThemedContent(content: @Composable () -> Unit) {
  setContent {
    val theme = ViriViriApplication.appearance.theme.collectAsState().value
    WorkbenchTheme(theme, tooltipProperties, content)
  }
}
