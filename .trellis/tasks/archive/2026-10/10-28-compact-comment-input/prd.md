# Compact comments and input readout

## Acceptance target
Comments use back/refresh icons, start with a collapsed one-line composer, expand on input/reply, preserve drafts on collapse, and reuse the existing input console with a read-only text/caret/composition preview. Favorite folder save/close icons appear in the upper-right with existing submission guards. Both hosts share the same UI.

## Added acceptance target (user steering)
When a main-list root has multiple nested reply previews, display each retained
preview independently in source order (current bound two), never only the second.
Trace parsing -> controller -> shared rendering; do not loosen identity checks or
invent missing content. Assumption after optional clarification wait: first whole row missing in main list.
Fix scoped to read-only nested root omission + bounded valid unique selection and keyed
rendering. Explicit conflicts/full rows remain strict. Public anonymous sample GET returned
-352; stopped, no bypass. Exact reported payload not available, so manual reproduction is
required before claiming the reported symptom resolved.

## Boundaries
No new panel, scene objects, route, player/Surface, keyboard pose/height/drag changes, or account protocol changes. Comments do not own video interaction controls. Password/login fields never opt into preview. No automated tests added/run, no devices or real account requests. Preserve branch independence; no merge/push.

## Ownership
EngagementScreen owns local collapsed presentation per identity/window/host. EngagementController owns draft/reply target and admission. AppInputField owns the only editable TextFieldValue/InputConnection. AppInputController owns a transient bounded opt-in preview, separate from global InputUiState; hide/release/system handoff clear it. AppInputConsole renders this projection in the existing CinemaInputConsole header. Existing panel registration, parent/depth/hit testing and video ownership remain unchanged.

## Verification
Static review: draft/caret/IME composition, route/account/window/host revocation, no Enter submission, original favorite guards. git diff --check before build/commit. Windows scripts/build-windows-debug.ps1 -SkipTests. Final-HEAD APK/hash/build log and Chinese manual acceptance checklist in account-engagement artifact folder. Build success and device acceptance recorded separately.

## Status
Implementation and static review complete. Windows -SkipTests candidate build PASSED after preview/readout changes (1m5s). Final-HEAD rebuild/archive follows Trellis bookkeeping. Device acceptance PENDING; reported preview symptom requires same-comment manual confirmation. No tests/devices/live account writes.
