# Right rail static review, 2026-10-27

Baseline 7251ff89 on codex/account-engagement, worktree initially clean. No main
implementation, merge, push or changes to independent feature branches.

Producer -> contract -> consumer: new BV creates VideoContextState with detailsLoaded
false, publishes loading atomically, and only a successful detail callback admitted by
request generation + selected BV sets the flag true with the payload. Same-BV force
retry retains prior success and payload. Initial failures leave false; late A results
and canceled generations cannot publish data/flag into B or a newer A request.

UI requires selected BV == context BV and detailsLoaded, then checks actual displayed
rows: parts > 1 or any section.videos. Related completion cannot choose the default.
A nullable per-BV tab preference allows data-derived default without a side-effect
frame; explicit choices and per-list scroll remain. BV mismatch keeps the existing
loading guard. Related list loading/error/retry/empty content is untouched.

Manual branch trace reviewed: successful empty -> related; multi-P/collection row ->
collection; empty initial/failure -> loading/error; late/mismatch -> no default decision;
same-BV retry -> retained successful default; new BV -> fresh flag and preference.
This is static review, not automated tests or runtime validation.

Only three runtime files changed. No API request dispatch, mutations, player/Surface,
spatial scene, visibility/input or render order changes. ImmersiveRightPanel is hosted
by existing mode_panel only; Pancake Viewer retains its existing shared selection and
playback entry. Update actual UI flow/terminology/spec and prior P1 acceptance records.

No automated tests added/run, no device operations, no real account writes. Final HEAD
Windows -SkipTests build/APK/hash/log and identifier check are recorded in the external
artifact report. Addition awaits user acceptance; P1 acceptance remains passed.
