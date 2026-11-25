package com.m0e_n00b.viriviri

import androidx.compose.ui.graphics.compositeOver
import com.m0e_n00b.spatialworkbench.core.RgbColor
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppThemeTest {
  @Test fun applicationHostsUseTheThemeSelectedByTheBuild() {
    val expectedMainColor = if (BuildConfig.DEBUG && BuildConfig.THEME_AUDIT_ENABLED) Color(111, 38, 134) else Color(242, 163, 91)
    assertEquals(expectedMainColor, ViriViriApplication.uiTheme.mainColor)
  }

  @Test fun transportLabelsAndActiveTrackRemainLegibleOverWhiteVideo() {
    for (tokens in listOf(
        resolveAppTheme(false), resolveAppTheme(true),
        resolveAppearanceTheme(false, AppearanceColors.defaults(false)),
        resolveAppearanceTheme(true, AppearanceColors(RgbColor(0, 0, 0), RgbColor(0, 0, 0))),
    )) {
      val scrim = tokens.transportScrim.compositeOver(Color.White).toRgb()
      assertTrue(tokens.mediaForeground.toRgb().contrastAgainst(scrim) >= 4.5)
      assertTrue(tokens.activeTrack.toRgb().contrastAgainst(scrim) >= 3.0)
    }
  }

  @Test fun customPalettePreservesInputsAndDerivesReadableForegrounds() {
    assertEquals(RgbColor(119, 221, 119), parseAppearanceColor("#77dd77"))
    assertEquals("#77DD77", AppearanceColors.defaults(false).main.toHex())
    assertNull(parseAppearanceColor("#77GG77"))
    assertNull(parseAppearanceColor("777"))
    val backgrounds = listOf(RgbColor(0, 0, 0), RgbColor(255, 255, 255), RgbColor(118, 118, 118))
    for (background in backgrounds) {
      val colors = AppearanceColors(background, RgbColor(118, 118, 118))
      val palette = resolveAppearanceTheme(false, colors).palette
      assertEquals(colors.background, palette.background)
      assertEquals(colors.main, palette.primaryButton)
      assertTrue(palette.primaryButtonLabel.contrastAgainst(palette.primaryButton) >= 4.5)
      for (surface in listOf(palette.background, palette.surface)) {
        assertTrue(palette.normalText.contrastAgainst(surface) >= 4.5)
        assertTrue(palette.secondaryText.contrastAgainst(surface) >= 4.5)
        assertTrue(palette.highlightText.contrastAgainst(surface) >= 4.5)
      }
    }
  }

  private fun Color.toRgb() =
      RgbColor((red * 255).roundToInt(), (green * 255).roundToInt(), (blue * 255).roundToInt())

  @Test fun lightAccentUsesBlackLabelsAndVideoButtonsShareAThemeNeutralScrim() {
    val night = resolveAppearanceTheme(true, AppearanceColors.defaults(true))
    val light = resolveAppearanceTheme(false, AppearanceColors.defaults(false))

    assertEquals(Color(119, 221, 119), light.panel.accent)
    assertEquals(Color.Black, light.panel.accentContent)
    assertEquals(Color.Black, light.panel.text)
    assertTrue(light.palette.primaryButtonLabel.contrastAgainst(light.palette.primaryButton) >= 4.5)
    assertNotEquals(light.panel.accent, light.panel.highlightText)
    assertEquals(night.mediaButtonScrim, light.mediaButtonScrim)
  }

  @Test fun defaultAndAuditThemeUseTheSameSemanticRoles() {
    val normal = resolveAppTheme(false)
    val audit = resolveAppTheme(true)

    assertEquals(Color(242, 163, 91), normal.mainColor)
    assertEquals(Color(111, 38, 134), audit.mainColor)
    assertEquals(audit.mainColor, audit.panel.accent)
    assertEquals(audit.mediaAccent, audit.activeTrack)
    assertNotEquals(normal.activeTrack, audit.activeTrack)
    assertEquals(audit.onMainColor, audit.panel.accentContent)
    assertEquals(22.dp, audit.panel.horizontalPadding)
    assertEquals(16.dp, audit.cardRadius)
    assertEquals(24.dp, audit.dialogRadius)
    assertNotEquals(normal.panel.background, audit.panel.background)
    assertNotEquals(audit.panel.surface, audit.panel.background)
    assertNotEquals(normal.transportScrim, audit.transportScrim)
  }
}
