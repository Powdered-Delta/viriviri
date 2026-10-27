# P1 static review — 2026-10-27

## Scope and branch
Started clean at dbd31c0 on codex/account-engagement in the existing account-engagement worktree. No implementation in main, no merge/cherry-pick/push, no dependency on playback-scan-frame, no changes to the profile branch. Worktree attachment was refused because the original chat owns it; every command used its explicit path. All file conventions observed were LF; the temporary CRLF write to SpatialVideoSampleActivity was restored to original LF before build. Narrow diff reviewed; no whole-file rewrite.

## UX-007
Reviewed Workbench reducer/modules -> host applyWorkbenchModules -> SpatialPanelVisibilityController and PanelLayerAlphaSystem. Rails retain existing visibility/input owner. Backdrop follows nonempty workbench modules; danmaku is outside workbench hide mapping. Geometry comes from existing scene plus PlaybackStageController/renderer; no static transforms/entities changed. Actual gap: UI ordering relied on a delayed one-shot reshape whose missing scene objects were permanently skipped. Initial registration config candidate was rejected by user at 2f1a487f. Pinned SDK bytecode proves typed registrations bypass config modifiers. withLayerOrder now writes final values in the actual settings conversion used at creation and reshape; probes no longer mutate configurations before reporting. Actual collision: backdrop/danmaku shared index 2, resolved to explicit video1/backdrop2/danmaku3/UI4; diagnostics use separate danmaku role. Read SDK 0.13.2 API and current Meta rendering/compositor docs via metavr. Existing overlay scene-mask suppression, retained Display/Surface, lazy source and Media3 clock remain; no proof of a workbench-triggered data/clock failure. These are source-supported fixes, not a claim all visual symptoms share one cause. No new Surface owner or player operation.

## UX-003
UI -> exclusive contextual EngagementView -> controller -> immutable EngagementSession -> existing API preflight traced. Direct like optimistically updates only current identity; rejection or unknown restores prior feedback before fresh reads. Pending is installed synchronously, globally blocks writes; network requests are not retried. Relation/folder tokens invalidate before writes, automatic reconciliation starts after pending release. Unknown coins remain locked; fresh read plus exceptional owner acknowledgment is required, ordinary success has no check/ack workflow. Old completions publish no payload into another identity and may trigger only fresh reads for the active same-account/video identity. Folder delta derives from loaded complete baseline; explicit rejection restores baseline selection. Account credentials remain captured and rechecked immediately before POST bytes. Comments keep existing route/lease/back/keyboard behavior; no P2 drawer work. Input, host lifecycle and account-overlay changes release contextual lease. Both hosts reuse the same controls. Original webpage fetch returned 412; local PiliPlus source and existing web-endpoint implementation are documented references, not proof of visual parity.

## UX-005
/x/web-interface/view validates returned BV -> parseVideoContext description -> shared VideoContextState -> VideoDescription in both hosts. Existing request ID and selected BV reject old success/error. Loading, failed retry, not-loaded and genuinely empty differ. desc_v2 plain raw text (mention prefix) falls back to desc; timestamps remain plain text. Long text uses five-line fold and bounded expanded scroll. 2D Viewer scroll keeps new controls reachable while retaining the same composed output and PlayerSession. No date-field expansion.

## Verification and limits
Precommit Windows scripts/build-windows-debug.ps1 -SkipTests: BUILD SUCCESSFUL, 86 tasks, no automated tests. Final HEAD rebuild must be separately recorded in external artifact directory. git diff --check passes; identifier check adds no unresolved code terms. Existing contract/history references are documented separately. Static review found no remaining blocker in this patch. No tests were added or executed, no device operations, no live interaction writes, no installation/launch/screenshots/log capture. Build does not establish API behavior, actual rendering, readability, timeout semantics on the server, or device acceptance. At original build time manual acceptance was pending; latest user feedback on 2026-10-27 accepts all three P1 items after 7251ff89. Task and parent remain unarchived; INPUT-001/P2/P3 unchanged.

## Final review correction
The first final-HEAD build at 2f1a487 passed but was superseded before delivery.
Review found contextual admission initially relied on recomposition/async bind.
claimEntry now captures a live predicate checking selected BV, overlay route and
RESUMED lifecycle. valid(view) calls it at dispatch and protocol preflight, so a
selection/background change before recomposition immediately blocks old bytes.
Lease release/rebind/comment-open clears the captured closure. Rebuild required
for this code correction; final artifact report identifies the deliverable HEAD.

## Latest user acceptance
2026-10-27: user explicitly reports “p1三个验收通过”. Record UX-007/003/005 as accepted after 7251ff89. Builds and earlier candidate rejection remain historical evidence. Only right-rail-empty-related add-on proceeds; no new device checks by agent.
