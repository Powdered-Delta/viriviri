package com.m0e_n00b.viriviri

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLanguageSettingsTest {
  @Test fun missingApplicationLanguageDefaultsToSimplifiedChinese() {
    var stored = ""
    val settings = AppLanguageSettings({ stored }, { stored = it })

    assertEquals(AppLanguage.SIMPLIFIED_CHINESE, settings.language.value)
    assertEquals("zh-CN", stored)
  }

  @Test fun selectedLanguageSurvivesRecreatingTheSettingsOwner() {
    var stored = ""
    fun launch() = AppLanguageSettings({ stored }, { stored = it })
    val settings = launch()

    settings.select(AppLanguage.ENGLISH)
    assertEquals("en", stored)
    assertEquals(AppLanguage.ENGLISH, settings.language.value)
    val restarted = launch()
    assertEquals(AppLanguage.ENGLISH, restarted.language.value)

    restarted.select(AppLanguage.SIMPLIFIED_CHINESE)
    assertEquals(AppLanguage.SIMPLIFIED_CHINESE, launch().language.value)
  }

  @Test fun externalChangesAreNormalizedAndUnsupportedLanguagesFallBack() {
    var stored = "zh-CN"
    val settings = AppLanguageSettings({ stored }, { stored = it })

    stored = "en-GB"
    settings.syncFromSystem()
    assertEquals(AppLanguage.ENGLISH, settings.language.value)
    assertEquals("en", stored)

    stored = "fr-FR,en"
    settings.syncFromSystem()
    assertEquals(AppLanguage.SIMPLIFIED_CHINESE, settings.language.value)
    assertEquals("zh-CN", stored)
  }
}
