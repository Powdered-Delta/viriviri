# Second static review — 2026-10-24

## Acceptance
Rapid A/B/A and same-UID reopens do not cross-write profile/window scroll or act on stale rows; failed/cancelled upload requests retain exact page intent; playback Back restores the profile without account overlay interference; only the active 2D/immersive host writes scroll. Existing player/output lifecycle remains unchanged.

## Concrete findings and fixes

1. The old `LaunchedEffect(list, state.uid)` collector dereferenced delegated mutable `state.uid` inside collection. An old A list could write its offset to B before effect disposal; a same-UID old window could undo reset. Added immutable `UserProfileIdentity` (UID, open session, window revision), checked on every UI mutation.
2. Pagination retry/previous/more method references and upload row callbacks operated on whichever user was current at delivery. Upload selection even tagged that user as the row origin and unconditionally switched the immersive canvas. Added exclusive `UserProfileView` lease checks, row membership checks, a Boolean accepted-selection result, and host canvas callback only on acceptance. Back is similarly guarded.
3. Two retained host compositions could observe independent LazyListStates and overwrite shared position, including an unmeasured new host's initial zero. Added lifecycle RESUMED-only ownership, identity-safe pause/disposal release and final save, explicit layout-first restoration before observing scroll. Unrestored views neither save nor accept actions. Session/window changes recreate list and ownership. Meta pinned Compose lifecycle forwarding was inspected read-only by the main agent.
4. Cached loading flags were cleared on UID switch but pending `failedPage` was not resumed when successful pages existed. A cancelled previous request silently became a later next-page action; previous action could also overwrite an existing failed append target. Reopening resumes the exact cancelled target, retains real errors for explicit retry, and both page directions are blocked while an upload error awaits retry.
5. Both profile playback-return functions reopened profile data without closing account overlay/input. They now call the existing `openUserProfile` route cleanup, preserving selected media and Surface ownership.

6. Creator entry previously captured a displayed row but invoked a command that reread the latest selected video. A delayed old-A row tap could open new-B creator. The entry now compares its captured BV/UID with current selected/detail creator before invoking either host action.

## Static scenarios traced

- A scroll effect emits after A -> B and A -> B -> A: immutable session identity rejects it.
- Page window shifts while old observer/click remains queued: window revision rejects it; new list starts at explicit reset.
- Old creator tap after selected BV/creator changes: ignored before either host callback.
- Old upload click after UID change/close: no playback resolution or immersive canvas transition.
- Page 6 append or page 2 previous cancelled by switch: reopen resumes exact target; timeout/network errors keep exact retry and successful pages.
- Failed append then click previous: cannot replace retry intent; after retry succeeds navigation resumes.
- Playback return while account panel/keyboard is open: closes account/input and shows originating profile.
- 2D pauses, immersive starts (and reverse): departing restored owner writes final position; destination restores before observing; late old disposal cannot release destination ownership.
- Ordinary append and playback return preserve window/offset; deliberate bounded-window shift still resets to top. Existing three-user/five-page bounds remain.

## Verification status

- Read-only source review and diff hygiene completed by check agent.
- No automated tests added or run; no device action; no account write; no build or commit by check agent.
- Main agent owns Windows `build-windows-debug.ps1 -SkipTests`, final commit, APK archive and SHA-256 metadata.
- Device interaction remains pending. Compilation cannot establish lifecycle/input/scroll behavior on hardware.

## Hardware follow-up additions

Repeat A -> B -> A rapidly including same-UID reopen while scrolled and while page requests are in flight. Exercise failed next and previous pages, switch users during each, and verify retry target. Click a row immediately as a user/window changes and confirm no stale playback. Return from upload while account UI is open. Switch hosts while scrolled and immediately after return; ensure no top jump, window data loss or output re-creation. Repeat after loading >5 pages (explicit window-top reset expected) and visiting >3 users (evicted profile reload expected).
