package com.m0e_n00b.viriviri

import com.m0e_n00b.spatialworkbench.core.RgbColor
import org.json.JSONArray
import org.json.JSONObject

internal data class AppearanceScheme(
    val id: String,
    val name: String,
    val dark: Boolean,
    val colors: AppearanceColors,
)

internal val appearancePresets = listOf(
    AppearanceScheme("light-default", "灰绿薄雾", false, AppearanceColors.defaults(false)),
    AppearanceScheme("light-warm", "米黄草绿", false, AppearanceColors(RgbColor(222, 205, 170), RgbColor(119, 221, 119))),
    AppearanceScheme("light-sky", "晨雾蓝", false, AppearanceColors(RgbColor(221, 232, 243), RgbColor(36, 98, 171))),
    AppearanceScheme("light-rose", "杏粉莓红", false, AppearanceColors(RgbColor(247, 225, 215), RgbColor(153, 54, 93))),
    AppearanceScheme("dark-default", "炭灰琥珀", true, AppearanceColors.defaults(true)),
    AppearanceScheme("dark-ocean", "深海青", true, AppearanceColors(RgbColor(20, 37, 46), RgbColor(93, 212, 224))),
    AppearanceScheme("dark-violet", "暮色紫", true, AppearanceColors(RgbColor(33, 27, 48), RgbColor(188, 151, 244))),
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
    fun decode(value: String): AppearanceThemeLibrary {
      val json = JSONObject(value)
      val custom = json.optJSONArray("custom") ?: JSONArray()
      val schemes = (0 until custom.length()).mapNotNull(custom::optJSONObject).mapNotNull { item ->
        val id = item.optString("id")
        val name = item.optString("name").trim()
        val background = parseAppearanceColor(item.optString("background"))
        val main = parseAppearanceColor(item.optString("main"))
        if (!id.startsWith("custom-") || name.isBlank() || background == null || main == null) null
        else AppearanceScheme(id, name, item.optBoolean("dark"), AppearanceColors(background, main))
      }.distinctBy { it.id }
      return AppearanceThemeLibrary(json.optBoolean("dark", true), json.optString("lightId"), json.optString("darkId"), schemes)
    }

    fun migrate(dark: Boolean, light: AppearanceColors?, night: AppearanceColors?): AppearanceThemeLibrary {
      var library = AppearanceThemeLibrary()
      light?.let { library = library.save(AppearanceScheme("custom-legacy-light", "原浅色自定义", false, it)) }
      night?.let { library = library.save(AppearanceScheme("custom-legacy-dark", "原深色自定义", true, it)) }
      return library.copy(dark = dark)
    }
  }
}
