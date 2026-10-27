# P1 experience acceptance fixes

## Goal
Deliver UX-007, UX-003 and UX-005 on codex/account-engagement only; stop awaiting user headset acceptance.

## Confirmed scope
The explicit handoff of 2026-10-27 is the approved requirements. Baseline dbd31c0 / runtime c8f4ad7. No merges, pushes, automated tests, device operations or live interaction writes. No dependency on playback-scan-frame. INPUT-001 and P2/P3 remain backlog.

## Acceptance
- UX-007: deterministic creation-time UI ordering, separate danmaku/backdrop layers; preserve existing scene geometry, PlayerSession and single Surface owner. Static trace visibility, geometry, layers, renderer, stream and clock independently. User headset acceptance passed after 7251ff89.
- UX-003: contextual icons, direct like toggle, coin amount confirmation and favorite selection; automatic read synchronization, rejection rollback, global pending lock, captured account/video generation. Never automatically resend unknown coin outcomes.
- UX-005: real desc/desc_v2 through shared detail state to both hosts; loading/error/retry/empty and bounded expandable long text, stale responses rejected.
- Update implemented routing/ownership diagrams and task evidence. Build Windows script with -SkipTests, commit, rebuild final HEAD and archive APK/full SHA/hash/log/static review/manual checklist.

## Delivery status
User explicitly accepted all three P1 items on 2026-10-27 after 7251ff89:
“p1三个验收通过”. UX-007/003/005 are complete by user manual acceptance.
The 2f1a487f rejection and subsequent build results remain historical evidence,
separate from this acceptance. Build/APK/hash/logs for 7251ff89 remain archived.
Only the new right-rail-empty-related child is authorized; no other P2/P3 work.

## Approach
Three coherent slices; one combined build after all slices. Existing scene nodes and transforms remain sufficient; no static placement edits planned. Use existing host, theme and navigation. Details reuse existing request tokens and BV matching.
