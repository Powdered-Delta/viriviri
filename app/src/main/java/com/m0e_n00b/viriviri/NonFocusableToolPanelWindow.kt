package com.m0e_n00b.viriviri

import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import com.meta.spatial.core.Entity
import com.meta.spatial.runtime.PanelSceneObject

/** Window policy for one pointer-operated tool panel; never use on an editable panel. */
internal class NonFocusableToolPanelWindow {
  private var panel: PanelSceneObject? = null

  /** Install in the view factory so SDK-created replacement roots receive the same policy. */
  fun observeRoot(view: View) {
    view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
      override fun onViewAttachedToWindow(view: View) {
        // SDK assigns its new Presentation after show()/attachment returns. One main-queue
        // callback observes that assignment; this is not a frame loop or timed retry.
        view.post { applyToCurrentWindow(view) }
      }

      override fun onViewDetachedFromWindow(view: View) = Unit
    })
    if (view.isAttachedToWindow) view.post { applyToCurrentWindow(view) }
  }

  /** The SDK's public post-creation callback supplies the actual Presentation owner. */
  fun bind(view: ComposeView, panel: PanelSceneObject, @Suppress("UNUSED_PARAMETER") entity: Entity) {
    this.panel = panel
    applyToCurrentWindow(view)
  }

  private fun applyToCurrentWindow(view: View) {
    if (!view.isAttachedToWindow) return
    val window = panel?.display?.presentation?.window ?: return
    // A delayed callback from an old root must not mutate the replacement window.
    if (window.decorView !== view.rootView) return
    val flag = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
    if (window.attributes.flags and flag != 0) return
    window.addFlags(flag)
    if (BuildConfig.DEBUG) {
      Log.i("AppInputHandoff", "tool window nonfocusable display=${view.display?.displayId} flags=${window.attributes.flags}")
    }
  }
}
