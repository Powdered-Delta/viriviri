package com.m0e_n00b.viriviri

import android.app.Application

class ViriViriApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    val services = BuiltInPlatforms.load(
        openConfiguration = { assets.open(PlatformConfigurationLoader.ASSET_PATH) },
        developmentBuild = BuildConfig.DEBUG,
    )
    appearance = AppAppearance(applicationContext, BuildConfig.DEBUG && BuildConfig.THEME_AUDIT_ENABLED)
    appState = ViriViriAppState(applicationContext, services = services)
    playbackLifecycle = AppPlaybackLifecycle(appState)
  }

  override fun onTerminate() {
    appState.shutdownPlayback()
    super.onTerminate()
  }

  companion object {
    internal lateinit var playbackLifecycle: AppPlaybackLifecycle
      private set

    internal lateinit var appearance: AppAppearance
      private set

    internal val uiTheme
      get() = if (::appearance.isInitialized) appearance.theme.value
      else resolveAppTheme(BuildConfig.DEBUG && BuildConfig.THEME_AUDIT_ENABLED)

    lateinit var appState: ViriViriAppState
      private set
  }
}
