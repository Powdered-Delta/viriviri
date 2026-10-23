# Static check review

Acceptance target: retain the unified 2D/immersive engagement slice while rejecting
stale identity/view/auth writes, malformed success and pagination, and unsafe
unknown-outcome resends. No player, media Surface or authored scene changes.

## Files checked
New BilibiliEngagementApi.kt, EngagementController.kt, EngagementScreen.kt and direct
account/session, detail identity, AppState, 2D Viewer, immersive detail/MoviePanel
and SpatialVideoSampleActivity integration. Read all check.jsonl specifications,
PRD and local reference protocol research before review.

## Concrete findings fixed
- Strict integral numeric API status prevents fractional code truncation into success.
  Strict relation booleans/nonnegative coins, folder membership/completeness/unique
  IDs, page count/size/requested number, root ownership and progressing anonymous
  cursors prevent fabricated defaults or end-of-list. Legitimate replies:null is
  allowed only with proven empty/end/closed metadata; missing lists remain errors.
- Comment timestamps/counts remain nullable, unknown counts retain thread access,
  malformed rows cannot silently become an empty successful page. Known closed
  comment responses disable submission; root/child reply IDs remain distinct.
- Replacement relation/comment reads carry tokens, and canceled finally blocks
  cannot settle newer loading state. Pre-write reads are invalidated; reads begun
  while a write is pending cannot resolve its later unknown ledger.
- Original captured cookies/CSRF/session revision plus volatile active view admission
  are checked again immediately before body bytes. Global pending lock is visible
  across videos; ledger capacity refusal explains recovery and never evicts unknowns.
- Parent thread Back restores comment fields only, preserving current relation,
  folder and operation metadata. Composer cancel within a thread targets the root;
  displayed text follows UTF-16-safe accepted draft rather than overlong local text.
- UI callbacks revalidate foreground lifecycle and lease; queued MoviePanel callbacks
  recheck originating/target host lifecycle before opening a canvas. Immutable lease
  and window values guard measured scroll restoration, and actions flush scroll.
- Overlay Back consumes during restore and retained Viewer Back is disabled under
  overlays. Missing identity has a selected-video-guarded close escape. Keyboard
  actions and submission use the same valid callback admission.
- Runtime terminology and seven-section account-engagement spec synchronized;
  removed inherited statement claiming account interaction writes unimplemented.

## Verification and limits
LF/no-BOM inspected before edits and preserved. git diff --check and narrow tracked
numstat checked. Documentation identifiers statically resolved against app/src,
spatial-workbench-core/src, spatial-workbench-compose/src and app/scenes.
No automated tests added or run, no app classes instantiated, no account POSTs,
no device access, no credentials/vault/environment reads. Main owns build/commit/
artifacts. Static source and offline protocol review does not establish current
server acceptance, authentication/risk/moderation outcomes or headset behavior.

## Main build follow-up
The first Windows -SkipTests compile reported three delegated-state smart-cast
errors and the Spatial base Activity lacking LifecycleOwner.lifecycle. Fixed the
Compose expressions by capturing immutable relation/coinLimit values. Replaced
the unsupported host lifecycle property with a private foreground flag maintained
by the existing Activity onResume and new onPause callbacks, cleared again on
onDestroy; deferred canvas admission still checks foreground and terminal state.
Main owns the next build; no test/device/network execution was performed here.
