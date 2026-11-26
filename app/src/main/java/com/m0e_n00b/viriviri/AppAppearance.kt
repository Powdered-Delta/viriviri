package com.m0e_n00b.viriviri

import android.content.Context
import androidx.compose.ui.graphics.Color
import com.m0e_n00b.spatialworkbench.compose.DefaultWorkbenchTheme
import com.m0e_n00b.spatialworkbench.core.CinemaPalette
import com.m0e_n00b.spatialworkbench.core.RgbColor
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class AppearanceColors(val background: RgbColor, val main: RgbColor) {
  companion object {
    fun defaults(dark: Boolean) = if (dark) {
      AppearanceColors(RgbColor(37, 35, 34), RgbColor(242, 163, 91))
    } else AppearanceColors(RgbColor(202, 210, 204), RgbColor(119, 221, 119))
  }
}

internal class AppAppearance(context: Context, auditTheme: Boolean) {
  private val preferences = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
  private val stored = preferences.getString("schemes", null)?.let { encoded ->
    runCatching { AppearanceThemeLibrary.decode(encoded) }.getOrNull()
  }
  private val legacyLight = legacyColors(false)
  private val legacyDark = legacyColors(true)
  private val hasLegacy = preferences.contains("dark") || legacyLight != null || legacyDark != null
  private val initial = stored ?: if (hasLegacy) {
    AppearanceThemeLibrary.migrate(preferences.getBoolean("dark", true), legacyLight, legacyDark)
  } else AppearanceThemeLibrary(dark = !auditTheme)
  private val mutableLibrary = MutableStateFlow(initial)
  private val mutableTheme = MutableStateFlow(if (stored == null && !hasLegacy) resolveAppTheme(auditTheme) else tokens(initial))
  val library = mutableLibrary.asStateFlow()
  val theme = mutableTheme.asStateFlow()
  private val mutableClockVisible = MutableStateFlow(preferences.getBoolean("immersive-clock-visible", true))
  val clockVisible = mutableClockVisible.asStateFlow()
  private val mutableCockpitHelmetLinesVisible =
      MutableStateFlow(preferences.getBoolean("cockpit-helmet-lines-visible", true))
  val cockpitHelmetLinesVisible = mutableCockpitHelmetLinesVisible.asStateFlow()

  fun setCockpitHelmetLinesVisible(visible: Boolean) {
    preferences.edit().putBoolean("cockpit-helmet-lines-visible", visible).apply()
    mutableCockpitHelmetLinesVisible.value = visible
  }

  fun setClockVisible(visible: Boolean) {
    preferences.edit().putBoolean("immersive-clock-visible", visible).apply()
    mutableClockVisible.value = visible
  }

  fun setDark(dark: Boolean) = update(mutableLibrary.value.copy(dark = dark))

  fun select(scheme: AppearanceScheme) {
    val current = mutableLibrary.value
    if (scheme in current.schemes(scheme.dark)) update(current.select(scheme))
  }

  fun save(id: String?, name: String, dark: Boolean, colors: AppearanceColors) {
    val scheme = AppearanceScheme(id ?: "custom-" + UUID.randomUUID(), name.trim(), dark, colors)
    update(mutableLibrary.value.save(scheme))
  }

  private fun update(next: AppearanceThemeLibrary) {
    preferences.edit().putString("schemes", next.encode()).apply()
    mutableLibrary.value = next
    mutableTheme.value = tokens(next)
  }

  private fun tokens(library: AppearanceThemeLibrary) =
      resolveAppearanceTheme(library.dark, library.selected(library.dark).colors)

  private fun legacyColors(dark: Boolean): AppearanceColors? {
    val key = if (dark) "dark" else "light"
    val background = preferences.getString("$key-background", null)?.let(::parseAppearanceColor)
    val main = preferences.getString("$key-main", null)?.let(::parseAppearanceColor)
    if (background == null && main == null) return null
    val defaults = AppearanceColors.defaults(dark)
    return AppearanceColors(background ?: defaults.background, main ?: defaults.main)
  }
}

internal fun parseAppearanceColor(value: String): RgbColor? {
  val hex = value.trim().removePrefix("#")
  if (!hex.matches(Regex("[0-9a-fA-F]{6}"))) return null
  val rgb = hex.toInt(16)
  return RgbColor(rgb shr 16, (rgb shr 8) and 255, rgb and 255)
}

internal fun RgbColor.toHex(): String =
    "#" + listOf(red, green, blue).joinToString("") { it.toString(16).padStart(2, '0').uppercase() }

internal fun resolveAppearanceTheme(dark: Boolean, colors: AppearanceColors) = with(colors) {
  val black = RgbColor(0, 0, 0)
  val white = RgbColor(255, 255, 255)
  val backgroundText = if (background.contrastAgainst(white) >= background.contrastAgainst(black)) white else black
  val surface = background.mix(backgroundText, if (dark) 0.065 else 0.08)
      .takeIf { it.contrastAgainst(backgroundText) >= 4.5 } ?: background
  fun readable(color: RgbColor, contrast: Double): RgbColor =
      (0..10).asSequence().map { step -> color.mix(backgroundText, step / 10.0) }
          .firstOrNull { it.contrastAgainst(background) >= contrast && it.contrastAgainst(surface) >= contrast }
          ?: backgroundText
  val onMain = if (main.contrastAgainst(white) >= main.contrastAgainst(black)) white else black
  val secondary = surface.mix(backgroundText, 0.09)
      .takeIf { it.contrastAgainst(backgroundText) >= 4.5 } ?: surface
  val base = if (dark) CinemaPalette.DARK else CinemaPalette.LIGHT
  DefaultWorkbenchTheme.copy(
      dark = dark,
      palette = base.copy(
          background = background,
          surface = surface,
          normalText = backgroundText,
          secondaryText = readable(surface.mix(backgroundText, 0.62), 4.5),
          highlightText = readable(main, 4.5),
          primaryButton = main,
          primaryButtonLabel = onMain,
          secondaryButton = secondary,
          secondaryButtonLabel = backgroundText,
          border = readable(surface.mix(backgroundText, 0.24), 2.0),
          danger = readable(base.danger, 4.5),
      ),
      mediaAccent = main.mix(white, 0.44).let {
        val luminanceBound = (255 * (1 - DefaultWorkbenchTheme.transportOpacity)).roundToInt()
        val lightestScrim = RgbColor(luminanceBound, luminanceBound, luminanceBound)
        if (it.contrastAgainst(lightestScrim) >= 3.0) Color(it.red, it.green, it.blue) else Color.White
      },
  )
}

private fun RgbColor.mix(other: RgbColor, fraction: Double): RgbColor =
    RgbColor(
        (red + (other.red - red) * fraction).roundToInt(),
        (green + (other.green - green) * fraction).roundToInt(),
        (blue + (other.blue - blue) * fraction).roundToInt(),
    )
