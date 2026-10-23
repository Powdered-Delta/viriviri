# Manual device acceptance — pending

Build success and interaction success are separate. No device was installed, launched, queried or operated during this task. No account writes or automated tests were run or added. All items below remain PENDING until the owner runs them on hardware.

Record headset model/OS, network, login state, APK commit and mode for each result. Use only read-only browsing/login when needed; do not perform comments/like/coin/favorite/follow writes.

1. Profile entry: play a recommendation and open video details. Click the real UP avatar and nickname separately; both must open the same UID profile. Check displayed UID against video owner, not name. Repeat from a searched/related video and after switching selected video.
2. Avatar states: observe loading; choose an account without avatar or use a controlled offline/failed-image network condition. Geometry remains stable; themed placeholder appears; real avatar replaces it on a successful later load. Check own avatar too.
3. Own profile: anonymous profile entry opens existing login UI. With an already logged-in session, personal-home entry opens that exact account UID; account management remains independently accessible. Profile shows only returned name/bio/verification/level/statistics and has no editing/upload/follow controls.
4. Upload pagination: load a creator with several pages. Verify covers/titles/duration/views against returned data, append/loading-more, no duplicates, empty account, first-page failure/retry, append failure/retry preserving prior results. Verify bounded page-window controls and older/newer navigation if applicable.
5. Fast UID changes: open A, immediately open B before requests finish, then repeat A/B. Final header and all uploads belong to the final UID; stale completions never replace B, no stuck loading. Repeat while an upload append is pending.
6. Playback and Back: scroll several pages, note first visible upload and offset, select upload. Existing player resolves/plays it. Back returns to same UID, loaded page window and position. Repeat same-video selection, failed playback resolution/retry and a multi-part video. The Back action must work in both hosts.
7. Output lifecycle: while video plays, open/close profile, switch UID and manage account. No additional player or video Surface is created by profile; existing output continues. Explicit upload selection may change media through existing PlayerSession only.
8. 2D / immersive handoff: open and scroll profile in 2D, switch immersive, verify same UID/page/scroll; select upload, Back, switch 2D and repeat. Verify profile uses existing center content panel and creator entry opens a visible center panel from Detail. No duplicate dismiss/show ownership or floating extra panel.
9. Return origins: enter UP profile from playback, browse/search, or account self entry; Back returns to its sensible origin. After playing an upload, Back returns to profile instead of feed. Leaving profile for feed/search then selecting ordinary content must not retain a stale profile playback return target.

## Result record

- Compilation / APK: complete follow-up patch build PASS (Windows -SkipTests,59s); final artifact manifest/log identify stamped delivery.
- Automated tests: intentionally not added or run (user instruction)
- Hardware interaction: PENDING; owner unavailable during implementation
- Real account writes: not performed
## Second static-review regression cases (all manual, pending)

10. Rapid A -> B -> A before the previous Compose frame disposes: trigger old scroll/page/retry/row callbacks by fast input. Only the current UID/open session/window may update position, start requests or select playback. Old callbacks cannot close the new screen or switch its canvas.
11. Previous-page failure: load enough pages to show the previous-window action, fail its request, then press retry. Retry must target that previous page, never an append page. Switch A -> B -> A while that previous request is running; returning must resume the same pending page and retain existing loaded items. Repeat with failed append and independent cached errors on two users.
12. Last-moment position: scroll and immediately choose an upload, close the profile, or switch host before the next UI frame. Verify exact originating item/offset after return. Move a five-page window while an old observer is alive; the old observer cannot undo the explicit window reset.
13. Host handoff: while profile is open and scrolled, repeatedly switch 2D -> immersive -> 2D, including during uploads and immediately after opening. Hidden/paused previous host must not overwrite the new host's retained scroll or handle its pagination. Wait for layout and verify no initial jump to item zero.
14. Covering account UI: play upload from A, open account management, then invoke the left-rail profile-return action. A profile must be visible, account overlay closed and keyboard hidden; no overlapping account/profile route. No account write is required.
## Playback-window regression (manual, pending)

15. Load exactly five pages, scroll near the end, begin loading the sixth page, and immediately select a visible upload before that request completes. During playback wait longer than the request latency, then return. The same original five-page window and exact selected-source scroll must remain; no hidden sixth-page completion may evict a page/reset the list. A visible Continue loading action must retain page6. Continue once: only then may the bounded window shift with its documented top reset.
16. Repeat with a previous-page request pending. Playback/Back must preserve the original window and offset; Continue resumes that exact previous page. Repeat while offline (real failure remains Retry), during a host handoff, and after temporarily viewing another UID.