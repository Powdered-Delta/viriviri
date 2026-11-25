/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 *
 * This source code is licensed under the MIT license found in the
 * LICENSE file in the root directory of this source tree.
 */

package com.m0e_n00b.viriviri

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MoviePanel : ComponentActivity() {
  override fun onCreate(savedInstanceBundle: Bundle?) {
    super.onCreate(savedInstanceBundle)
    // UX: the original angled left panel owns Detail and its comment drawer.
    // The host passes its state explicitly; the panel itself must not reach for the singleton.
    setThemedContent {
      val environment by immersiveEnvironmentUi.collectAsState()
      if (environment.environment == ImmersiveEnvironment.COCKPIT) return@setThemedContent

      ImmersivePanelFrame {
        ImmersiveLeftPanel(appState = ViriViriApplication.appState,
            onOpenEngagement = { identity, mode ->
              com.meta.spatial.toolkit.SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> {
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) && !isFinishing && !isDestroyed)
                  it.openEngagementCanvas(identity, mode)
              }
            }, onOpenCreator = {
              com.meta.spatial.toolkit.SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openCreatorProfileCanvas() }
            }, onReturnProfile = {
              com.meta.spatial.toolkit.SpatialActivityManager.executeOnVrActivity<SpatialVideoSampleActivity> { it.openProfileReturnCanvas() }
            })
      }
    }
  }
}
