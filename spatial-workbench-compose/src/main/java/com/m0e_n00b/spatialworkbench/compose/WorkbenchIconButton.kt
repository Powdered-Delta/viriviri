package com.m0e_n00b.spatialworkbench.compose

import android.view.WindowManager
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

/** Shared icon-only action for 2D and Spatial Compose panels. */
@Composable
fun WorkbenchIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: WorkbenchPanelStyle = DefaultWorkbenchPanelStyle,
    enabled: Boolean = true,
    busy: Boolean = false,
    selected: Boolean = false,
    size: Dp = 48.dp,
    tint: Color = if (selected) style.accent else style.text,
    focusable: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
  val source = interactionSource ?: remember { MutableInteractionSource() }
  val focused by source.collectIsFocusedAsState()
  WorkbenchIconHint(label, enabled = enabled, focused = focusable && focused) {
    IconButton(
        onClick = onClick, enabled = enabled, interactionSource = source,
        modifier = modifier.size(size).focusProperties { canFocus = focusable }.semantics {
          contentDescription = label
          if (busy) stateDescription = "正在提交"
        },
    ) {
      if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = style.accent, strokeWidth = 2.dp)
      else Icon(icon, contentDescription = null, tint = if (enabled) tint else style.secondaryText,
          modifier = Modifier.size(24.dp))
    }
  }
}

/** Also wraps icon-shaped controls that render custom content, such as avatars and switches. */
@Composable
fun WorkbenchIconHint(
    label: String,
    enabled: Boolean = true,
    focused: Boolean = false,
    content: @Composable () -> Unit,
) {
  val source = remember { MutableInteractionSource() }
  val hovered by source.collectIsHoveredAsState()
  val requested = enabled && (hovered || focused)
  var visible by remember { mutableStateOf(false) }
  LaunchedEffect(requested) {
    visible = false
    if (requested) {
      delay(350)
      visible = true
    }
  }
  val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
  val position = remember(gap) {
    object : PopupPositionProvider {
      override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
          layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, maxX)
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        val left = anchorBounds.left - gap - popupContentSize.width
        val right = anchorBounds.right + gap
        val y = (anchorBounds.center.y - popupContentSize.height / 2).coerceIn(0, maxY)
        return when {
          below <= maxY -> IntOffset(x, below)
          above >= 0 -> IntOffset(x, above)
          right <= maxX -> IntOffset(right, y)
          left >= 0 -> IntOffset(left, y)
          else -> IntOffset(x, windowSize.height + gap)
        }
      }
    }
  }
  Box(if (enabled) Modifier.hoverable(source) else Modifier) {
    content()
    if (requested && visible) {
      val style = DefaultWorkbenchPanelStyle
      Popup(popupPositionProvider = position, properties = PopupProperties(
          flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
          dismissOnBackPress = false, dismissOnClickOutside = false,
      )) {
        Surface(color = style.surfaceStrong, shape = MaterialTheme.shapes.small, elevation = 4.dp) {
          Text(label, color = style.text, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              style = MaterialTheme.typography.caption)
        }
      }
    }
  }
}
