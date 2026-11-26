package com.m0e_n00b.viriviri

import androidx.annotation.StringRes
import com.m0e_n00b.spatialworkbench.core.RgbColor
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal const val APPEARANCE_SCHEMES_KEY = "schemes"

internal data class AppearanceScheme(
    val id: String,
    val name: String,
    val dark: Boolean,
    val colors: AppearanceColors,
    @StringRes val nameRes: Int? = null,
)

private fun preset(id: String, @StringRes nameRes: Int, dark: Boolean, colors: AppearanceColors) =
    AppearanceScheme(id, "", dark, colors, nameRes)

internal val appearancePresets = listOf(
    preset("light-default", R.string.settings_theme_light_default, false, AppearanceColors.defaults(false)),
    preset("light-warm", R.string.settings_theme_light_warm, false, AppearanceColors(RgbColor(222, 205, 170), RgbColor(119, 221, 119))),
    preset("light-sky", R.string.settings_theme_light_sky, false, AppearanceColors(RgbColor(221, 232, 243), RgbColor(36, 98, 171))),
    preset("light-rose", R.string.settings_theme_light_rose, false, AppearanceColors(RgbColor(247, 225, 215), RgbColor(153, 54, 93))),
    preset("dark-default", R.string.settings_theme_dark_default, true, AppearanceColors.defaults(true)),
    preset("dark-ocean", R.string.settings_theme_dark_ocean, true, AppearanceColors(RgbColor(20, 37, 46), RgbColor(93, 212, 224))),
    preset("dark-violet", R.string.settings_theme_dark_violet, true, AppearanceColors(RgbColor(33, 27, 48), RgbColor(188, 151, 244))),
)

internal data class AppearanceThemeLibrary(
    val dark: Boolean = true,
    private val lightId: String = "light-default",
    private val darkId: String = "dark-default",
    val custom: List<AppearanceScheme> = emptyList(),
) {
  fun schemes(dark: Boolean) = (appearancePresets + custom).filter { it.dark == dark }

  fun selected(dark: Boolean): AppearanceScheme {
    val id = if (dark) darkId else lightId
    return schemes(dark).firstOrNull { it.id == id } ?: appearancePresets.first { it.dark == dark }
  }

  fun select(scheme: AppearanceScheme) = if (scheme.dark) {
    copy(dark = true, darkId = scheme.id)
  } else copy(dark = false, lightId = scheme.id)

  fun save(scheme: AppearanceScheme): AppearanceThemeLibrary {
    require(scheme.id.startsWith("custom-") && scheme.name.isNotBlank())
    val updated = if (custom.any { it.id == scheme.id }) {
      custom.map { if (it.id == scheme.id) scheme else it }
    } else custom + scheme
    return copy(
        custom = updated,
        lightId = if (scheme.dark && lightId == scheme.id) "light-default" else lightId,
        darkId = if (!scheme.dark && darkId == scheme.id) "dark-default" else darkId,
    ).select(scheme)
  }

  fun encode(): String = JSONObject()
      .put("dark", dark)
      .put("lightId", selected(false).id)
      .put("darkId", selected(true).id)
      .put("custom", JSONArray().apply {
        custom.forEach { scheme ->
          put(JSONObject().put("id", scheme.id).put("name", scheme.name).put("dark", scheme.dark)
              .put("background", scheme.colors.background.toHex()).put("main", scheme.colors.main.toHex()))
        }
      }).toString()

  companion object {
    fun readStored(preferences: Map<String, *>, defaultDark: Boolean): AppearanceThemeLibrary? {
      if (APPEARANCE_SCHEMES_KEY in preferences) {
        val encoded = preferences[APPEARANCE_SCHEMES_KEY] as? String ?: return null
        return try {
          decode(encoded, defaultDark)
        } catch (_: JSONException) {
          null
        }
      }
      val dark = preferences["dark"] as? Boolean
      val light = legacyColors(preferences, dark = false)
      val night = legacyColors(preferences, dark = true)
      return if (dark == null && light == null && night == null) null
      else migrate(dark ?: defaultDark, light, night)
    }

    fun decode(value: String, defaultDark: Boolean = true): AppearanceThemeLibrary {
      val json = JSONObject(value)
      val custom = json.optJSONArray("custom") ?: JSONArray()
      val schemes = (0 until custom.length()).mapNotNull(custom::optJSONObject).mapNotNull { item ->
        val id = item.opt("id") as? String ?: return@mapNotNull null
        val name = (item.opt("name") as? String)?.trim() ?: return@mapNotNull null
        val dark = item.opt("dark") as? Boolean ?: return@mapNotNull null
        val background = parseAppearanceColor(item.optString("background"))
        val main = parseAppearanceColor(item.optString("main"))
        if (!id.startsWith("custom-") || name.isBlank() || background == null || main == null) null
        else AppearanceScheme(id, name, dark, AppearanceColors(background, main))
      }.distinctBy { it.id }
      return AppearanceThemeLibrary(
          dark = json.opt("dark") as? Boolean ?: defaultDark,
          lightId = json.opt("lightId") as? String ?: "light-default",
          darkId = json.opt("darkId") as? String ?: "dark-default",
          custom = schemes,
      )
    }

    private fun legacyColors(preferences: Map<String, *>, dark: Boolean): AppearanceColors? {
      val key = if (dark) "dark" else "light"
      val background = (preferences["$key-background"] as? String)?.let(::parseAppearanceColor)
      val main = (preferences["$key-main"] as? String)?.let(::parseAppearanceColor)
      if (background == null && main == null) return null
      val defaults = AppearanceColors.defaults(dark)
      return AppearanceColors(background ?: defaults.background, main ?: defaults.main)
    }

    fun migrate(dark: Boolean, light: AppearanceColors?, night: AppearanceColors?): AppearanceThemeLibrary {
      var library = AppearanceThemeLibrary()
      light?.let { library = library.save(AppearanceScheme("custom-legacy-light", "原浅色自定义", false, it)) }
      night?.let { library = library.save(AppearanceScheme("custom-legacy-dark", "原深色自定义", true, it)) }
      return library.copy(dark = dark)
    }
  }
}
