package com.m0e_n00b.viriviri

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle

/** Semantic label and a non-focusable hover hint; keyboard focus stays in the editor. */
@Composable
internal fun PanelIconButton(icon: ImageVector, label: String, style: WorkbenchPanelStyle,
    enabled: Boolean = true, busy: Boolean = false, showTooltip: Boolean = true, onClick: () -> Unit) {
  PanelIconHint(label, style, enabled = showTooltip) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp).focusProperties { canFocus = false }.semantics {
      contentDescription = label
      if (busy) stateDescription = "正在提交"
    }) {
      if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = style.accent, strokeWidth = 2.dp)
      else Icon(icon, contentDescription = null, tint = if (enabled) style.text else style.secondaryText,
          modifier = Modifier.size(24.dp))
    }
  }
}

@Composable
internal fun PanelIconHint(
    label: String,
    style: WorkbenchPanelStyle,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val hovered by interaction.collectIsHoveredAsState()
  val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
  val position = remember(gap) {
    object : PopupPositionProvider {
      override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
          layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap - popupContentSize.height
        return IntOffset(x, if (below + popupContentSize.height <= windowSize.height) below else above.coerceAtLeast(0))
      }
    }
  }
  Box(if (enabled) Modifier.hoverable(interaction) else Modifier, contentAlignment = Alignment.Center) {
    content()
    if (enabled && hovered) Popup(popupPositionProvider = position,
        properties = PopupProperties(focusable = false, dismissOnBackPress = false, dismissOnClickOutside = false)) {
      Surface(color = style.surfaceStrong, shape = MaterialTheme.shapes.small, elevation = 4.dp) {
        Text(label, color = style.text, modifier = Modifier.padding(6.dp), style = MaterialTheme.typography.caption)
      }
    }
  }
}
