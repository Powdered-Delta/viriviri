package com.m0e_n00b.viriviri

import android.app.Application

class ViriViriApplication : Application() {
  override fun onCreate() {
    super.onCreate()
    val services = BuiltInPlatforms.load(
        openConfiguration = { assets.open(PlatformConfigurationLoader.ASSET_PATH) },
        developmentBuild = BuildConfig.DEBUG,
    )
    appState = ViriViriAppState(applicationContext, services = services)
  }

  override fun onTerminate() {
    appState.inputController.close()
    super.onTerminate()
  }

  companion object {
    lateinit var appState: ViriViriAppState
      private set
  }
}
