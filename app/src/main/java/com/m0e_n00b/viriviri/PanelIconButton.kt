package com.m0e_n00b.viriviri

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle

@Composable
internal fun PanelIconButton(icon: ImageVector, label: String, style: WorkbenchPanelStyle,
    enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
  WorkbenchIconButton(icon, label, onClick, style = style, enabled = enabled, busy = busy, focusable = false)
}
