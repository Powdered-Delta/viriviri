# Joint acceptance corrections

Base e72293d687bcc09b1947f0e14ab2f8f62bb328f1, codex/account-engagement, existing independent worktree. Preserve profile branch and no merge/main/push.

User observed native CAPTCHA cannot render/submit; official web password input fails while masked; web login remains submitting after CAPTCHA although explicit Verify completes native account import; top bar has two confusing personal entries and left crashes; UP and engagement entries crash. User confirms account name and UP data reads work; do not rewrite those protocols or invent richer account metadata.

Acceptance: shared profile/engagement routes open without crash in immersive/2D; single clear own-profile top entry with account management inside account/profile flow; native CAPTCHA uses current verified bootstrap and explicit retry/cancel; official web password typing works with masking and no secret logs/storage; successful web cookie session auto-completes through existing /nav while manual Verify stays available. Reject stale callbacks and ensure bounded cancellation/timeouts. Keep player and Surface lifecycle and original profile return untouched.

No automated tests added/run, no real account writes, no UI/device mutation in this turn. Read-only targeted existing crash buffer allowed; owner performs manual validation. Windows -SkipTests build and diff checks; local commits and final stamped APK archive. Do not reinstall/launch without current-turn user request.
