package com.m0e_n00b.viriviri

import android.content.Context
import kotlinx.coroutines.CoroutineScope

/** Explicit Bilibili-only account/interaction composition, not a cross-platform account protocol. */
internal data class BilibiliLegacyCallbacks(
    val onSessionChanged: () -> Unit,
    val onLoginRequested: () -> Unit,
    val onAccepted: (EngagementIdentity, EngagementRelation, EngagementRelation) -> Unit,
)

internal class BilibiliLegacyServices(
    val account: BilibiliAccountController,
    val follows: FollowController,
    val engagement: EngagementController,
) {
  fun creatorIdentity(uid: Long): CreatorIdentity? =
      uid.takeIf { it > 0 }?.let { CreatorIdentity("bilibili", it.toString()) }

  fun creatorUid(identity: CreatorIdentity): Long? =
      identity.takeIf { it.platformId == "bilibili" }?.creatorId?.toLongOrNull()?.takeIf { it > 0 }
}

/** A selected platform and its optional legacy add-on. No lazy UI access can create an add-on. */
internal class PlatformAppServices(
    val platform: VideoPlatform,
    private val legacyServicesFactory: ((Context, CoroutineScope, BilibiliLegacyCallbacks) -> BilibiliLegacyServices)? = null,
) {
  fun createLegacyServices(
      context: Context,
      scope: CoroutineScope,
      callbacks: BilibiliLegacyCallbacks,
  ): BilibiliLegacyServices? = createLegacyAddon(platform.descriptor, legacyServicesFactory?.let { factory ->
    { factory(context, scope, callbacks) }
  })

  companion object {
    /** Called only by the selected Bilibili registry factory; the closure runs after AppState is ready. */
    fun bilibili(provider: BilibiliPlaybackProvider): PlatformAppServices =
        PlatformAppServices(BilibiliVideoPlatform(provider)) { context, scope, callbacks ->
          val account = BilibiliAccountController(context, callbacks.onSessionChanged)
          provider.sessionCookieHeader = account::cookieHeader
          BilibiliLegacyServices(
              account,
              FollowController(scope, account::engagementSession),
              EngagementController(scope, account::engagementSession, callbacks.onLoginRequested,
                  onAccepted = callbacks.onAccepted),
          )
        }
  }
}

/** Pure admission used by the real composition path; denying an add-on never invokes its factory. */
internal fun <T> createLegacyAddon(descriptor: PlatformDescriptor, factory: (() -> T)?): T? {
  if (descriptor.id != BILIBILI_PLATFORM_ID || descriptor.unavailableReason != null ||
      !descriptor.capabilities.legacyAccount) return null
  return factory?.invoke()
}
