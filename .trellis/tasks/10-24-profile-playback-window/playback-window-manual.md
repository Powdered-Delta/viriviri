# Playback window continuation regression — pending hardware

1. Load five pages of user A; scroll away from the top. Start loading page6, then select an already loaded video before the request finishes. Play and Back: pages1–5, original row and offset remain; footer indicates paused loading for page6. Wait longer than normal network latency and confirm there is no spontaneous window shift.
2. Continue page6 explicitly: existing five-page policy moves to pages2–6 and resets to window top. Verify previous navigation remains available.
3. With a window beginning later than page1, start the previous-page request and select a video immediately. Back must preserve the original window/offset. Continue must request the pending previous page, then perform the documented reset.
4. Repeat both directions with network failure/late completion, fast A/B/A changes, and 2D/immersive handoff while playing and after Back. A paused request must not appear as a failure, auto-resume, or overwrite another user's window. A real continuation failure must provide retry for that exact page.
5. Repeat selection with no request pending and with a real retry error already visible: settled window or original error must remain; no spurious paused state. Header/avatar completion is permitted without moving the list.

No device execution has been performed. User/retained-window cache limits still apply.
