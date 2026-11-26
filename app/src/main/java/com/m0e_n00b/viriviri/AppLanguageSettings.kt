package com.m0e_n00b.viriviri

import android.app.LocaleManager
import android.os.LocaleList
import androidx.annotation.StringRes
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AppLanguage(val tag: String, @StringRes val labelRes: Int) {
  SIMPLIFIED_CHINESE("zh-CN", R.string.settings_language_zh_cn),
  ENGLISH("en", R.string.settings_language_en);

  companion object {
    fun fromLocaleTags(tags: String): AppLanguage =
        if (Locale.forLanguageTag(tags.substringBefore(',')).language == Locale.ENGLISH.language) {
          ENGLISH
        } else SIMPLIFIED_CHINESE
  }
}

internal class AppLanguageSettings(
    private val readTags: () -> String,
    private val writeTags: (String) -> Unit,
) {
  constructor(manager: LocaleManager) : this(
      { manager.applicationLocales.toLanguageTags() },
      { manager.applicationLocales = LocaleList.forLanguageTags(it) },
  )

  private val mutableLanguage = MutableStateFlow(AppLanguage.SIMPLIFIED_CHINESE)
  val language = mutableLanguage.asStateFlow()

  init {
    syncFromSystem()
  }

  fun syncFromSystem() {
    val stored = readTags()
    apply(AppLanguage.fromLocaleTags(stored), stored)
  }

  fun select(language: AppLanguage) = apply(language, readTags())

  private fun apply(language: AppLanguage, stored: String) {
    // An empty system value means "follow device"; this app defaults to Simplified Chinese.
    if (stored != language.tag) writeTags(language.tag)
    mutableLanguage.value = language
  }
}
