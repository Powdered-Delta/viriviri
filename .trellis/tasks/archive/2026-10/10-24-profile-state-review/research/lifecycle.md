# Lifecycle verification (2026-10-24 Asia/Shanghai)

Read-only docs verification: npx -y metavr docs fetch reference/spatial-sdk/v0.13.2/com_meta_spatial_compose_panelviewlifecycleowner.md and docs search PanelViewLifecycleOwner RESUMED lifecycle panels.
Official source: https://developers.meta.com/horizon/reference/spatial-sdk/v0.13.2/com_meta_spatial_compose_panelviewlifecycleowner
The owner implements LifecycleOwner and exposes onResume/onPause/onStop; ComposeFeature owns it.

Pinned local SDK 0.13.2 bytecode inspected with JDK17 javap (no execution): ComposeFeature.onResume forwards to PanelViewLifecycleOwner.onResume (Lifecycle.Event.ON_RESUME), onPauseActivity forwards ON_PAUSE and onStopActivity forwards ON_STOP. This supports gating profile view callbacks on the panel/Activity lifecycle RESUMED state. Existing cached androidx.lifecycle:lifecycle-runtime-compose-android 2.8.6 provides Compose lifecycle owner integration. No SDK or dependency upgrade required.

No device operation, automated test or account/network interaction write performed. SDK docs/bytecode establish API lifecycle wiring only; actual dual-host interaction remains manual pending.