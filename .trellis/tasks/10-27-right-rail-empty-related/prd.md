# Right rail empty context default

## Approved request, 2026-10-27
User: “p1三个验收通过。追加一个需求：right_rail 在合集等内容均为空时就直接展示‘相关视频’即可”.
Existing P1 UX-007/003/005 are accepted; only this addition is authorized, not other P2/P3.

## Acceptance target
After successful details for the selected BV, default directly to related videos when
there are no displayed multi-P rows (parts <= 1) and no collection video rows in any section.
With multi-P or any collection video, keep the normal collection default. Loading,
failed or mismatched details cannot imply empty. Keep deliberate tab choices for the
same video, reset the default for a different BV, and preserve current loading/error/
empty/retry states of related videos. Existing request-generation and BV guards remain.
No new rail in 2D; its existing playback state and return into the immersive rail must work.

## Scope and verification
Inspect state producer -> VideoContext contract -> ImmersiveRightPanel -> existing
host entry. Shared detail-success provenance plus presentation default; no player/Surface, scene, request dispatch or mutations. Same-BV retry retains proven details and its default.
No automated tests added/run, no device operations, no real account writes. Windows
build-windows-debug.ps1 -SkipTests at final commit, diff check before commit/build,
independent APK/hash/log/report/checklist archive. Keep codex/account-engagement isolated.
