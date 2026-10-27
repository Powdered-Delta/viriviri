# UX-011: Like / coin state synchronization

## Goal and acceptance
Keep accepted like/unlike and coin outcomes consistent across detail entries, returning to a video and host handoff. Determine coin capacity like local PiliPlus: repost (copyright=2) has one coin, other successfully loaded view responses have two. Unknown metadata remains unknown until a matching view response succeeds.

## Baseline / scope
- Existing clean codex/account-engagement at 978838e8ee6c4f9adf7935bab92bb9e0028acaf6.
- Repair confirmed-result/read ordering, bounded per-actor/video accepted receipts, unknown coin reconciliation, current aggregate feedback and cap retry.
- Add explicit optional simultaneous like in the existing coin selector, default off as PiliPlus; inspect response like result. No extra like POST.
- Preserve session/UID/BV/generation/host admission, one in-flight mutation and no POST retry. No playback, scene or comment UI changes.

## Findings / local reference
- Current success immediately calls archive/relation and overwrites accepted state with possibly stale data.
- Current copyright parsing uses toString equality and has no fallback or cap retry.
- PiliPlus lib/pages/video/introduction/ugc/controller.dart: queryAllStatus and actionLikeVideo; copyright ?? 1.
- lib/pages/common/common_intro_controller.dart: onPayCoin increments coinNum and applies optional like only after success.
- lib/pages/video/introduction/ugc/widgets/triple_mixin.dart: copyright != 2, repost cap 1 otherwise 2.
- lib/http/video.dart coinVideo: multiply and select_like. storage_pref.dart coinWithLike defaults false.

## Verification / delivery
No automated tests added or run, no device operations and no real account writes. Static review and git diff --check, then Windows scripts/build-windows-debug.ps1 -SkipTests. Commit on the existing independent branch, build final HEAD and archive APK/hash/log/manifest/manual checklist by full commit. No main merge or remote push. Hardware and real endpoint acceptance remain pending.

## Manual acceptance
- Like/unlike: success stays selected/unselected, counts update once; rapid clicks cannot duplicate.
- Coin cap: original 2, repost 1; already donated deducted. Missing copyright in a valid response follows reference fallback without displaying fabricated copyright.
- With/without simultaneous like: chosen behavior, current liked state never accidentally cleared.
- Return, rapid video/account changes and 2D/immersive handoff cannot display another identity or replay writes.
- Unknown response: read only; coin target reached automatically settles, unmet target stays protected with exceptional explicit acknowledgment.
- Explicit failure leaves original relation and count; read failure offers retry; missing details offers details retry.

## User acceptance — 2026-10-27

PASS, user reported for APK dcebd622951f59472ca58f5f37f08cbf5bdf7cb8: “目前其他问题没遇到，先记录为通过验收吧”. This supersedes earlier pending wording above; it is overall user acceptance, not a claim that every exception/fault-injection case was exercised. Final Windows build passed (1m22s); subsequent explicitly authorized replace installation succeeded and retained app data. Agent ran no automated tests or real account writes. Optional simultaneous like is already implemented (default off). One-click triple is a separate requested follow-up, not part of this accepted patch.
