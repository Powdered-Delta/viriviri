package com.m0e_n00b.spatialworkbench.compose

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Shapes
import androidx.compose.material.Typography
import androidx.compose.material.darkColors
import androidx.compose.material.lightColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.m0e_n00b.spatialworkbench.core.CinemaColorRole
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

data class WorkbenchThemeTokens(
    val palette: CinemaPalette = CinemaPalette.DARK,
    val dark: Boolean = true,
    val pageInset: Dp = 16.dp,
    val pageSpacing: Dp = 8.dp,
    val cardInset: Dp = 8.dp,
    val cardDetailSpacing: Dp = 4.dp,
    val badgeInset: Dp = 4.dp,
    val cardSpacing: Dp = 12.dp,
    val fieldInset: Dp = 12.dp,
    val dialogElevation: Dp = 8.dp,
    val dialogInset: Dp = 20.dp,
    val controlRadius: Dp = 6.dp,
    val cardRadius: Dp = 8.dp,
    val dialogRadius: Dp = 12.dp,
    val transportInset: Dp = 6.dp,
    val transportRadius: Dp = 16.dp,
    val titleSize: TextUnit = 18.sp,
    val captionSize: TextUnit = 12.sp,
    val transportLabelSize: TextUnit = 10.sp,
    val onDanger: Color = Color.White,
    val mediaAccent: Color = Color(0xFF82AAFF),
    val mediaForeground: Color = Color.White,
    val mediaBackground: Color = Color.Black,
    val transportOpacity: Float = 0.68f,
    val upperControlsOpacity: Float = 0.70f,
    val timelineOpacity: Float = 0.80f,
    val subtitleOpacity: Float = 0.75f,
    val mediaBadgeOpacity: Float = 0.88f,
    val mediaButtonOpacity: Float = 0.72f,
    val overlayOpacity: Float = 0.72f,
    val focusedOpacity: Float = 0.22f,
    val disabledOpacity: Float = 0.45f,
    val grabHandleOpacity: Float = 0.45f,
    val messageHorizontalInset: Dp = 12.dp,
    val messageVerticalInset: Dp = 8.dp,
    val tooltipGap: Dp = 8.dp,
    val tooltipHorizontalInset: Dp = 8.dp,
    val tooltipVerticalInset: Dp = 4.dp,
    val tooltipElevation: Dp = 4.dp,
    val dividerOpacity: Float = 0.58f,
) {
  val mainColor = palette.composeColor(CinemaColorRole.PRIMARY_BUTTON)
  val onMainColor = palette.composeColor(CinemaColorRole.PRIMARY_BUTTON_LABEL)
  val highlight = palette.composeColor(CinemaColorRole.HIGHLIGHT_TEXT)
  val danger = palette.composeColor(CinemaColorRole.DANGER)
  val panel = WorkbenchPanelStyle.fromPalette(palette).copy(horizontalPadding = pageInset)

  fun panelFor(explicitPalette: CinemaPalette): WorkbenchPanelStyle =
      if (explicitPalette == palette) panel
      else WorkbenchPanelStyle.fromPalette(explicitPalette).copy(horizontalPadding = pageInset)
  val menuSurface = panel.surface.copy(alpha = palette.surfaceOpacity)
  val overlayScrim = mediaBackground.copy(alpha = overlayOpacity)
  val upperControlsScrim = mediaBackground.copy(alpha = upperControlsOpacity)
  val timelineScrim = mediaBackground.copy(alpha = timelineOpacity)
  val mediaButtonScrim = mediaBackground.copy(alpha = mediaButtonOpacity)
  val transportScrim = mediaBackground.copy(alpha = transportOpacity)
  val subtitleScrim = mediaBackground.copy(alpha = subtitleOpacity)
  val mediaBadgeSurface = mediaBackground.copy(alpha = mediaBadgeOpacity)

  val activeTrack = mediaAccent
  val inactiveTrack = mediaForeground.copy(alpha = disabledOpacity)
}

val DefaultWorkbenchTheme = WorkbenchThemeTokens()
val LocalWorkbenchTheme = staticCompositionLocalOf { DefaultWorkbenchTheme }
internal val LocalWorkbenchTooltipProperties = staticCompositionLocalOf {
  PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)
}

@Composable
fun WorkbenchTheme(
    tokens: WorkbenchThemeTokens,
    tooltipProperties: PopupProperties = LocalWorkbenchTooltipProperties.current,
    content: @Composable () -> Unit,
) {
  val panel = tokens.panel
  val colors = (if (tokens.dark) darkColors() else lightColors()).copy(
      primary = tokens.mainColor, primaryVariant = tokens.mainColor, onPrimary = tokens.onMainColor,
      secondary = tokens.highlight, secondaryVariant = tokens.highlight, onSecondary = panel.background,
      background = panel.background, onBackground = panel.text,
      surface = panel.surface, onSurface = panel.text, error = tokens.danger, onError = tokens.onDanger,
  )
  val typography = Typography()
  CompositionLocalProvider(
      LocalWorkbenchTheme provides tokens,
      LocalWorkbenchTooltipProperties provides tooltipProperties,
  ) {
    MaterialTheme(
        colors = colors,
        shapes = Shapes(
            small = RoundedCornerShape(tokens.controlRadius),
            medium = RoundedCornerShape(tokens.cardRadius),
            large = RoundedCornerShape(tokens.dialogRadius),
        ),
        typography = typography.copy(
            h6 = typography.h6.copy(fontSize = tokens.titleSize, fontWeight = FontWeight.Bold),
            caption = typography.caption.copy(fontSize = tokens.captionSize),
        ),
        content = content,
    )
  }
}
