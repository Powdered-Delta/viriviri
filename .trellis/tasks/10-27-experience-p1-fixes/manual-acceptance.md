# P1 manual acceptance — accepted by user, 2026-10-27

Build success is recorded separately. The agent performed no device work or account mutations. Perform in both 2D and immersive hosts where applicable. Use accounts/videos chosen by the user; irreversible coin submissions require deliberate user confirmation.

## UX-007
History: user rejected 2f1a487f. Latest: user explicitly accepted UX-007/003/005 after the corrected 7251ff89 candidate. Individual checklist rows below retain the original plan, not agent-performed device checks.
- [ ] During playback, repeatedly summon/dismiss workbench: left/right/top visible and clickable above the stage; center/transport/input behave normally.
- [ ] With known available danmaku data, verify text while workbench is closed/open; dim applies below text; no invisible hit target blocks controls.
- [ ] Repeat flat/curved, stage drag/scale and head movement. No intermittent sorting or missing rails after cold entry.
- [ ] 2D -> immersive -> 2D -> immersive retains playback and danmaku identity/clock; no new player/source reload induced by workbench.

## UX-003
- [ ] Icon targets and selected/unselected/busy states are readable in both hosts. Like toggles immediately without a form route; cancellation is equally direct.
- [ ] Coin opens locally, shows actual donated count and permitted 1/2 amount; confirmation sends only selected amount, no accompanying like; cap and repeated quick taps prevent duplicates.
- [ ] Favorites open locally with actual membership; change multiple folders, save, reopen and verify; no changes means disabled save, missing/incomplete data cannot save.
- [ ] Normal success closes chooser and syncs icons without refresh/check/acknowledgment steps. Explicit failure shows error and rolls back like or membership selection.
- [ ] Network failure/timeout: distinguish rejected from unknown. Auto-read synchronization occurs; unknown coin is not resent. Only exceptional recovery allows fresh-state read plus deliberate acknowledgment.
- [ ] Switch BV/account/session or host while a request is pending: old callback cannot write under new credentials; old result cannot replace current data; global pending lock remains until original request settles.
- [ ] Anonymous actions use existing login. Profile uploads -> video -> back preserves profile UID/window/scroll; lists retain return position. Comments retain current route and return behavior.

## UX-005
- [ ] Video with desc_v2 and video with desc fallback render actual matching text; genuine empty description alone uses empty placeholder.
- [ ] Loading and failed detail request display distinct states; retry recovers without affecting the selected player or related-list ownership.
- [ ] Long/multiline description folds and expands with bounded scrolling in both hosts; controls remain reachable.
- [ ] Quickly switch BV, retry and return between hosts; late old requests never render another video's text. Mention text remains plain; timestamp navigation is intentionally pending P2.

## Decision
- [x] User accepted all three P1 items: “p1三个验收通过”. Only the right-rail-empty-related addition is authorized.

Keep the branch isolated; no merge/push or other P2/P3 work. INPUT-001 remains independently tracked. The add-on has a separate pending checklist.
