package com.m0e_n00b.viriviri

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.WorkbenchPanelStyle
import com.m0e_n00b.spatialworkbench.core.CinemaPalette

/** Left circle is the spatial grab target; reset stays outside its collider. */
@Composable
internal fun ImmersiveInputGrabBar(onReset: () -> Unit, captureInputAdmission: () -> (() -> Boolean)) {
  val style = WorkbenchPanelStyle.fromPalette(CinemaPalette.DARK)
  val admitted = captureInputAdmission()
  val circle = Modifier.size(64.dp).background(style.surface.copy(alpha = 0.45f), CircleShape)
  Row(
      Modifier.fillMaxSize().focusProperties { canFocus = false },
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // No Compose click handler: controller/hand grabbing owns the spatial root.
    Box(circle, contentAlignment = Alignment.Center) {
      Icon(Icons.Default.OpenWith, contentDescription = "拖动键盘", tint = style.secondaryText,
          modifier = Modifier.size(28.dp))
    }
    IconButton(
        onClick = { if (admitted()) onReset() },
        modifier = circle.focusProperties { canFocus = false },
    ) {
      Icon(Icons.Default.Refresh, contentDescription = "复位键盘", tint = style.text,
          modifier = Modifier.size(28.dp))
    }
  }
}
