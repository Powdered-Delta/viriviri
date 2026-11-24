package com.m0e_n00b.viriviri

import com.meta.spatial.runtime.HitInfo
import com.meta.spatial.toolkit.Panel

/** Supplies the cursor's visual offset for the hit already resolved by the SDK. */
internal object KeyboardCursorOffset {
  private const val KEYBOARD_OFFSET_METERS = 0.003f

  @JvmStatic
  fun forHit(defaultOffset: Float, hit: HitInfo): Float {
    val registrationId = hit.entity?.tryGetComponent<Panel>()?.panelRegistrationId
    return if (registrationId == R.id.input_method_panel) KEYBOARD_OFFSET_METERS else defaultOffset
  }
}
