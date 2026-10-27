# User Profile and Avatar

## 1. Scope / Trigger

Use for creator/self profile entry, public user-card data, uploads, avatar images,
and profile -> playback -> Back in shared 2D / immersive UI. Profile has no
Surface, player, scene entity or panel registration. Static placement remains
owned by the existing authored center panel.

## 2. Signatures

- BilibiliPlaybackProvider.loadUserProfile(uid: Long): UserProfile
- BilibiliPlaybackProvider.loadUserUploads(uid: Long, page: Int): UserUploadPage
- ViriViriAppState.openUserProfile(uid: Long, seed: UserProfile? = null)
- ViriViriAppState.openOwnProfile()
- ViriViriAppState.openSelectedCreator()
- ViriViriAppState.selectProfileVideo(view: UserProfileView, video: Recommendation, position: ListScrollPosition): Boolean
- UserProfileController owns UserProfileState and retained ListScrollPosition.

## 3. Contracts

UID must be positive and come from API owner.mid, authenticated account UID or
an explicitly queried profile UID. Never resolve identity by nickname.
Read /x/web-interface/card?mid=<uid>&photo=false through existing scoped API
session transport. Validate returned card.mid. Render card.name/face/sign,
level_info.current_level, verified Official.title, follower and archive_count
only when actually present; zero is a valid count. No fabricated biography or
verification. No fingerprint generation, login protocol changes or permission
bypass. See research/profile-protocol.md in the task record for reference evidence.

Uploads use existing nav WBI key/signing and /x/space/wbi/arc/search with
mid,pn,ps,tid=0,order=pubdate,platform=web,web_location=333.1387 and scoped space
Origin/Referer. Read list.vlist and page.count. Profile archive_count is not the
pagination total. Map usable BV uploads to Recommendation; preserve real cover,
title,length/play/created and explicit charging marker. Exclude unsupported
lesson/external redirect media. Reuse existing source resolution and PlayerSession.

Cancel and invalidate previous UID requests using a generation; only current
UID/generation can publish results. Header and upload failures are independent.
Retain at most three user states with five 30-item upload pages each. Evicted
page windows remain accessible by previous/more navigation. A window shift
resets its scroll position explicitly; ordinary append and playback return
retain it. Deduplicate by BV ID. Preserve retry page per user. Reopening a cancelled pending
page resumes that exact target; reopening a failed page retains the explicit retry.
An unresolved upload error blocks both pagination directions until retry, so another
action cannot overwrite the failed previous/append target.

Selecting an upload calls suspendUploadsForPlayback after saving scroll and before
hiding the profile. It cancels/invalidate only the upload request via an independent
uploadsRequestId, preserving the loaded window, scroll and failedPage. uploadsPaused
is a continuation state, separate from uploadsError; Back/reopen cannot auto-resume
it or slide the selected window. The UI offers an explicit continue action for that
exact page. Both pagination directions stay blocked until continuation; starting
the request clears uploadsPaused. Header loading remains independent. A cancelled
late success/error must match both user generation and uploadsRequestId to publish.

Every profile UI callback carries UserProfileIdentity (UID, sessionId and
windowRevision) through an exclusive UserProfileView lease. Only a RESUMED host
claims a lease, and it releases by identity on pause/disposal. Old UID, same-UID
reopen, previous window and departing host callbacks cannot mutate current state.
A new/resumed host waits for list layout, restores retained scroll, then starts
publishing positions; unmeasured/unrestored initial state cannot overwrite scroll.
Upload selection validates the lease and current row before changing playback;
only accepted selection triggers the immersive Playback canvas callback.

Avatar rendering uses the bounded ThumbnailRepository and existing HTTPS URL
normalization. Requests must be cancellable and must not leave an orphan loading
entry; no cookie headers on image CDN requests. Loading/missing/failure preserve
geometry and semantic palette styling.

Retain the 2D Viewer/TextureView under the profile overlay so profile navigation
does not detach output. Only explicit upload selection resolves new media. Both
hosts share app-lifetime profile data, position and playback return UID; viewing
another user does not retarget the original upload playback return. Both return
entry points use openUserProfile to close account UI and hide its keyboard first.
Global navigation has one own-profile entry; account management lives inside the
current account's own profile. HostBackHandler checks dispatcher availability:
Spatial Compose lifecycle ownership does not imply OnBackPressedDispatcherOwner.
Keep explicit in-panel return; do not fabricate an Activity owner or return handler.
Account login/management and personal-home entry are distinct; anonymous home
entry invokes existing account UI. No profile UI owns account or playback lifecycle.

## 4. Validation & Error Matrix

| Condition | Behavior |
| --- | --- |
| Missing/nonpositive UID | No guessed identity or profile request |
| Response UID mismatch | Recoverable profile error |
| Missing optional metadata | Hide or themed placeholder; no invented data |
| Fast A -> B change | Cancel/invalidate A; no A data appears as B |
| First/append page fails | Retry correct user's page; retain successful window |
| Empty uploads | Explicit empty state |
| Restricted API / signing failure | Readable retryable error; no bypass |
| Return from upload playback | Same UID, loaded page window and list offset |
| Profile in either host | Existing center UI; no extra player or Surface |

## 5. Good / Base / Bad Cases

Good: clicking a real creator row opens owner.mid; uploads play via existing
session and Back restores the profile in either host.
Base: card or upload endpoint is unavailable; the successful portion stays
visible with its own retry action.
Bad: guess UID from authorName, copy fingerprint evasions, request API from
Compose, create a profile video Surface, or retain unbounded user/page lists.

## 6. Verification Required

For this task the user explicitly prohibits adding/running automated tests and
all device operations. Run Windows scripts/build-windows-debug.ps1 -SkipTests
only after the coherent slice, plus git diff --check and documentation identifier
checks. Build pass does not establish device interaction pass. Follow the task's
manual-acceptance.md for creator/self entry, avatar fallback, pagination,
rapid UID changes, playback, Back restoration and host handoff. Record pending
hardware results separately in the artifact manifest.

If future user authorization requests tests, assert stale-generation rejection,
per-UID retry targets, bounded windows with backward navigation, UID validation,
missing versus zero counts and non-owning profile playback return.

## 7. Wrong vs Correct

Wrong: openUserProfile(lookupByNickname(selected.authorName)).
Correct: use selected.authorUid or enrich the selected BV through its existing
video-detail owner; render authorName only as presentation.

Wrong: replace Viewer with profile and create a fresh player on Back.
Correct: retain output under overlay and let existing PlayerSession handle only
explicit upload selection.
## Profile follow action

CreatorProfileEntry and UserProfileScreen share FollowButton / FollowController; comment
UI never hosts that action. Stable target UID plus actual actor UID/session revision own
relation state. Own profile hides follow, anonymous invokes account UI, unfollow confirms.
Do not change profile list generations/return windows when relation changes, and do not
invent follower totals from a local toggle. See account-engagement.md for write admission,
unknown outcomes, reference endpoints and the bounded relation read cache.
