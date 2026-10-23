package com.m0e_n00b.viriviri

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable

/** Spatial Compose panels have lifecycle ownership but no Activity back dispatcher. */
@Composable
internal fun HostBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
  if (LocalOnBackPressedDispatcherOwner.current != null) {
    BackHandler(enabled = enabled, onBack = onBack)
  }
  // Dispatcher-free panels use their visible, identity-guarded return button.
}
