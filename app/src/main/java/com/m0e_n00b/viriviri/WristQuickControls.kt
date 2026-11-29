package com.m0e_n00b.viriviri

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.m0e_n00b.spatialworkbench.compose.LocalWorkbenchTheme
import com.m0e_n00b.spatialworkbench.compose.WorkbenchIconButton

internal enum class WristQuickAction {
  LIGHTS, DANMAKU, RESET_STAGE;

  fun isAvailable(passthrough: Boolean, supportsDanmaku: Boolean): Boolean = when (this) {
    LIGHTS -> !passthrough
    DANMAKU -> supportsDanmaku
    RESET_STAGE -> true
  }
}

@Composable
internal fun WristQuickControls(
    access: WristQuickControlAccess,
    environment: ImmersiveEnvironmentUi,
    danmakuVisible: Boolean,
    supportsDanmaku: Boolean,
    onUnlock: (Long, Long) -> Unit,
    onLock: (Long) -> Unit,
    onAction: (WristQuickAction, Long) -> Unit,
) {
  if (access.inputSourceId == null) return
  val style = LocalWorkbenchTheme.current.panel
  Surface(
      modifier = Modifier.fillMaxSize().padding(4.dp),
      shape = MaterialTheme.shapes.small,
      color = style.surfaceStrong,
  ) {
    // Recreate press recognizers even if Compose only sees the final state after hide/show.
    key(access.epoch) {
      if (!access.unlocked) {
        WristUnlockControl { heldMs -> onUnlock(access.epoch, heldMs) }
      } else {
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
          WristQuickAction.entries.forEach { action ->
            val (icon, label, selected) = when (action) {
              WristQuickAction.LIGHTS -> if (environment.lightsOff) {
                Triple(Icons.Outlined.DarkMode, R.string.scene_lights_on, false)
              } else {
                Triple(Icons.Outlined.LightMode, R.string.scene_lights_off, true)
              }
              WristQuickAction.DANMAKU -> if (danmakuVisible) {
                Triple(ImageVector.vectorResource(R.drawable.ic_danmaku), R.string.danmaku_turn_off, true)
              } else {
                Triple(ImageVector.vectorResource(R.drawable.ic_danmaku_off), R.string.danmaku_turn_on, false)
              }
              WristQuickAction.RESET_STAGE -> Triple(Icons.Outlined.RestartAlt, R.string.cockpit_reset_screen, false)
            }
            WorkbenchIconButton(
                icon = icon,
                label = stringResource(label),
                selected = selected,
                enabled = action.isAvailable(environment.passthrough, supportsDanmaku),
                size = 64.dp,
                onClick = { onAction(action, access.epoch) },
            )
          }
          WorkbenchIconButton(
              icon = Icons.Outlined.LockOpen,
              label = stringResource(R.string.wrist_lock),
              size = 64.dp,
              onClick = { onLock(access.epoch) },
          )
        }
      }
    }
  }
}

@Composable
private fun WristUnlockControl(onRelease: (Long) -> Unit) {
  val style = LocalWorkbenchTheme.current.panel
  val label = stringResource(R.string.wrist_hold_to_unlock)
  val latestRelease by rememberUpdatedState(onRelease)
  var pressed by remember { mutableStateOf(false) }
  val progress = remember { Animatable(0f) }
  LaunchedEffect(pressed) {
    progress.snapTo(0f)
    if (pressed) progress.animateTo(1f, tween(WRIST_UNLOCK_HOLD_MS, easing = LinearEasing))
  }
  Box(
      modifier = Modifier.fillMaxSize()
          .semantics(mergeDescendants = true) {
            role = Role.Button
            contentDescription = label
            onLongClick(label) {
              latestRelease(WRIST_UNLOCK_HOLD_MS.toLong())
              true
            }
          }
          .pointerInput(Unit) {
            awaitEachGesture {
              val down = awaitFirstDown()
              down.consume()
              pressed = true
              try {
                val up = waitForUpOrCancellation()
                if (up != null && up.id == down.id) {
                  up.consume()
                  latestRelease(up.uptimeMillis - down.uptimeMillis)
                }
              } finally {
                pressed = false
              }
            }
          },
      contentAlignment = Alignment.Center,
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = style.text)
        if (pressed) CircularProgressIndicator(
            progress = progress.value,
            modifier = Modifier.size(38.dp),
            color = style.accent,
            strokeWidth = 2.dp,
        )
      }
      Text(label, color = style.text, style = MaterialTheme.typography.button)
    }
  }
}
