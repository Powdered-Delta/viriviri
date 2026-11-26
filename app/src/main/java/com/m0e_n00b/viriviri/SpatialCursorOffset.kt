package com.m0e_n00b.viriviri

import com.meta.spatial.runtime.HitInfo
import com.meta.spatial.toolkit.Panel

/** Draw offsets for the native hit. The underlying ray and input target stay with ISDK. */
internal object SpatialCursorOffset {
  private const val KEYBOARD_OFFSET_METERS = 0.003f

  @JvmStatic
  fun forHit(defaultOffset: Float, hit: HitInfo): Float {
    val entity = hit.entity ?: return defaultOffset
    val registrationId = entity.tryGetComponent<Panel>()?.panelRegistrationId
    return if (registrationId == R.id.input_method_panel) KEYBOARD_OFFSET_METERS else defaultOffset
  }
}
