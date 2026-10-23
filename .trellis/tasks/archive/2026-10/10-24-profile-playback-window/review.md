# Playback window static follow-up — 2026-10-24

## Finding
With five cached pages, an append/previous request could remain active after upload selection. Its late success dropped a page and reset scroll/windowRevision while playback was visible. Back then restored a different window and lost the selected list position. Cancellation on Back was too late; auto-resuming a pending page at Back could shift the window again before the user interacted.

## Fix and ordering
`selectProfileVideo` validates the active view and row, saves its exact position, calls `suspendUploadsForPlayback`, then releases view ownership and begins existing playback resolution. The helper cancels only the uploads job and increments `uploadsRequestId`; both upload success and error publication require matching user generation and upload request ID. It preserves pages, window revision, position and failedPage. Header data/loading and PlayerSession/Surface are untouched.

`uploadsPaused` explicitly distinguishes user-navigation suspension from an error. Back/reopen restores the cached window without automatically resuming a paused request. The footer offers continue for the exact pending page; both other pagination directions stay blocked so pending intent is not overwritten. Continuation clears pause and uses the same existing exact-page request path. Three-user/five-page bounds remain unchanged.

## Static cases traced
- Page6 pending with pages1–5, select existing row: request invalidated/cancelled, original pages1–5 and saved offset retained during playback and Back. Only explicit continue can move to pages2–6/reset top.
- Previous page pending with pages3–7, select a row: same freeze; continue targets page2 and uses the existing explicit previous-window reset after success.
- Cancelled HTTP completes or errors late: independent ID rejects it even though UID generation is still current.
- Header completes during playback: updates only header; paused pages/window/scroll survive.
- Already failed request, or no active request, at selection: existing explicit retry or settled state retained; no false suspension.
- Switch another user during playback then return: cached paused state retained when within existing three-user bound. Eviction still reloads by documented policy.
- Continue failure: pause clears, real uploadsError/failedPage drives existing retry; success shifts/reset only after explicit action.

## Verification
Read-only tracing and `git diff --check` only by check agent. No automated tests added/run; no builds, device/account writes or commits by check agent. Main owns compile, final stamp, APK archive and metadata. Hardware interaction remains pending.
