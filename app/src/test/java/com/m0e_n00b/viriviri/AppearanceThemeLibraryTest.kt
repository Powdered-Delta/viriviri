package com.m0e_n00b.viriviri

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceThemeLibraryTest {
  @Test fun multipleCustomSchemesAndBothSelectionsSurviveReloadAndModeSwitch() {
    val light = custom("custom-light", dark = false)
    val otherLight = custom("custom-other-light", dark = false)
    val dark = custom("custom-dark", dark = true)
    val original = AppearanceThemeLibrary().save(light).save(otherLight).save(dark).select(light)

    val preferences = mapOf(APPEARANCE_SCHEMES_KEY to original.encode())
    val restored = checkNotNull(AppearanceThemeLibrary.readStored(preferences, defaultDark = true))
    assertEquals(original, restored)
    assertFalse(restored.dark)
    assertEquals(light, restored.selected(false))
    assertEquals(dark, restored.copy(dark = true).selected(true))
    assertTrue(otherLight in restored.schemes(false))
  }

  @Test fun reclassifyingOneSchemeUsesTheDefaultForTheVacatedMode() {
    val light = custom("custom-light", dark = false)
    val edited = light.copy(name = "深色新版", dark = true)
    val restored = AppearanceThemeLibrary.decode(AppearanceThemeLibrary().save(light).save(edited).encode())

    assertEquals(listOf(edited), restored.custom)
    assertTrue(restored.dark)
    assertEquals("light-default", restored.selected(false).id)
    assertEquals(edited, restored.selected(true))
  }

  @Test fun legacyLightAndDarkOverridesMigrateWithoutChangingTheCurrentMode() {
    val light = AppearanceColors.defaults(false)
    val dark = AppearanceColors.defaults(true)
    val restored = AppearanceThemeLibrary.decode(AppearanceThemeLibrary.migrate(false, light, dark).encode())

    assertFalse(restored.dark)
    assertEquals("custom-legacy-light", restored.selected(false).id)
    assertEquals(light, restored.selected(false).colors)
    assertEquals("custom-legacy-dark", restored.selected(true).id)
    assertEquals(dark, restored.selected(true).colors)
    assertEquals(3, appearancePresets.count { it.dark })
    assertEquals(4, appearancePresets.count { !it.dark })
  }

  @Test fun calmDefaultLightPaletteRetainsTheGreenAccentAndTheWarmPresetRemainsAvailable() {
    val default = AppearanceThemeLibrary().selected(false)
    assertEquals("#CAD2CC", default.colors.background.toHex())
    assertEquals("#77DD77", default.colors.main.toHex())
    assertEquals("#DECDAA", appearancePresets.first { it.id == "light-warm" }.colors.background.toHex())
  }

  @Test fun missingOrMalformedThemeStorageUsesTheCallerDefault() {
    assertNull(AppearanceThemeLibrary.readStored(emptyMap<String, Any>(), defaultDark = true))
    assertNull(AppearanceThemeLibrary.readStored(mapOf(APPEARANCE_SCHEMES_KEY to 1, "dark" to false), defaultDark = true))
    assertNull(AppearanceThemeLibrary.readStored(mapOf(APPEARANCE_SCHEMES_KEY to "{"), defaultDark = true))
  }

  @Test fun invalidModeAndStalePresetDoNotEraseTheOtherModeSelection() {
    val restored = AppearanceThemeLibrary.decode(
        """{"dark":"invalid","lightId":"dark-ocean","darkId":"dark-violet"}""",
        defaultDark = false,
    )

    assertFalse(restored.dark)
    assertEquals("light-default", restored.selected(false).id)
    assertEquals("dark-violet", restored.copy(dark = true).selected(true).id)
  }

  @Test fun invalidCustomSchemeDoesNotEraseValidCustomThemes() {
    val light = custom("custom-missing-mode", dark = false)
    val dark = custom("custom-night", dark = true).copy(name = "My night theme")
    val encoded = JSONObject(AppearanceThemeLibrary().save(light).save(dark).encode())
    encoded.getJSONArray("custom").getJSONObject(0).remove("dark")

    val restored = AppearanceThemeLibrary.decode(encoded.toString())
    assertEquals("light-default", restored.selected(false).id)
    assertEquals(dark, restored.selected(true))
  }

  @Test fun validLegacyFieldsSurviveOtherWrongTypedFields() {
    val stored = mapOf("dark" to "invalid", "light-main" to "#112233", "dark-background" to 1)
    val restored = checkNotNull(AppearanceThemeLibrary.readStored(stored, defaultDark = false))

    assertFalse(restored.dark)
    assertEquals("#112233", restored.selected(false).colors.main.toHex())
    assertEquals("dark-default", restored.selected(true).id)
  }

  private fun custom(id: String, dark: Boolean) = AppearanceScheme(id, id, dark, AppearanceColors.defaults(dark))
}
