# UX-011 manual acceptance

Candidate build success and headset/account acceptance are separate. Only the user performs the actions below.

1. Open a previously unliked video. Like, wait for the result, enter the UP page and return: selected icon and like total change once, with no immediate rollback. Unlike and repeat. Rapid clicks while busy cannot produce duplicate requests.
2. Original video with zero coins: choose 1, then the remaining 1; or choose 2 once. Repost: only 1. Previously donated counts reduce the remaining choices; at cap there is no submit. Previously affected videos must no longer remain stuck on unknown cap after valid details load.
3. If video details fail, use retry video details. While loading or no valid identity exists, no mutation can be sent. Missing copyright may use the reference cap default but must not display a fabricated original/repost label.
4. With an unliked video, donate with simultaneous like OFF: donated icon/count changes, like remains unchanged. On another suitable video use ON: both update from the same coin request. An already liked video stays liked. Explicit data.like=false must not claim a successful like.
5. During submission switch A -> B -> A, open/close profiles or comments, and change account: no old payload or count enters another identity, old callbacks cannot send, and pending operations cannot be duplicated.
6. After success return to the video and switch 2D / immersive: both entries show the same relationship; no new player or Surface is created and playback continues.
7. Read/network failure offers read-only retry. For an unknown coin result, a fresh actual count at or above the captured target resolves automatically. Otherwise remain protected; exceptional acknowledgment requires checking the actual record and never auto-resends. Explicit API rejection preserves the previous state/count.
8. Regression: comments remain comment-only in the left drawer; UP follow/unfollow and profile return positions remain normal. Favorites still save existing-folder membership.

Known boundaries: no refund/retraction, no automatic POST retry, no changes to account authentication, playback controls, images/viewer, keyboard dragging or icon-wide conventions. Public totals are locally adjusted on explicit acceptance and can later change with fresh server details; they are not a live global counter stream. Cross-client reversible likes use a 30-second stale-read grace; accepted receipts are bounded to 16 actor/video records and process memory. Unknown-operation ledger is independently bounded to 32 and is not evicted with receipts.

## User acceptance — 2026-10-27

PASS, user reported for APK dcebd622951f59472ca58f5f37f08cbf5bdf7cb8: “目前其他问题没遇到，先记录为通过验收吧”. This supersedes earlier pending wording above; it is overall user acceptance, not a claim that every exception/fault-injection case was exercised. Final Windows build passed (1m22s); subsequent explicitly authorized replace installation succeeded and retained app data. Agent ran no automated tests or real account writes. Optional simultaneous like is already implemented (default off). One-click triple is a separate requested follow-up, not part of this accepted patch.
