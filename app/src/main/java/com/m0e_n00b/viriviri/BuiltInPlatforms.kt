package com.m0e_n00b.viriviri

import java.io.InputStream

/** Application composition root. Configuration can select only these compiled, lazy factories. */
internal object BuiltInPlatforms {
  fun load(
      openConfiguration: () -> InputStream,
      developmentBuild: Boolean,
      bilibiliFactory: () -> PlatformAppServices = {
        PlatformAppServices.bilibili(BilibiliPlaybackProvider())
      },
      fakeFactory: () -> PlatformAppServices = { PlatformAppServices(FakeVideoPlatform()) },
  ): PlatformAppServices {
    val factories = buildMap {
      put("bilibili", bilibiliFactory)
      // Shipping configuration remains bilibili even in debug. Fake requires an explicit packaged
      // selection AND a development build. No preferences/remote JSON/runtime switching is read.
      if (developmentBuild) put("fake", fakeFactory)
    }
    val registry = PlatformRegistry(factories, platformId = { it.platform.descriptor.id }) { reason ->
      PlatformAppServices(UnavailableVideoPlatform(reason))
    }
    return registry.select(PlatformConfigurationLoader.load(openConfiguration))
  }
}
