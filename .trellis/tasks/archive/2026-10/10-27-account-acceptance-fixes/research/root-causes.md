# Evidence and correction boundaries (2026-10-27 Asia/Shanghai)

Read-only Quest2 crash buffer: 01:39:43 through01:40:36 UserProfileScreen.kt164;
01:41:21 EngagementScreen.kt107. Both throw IllegalStateException:
No OnBackPressedDispatcherOwner was provided via LocalOnBackPressedDispatcherOwner.
No device interaction or real account write was performed by the agent this turn.

Meta official v0.13.2 PanelViewLifecycleOwner implements LifecycleOwner,
ViewModelStoreOwner and SavedStateRegistryOwner, not a Back dispatcher owner:
https://developers.meta.com/horizon/reference/spatial-sdk/v0.13.2/com_meta_spatial_compose_panelviewlifecycleowner
Retrieved via metavr docs search. Corrected by optional HostBackHandler; explicit
page return and all existing leases remain intact. No fake owner, player or scene.

Static login findings: shouldOverrideUrlLoading rejected every CAPTCHA navigation
and non-Bilibili web subframe; Android API documents callbacks may be for subframes.
https://developer.android.com/reference/android/webkit/WebViewClient
Original fullpage bootstrap matches retained PiliPlus helper, so bootstrap drift
alone is not a proven root cause. Use documented v3 gt bootstrap + initGeetest,
onReady/verify, explicit error/reload and keyed AndroidView replacements:
https://docs.geetest.com/captcha/deploy/client/web/
https://docs.geetest.com/captcha/apirefer/api/web
No TLS bypass, fake verification, App protocol rewrite or account POST executed.

Web password issue is owner-reported. EditorInfo secure WEB_PASSWORD -> PASSWORD
compatibility correction preserves DOM masking and no suggestions/learning:
https://developer.android.com/reference/android/text/InputType#TYPE_TEXT_VARIATION_WEB_PASSWORD
This is a targeted compatibility hypothesis, still awaiting headset confirmation.

Official web flow previously only imported cookies on manual Verify; no automatic
native completion existed. Stable session observation now triggers existing /nav
once per changed token within four minutes, while resumed; old webAttemptId cannot
finish a new attempt. Failed/expired automatic check stays on web flow; manual
Verify remains available. Session cookie is never printed or persisted in UI.

Top navigation duplicated Person and AccountCircle with near-identical meaning.
Only own-profile entry remains in both hosts; management is inside own profile.
Existing account and UP reads work per owner; no claim other untested flows pass.
