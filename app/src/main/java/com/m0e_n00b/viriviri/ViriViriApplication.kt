package com.m0e_n00b.viriviri

import android.app.Application
import android.app.LocaleManager
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow

class ViriViriApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    languageSettings = AppLanguageSettings(checkNotNull(getSystemService(LocaleManager::class.java)))
    val services = BuiltInPlatforms.load(
        openConfiguration = { assets.open(PlatformConfigurationLoader.ASSET_PATH) },
        developmentBuild = BuildConfig.DEBUG,
    )
    appearance = AppAppearance(applicationContext, BuildConfig.DEBUG && BuildConfig.THEME_AUDIT_ENABLED)
    appState = ViriViriAppState(applicationContext, services = services)
    playbackLifecycle = AppPlaybackLifecycle(appState)
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    languageSettings.syncFromSystem()
  }

  override fun onTerminate() {
    appState.shutdownPlayback()
    super.onTerminate()
  }

  companion object {
    internal lateinit var playbackLifecycle: AppPlaybackLifecycle
      private set

    internal val wristQuickControlAccess = MutableStateFlow(WristQuickControlAccess())

    internal lateinit var appearance: AppAppearance
      private set

    internal lateinit var languageSettings: AppLanguageSettings
      private set

    internal val uiTheme
      get() = if (::appearance.isInitialized) appearance.theme.value
      else resolveAppTheme(BuildConfig.DEBUG && BuildConfig.THEME_AUDIT_ENABLED)

    lateinit var appState: ViriViriAppState
      private set
  }
}
