# Account Engagement

## 1. Scope / Trigger
Like/unlike, coins, membership in existing favorite folders, rich text top/thread
comments, bounded child previews, comment likes, replies and deletion of own comments. Shared 2D/immersive UI. Follow/unfollow
belongs to FollowController and profile actions, not the comment component. No comment dislike,
media upload, private messages or folder management.

## 2. Signatures
EngagementEntry -> EngagementController.claimEntry / prepareEntry / like / coin / favorite
-> BilibiliEngagementApi. Only COMMENTS uses ViriViriAppState.openEngagement /
openEngagementCanvas -> EngagementScreen. The detail lease is exclusive and lifecycle-bound.
Account owner alone provides EngagementSession. VideoContextDetails carries real
aid and nullable coinLimit from a matching BV view response.
EngagementController.coin(view, amount, withLike=false) captures the expected cumulative
count; BilibiliEngagementApi.coin(aid, amount, withLike, session): Boolean returns the
accepted like feedback. onAccepted(identity, before, after) updates existing current-BV
statistics through ViriViriAppState.applyAcceptedEngagement, only for matching UID/revision.

## 3. Contracts
- Bind identity to BV, positive aid, actual account UID, sessionRevision and page
  generation. UID is never inferred from names. cid is not aid.
- Separate authenticated sessionRevision from login challenge generation. Restore,
  install and logout change it, including replacement cookies for the same UID.
  Capture immutable scoped cookies, obtain exact scoped bili_jct, and recheck the
  original UID/revision and active view lease immediately before POST body bytes. Never resolve current cookies inside
  a deferred operation. Session strings redact credentials.
- Like toggles directly in the existing detail strip/Viewer, with optimistic relation
  feedback and explicit-rejection rollback. Coins/favorites expand bounded inline
  selectors in that same view; no generic action-form route. Comments replace content
  in the existing left detail rail in immersive mode, and keep the Viewer overlay in 2D.
  The shared comment component must never include video like/coin/favorite controls or
  display their relation loading/errors. Center content does not mount a second comment view. Use semantic Material icons and palette colors. Overlay routes are
  mutually exclusive. No scene entity, panel registration, Surface or player is
  introduced. Retain inherited profile return UID/window/scroll and media output.
- EngagementView leases require a RESUMED host and current identity, mode, window
  and visibility. Revoke synchronously on closing; restore measured scroll before
  publishing a new host's positions. Late host and old-row callbacks cannot act.
- Read relation only from actual like/coin/favorite fields. A successful matching-BV
  view response determines cap like PiliPlus: copyright=2 means one, otherwise two
  (including absent copyright); keep displayed copyright nullable instead of inventing
  an original/repost label. Missing view metadata remains unavailable with details retry.
  Subtract actual donated count; choose amount explicitly. The local coin selector
  defaults simultaneous like off; pass select_like=1 only when explicitly selected.
  Respect an explicit data.like=false; absent data.like follows the reference's
  accepted requested-like result. Never send a separate automatic like POST.
  Reject fractional/malformed status, counters and IDs rather than coercing to zero.
  Folder membership needs complete per-video list with unique IDs and explicit fav_state. Compute
  add/remove from captured loaded baseline only; no create/delete folders.
- Comments use reference HTTP endpoint and actual pagination metadata; no guessed
  cursors or fallback on risk denial. Reject conflicting row aid/type/root/UID.
  Reply root remains top-level rpid and parent is actual target. Delete only actual
  own UID after deliberate confirmation. Honor response composer input disable.
- Keep at most 100 current comment rows, rolling forward with an explicit window
  shift/reset message and truthful server-more flag. Retain one bounded parent
  comment-only list snapshot for thread Back; do not restore old relation/folder state. Refresh accesses earlier rows. Preserve exact
  failed page/cursor and successful rows on error. Favorites cap at 500; reject
  incomplete responses instead of claiming all-folder membership.
- Drafts are account/video scoped, max 1000 UTF-16 units without splitting a
  surrogate pair. Drafts and selected folders do not survive identity changes.
- One global pending mutation at a time; no retry loops. A POST with transport,
  HTTP or malformed/missing numeric API status is UNKNOWN, not failed/successful.
  Parsed explicit negative API code is rejected. Code 0 confirms acceptance, not
  moderation/public visibility; never fabricate a posted row from the draft.
- Keep unresolved action ledger separate from evictable reads, keyed original UID,
  aid and action even across session revision changes. Capacity 32 refuses further
  writes instead of evicting unresolved outcomes. Old completions recompute current
  identity locks without publishing old data. Expose the global pending lock in every video.
  Token each replaceable read; a canceled read cannot settle a newer loading state.
  Reads started during a pending write cannot reconcile its eventual unknown result.
  Invalidate relation/folder read tokens before writing; start fresh automatic reads
  only after pending release on UNKNOWN or favorite/comment success. Confirmed
  like/coin success updates touched fields immediately and does not start an eager
  read that could undo code=0. At most 16 actor/aid receipts survive host/video changes:
  mask stale likes for 30 seconds, and never lower accepted donated counts; discard
  each field when a fresh read catches up. New uncertain like writes discard older
  like receipts so the authoritative read can settle them. Host re-entry reads current
  relation, but same-video pending writes defer that read until terminal completion.
  Old completions can record their own receipt and trigger fresh active-identity reads
  but cannot publish old payloads or aggregate deltas into another account/video.
  Normal paths expose no refresh/check/acknowledgment workflow. Unknown coin reads
  automatically clear uncertainty only when the actual donated count reaches the
  captured pre-write count plus requested amount. Otherwise retain the fresh-read
  plus exceptional owner acknowledgment boundary, never automatic resend.
  Comment/delete uncertainty retains the existing explicit acknowledgment flow.
  A hot list omission does not prove comment failure; explain official-client check.

### Incognito account boundary
- Keep browsing identity and interaction identity separate. Incognito withholds
  account cookies from providers and cloud history even when a saved account is
  available to interactions. Restore the saved interaction UID offline without
  publishing a signed-in profile.
- Local search history is app-scoped, not account-scoped. Load and display the
  same entries across sign-in and incognito changes. Record submitted terms in
  the local store before requesting results; do not record automatic account
  refreshes.
- `startPlaybackResolution` saves and binds `LocalWatchHistory` on the normal
  playback path in every account mode; the stored position follows the existing
  resume preference. Do not gate local recording or resume on `guestMode`.
  `AccountUiState.cloudHistoryUid` and `historySession()` gate cloud reads and
  explicit deletions: incognito and signed-out views use only local records,
  even with a saved interaction UID. Never report or backfill local watch
  records when browsing or switching modes.
- Never read a signed relation or favorite folder as a side effect of mounting
  an incognito view. Only an explicit action can admit private preflight or
  reconciliation reads, with the original view lease and session revision.
  A first click labeled Like or Follow does not flip an already-positive state.
- Public comment reads never own the actor's like state. An explicit sign-in
  restriction on comment reading can expose a labeled account retry for the
  same cursor. More account-backed pages require another click; refresh starts
  anonymously. Do not offer this retry for risk denials, network errors, or a
  normal end of the list.
- Opening CC in incognito must query subtitles anonymously. An empty Bilibili
  catalogue or explicit sign-in restriction offers a saved-account lookup for
  the current media part when none of its tracks are available. Only the
  metadata request may receive captured credentials; CID/WBI lookup and cue
  downloads stay anonymous. Keep the result in the current media/account scope,
  never auto-retry as the account on reopen, and distinguish an authenticated
  empty result from a request failure. Verify both eligibility and which
  requests carried cookies.

## 4. Error / Verification Matrix
Spatial panels provide lifecycle but not a Back dispatcher. Use HostBackHandler
only when a dispatcher exists; preserve explicit guarded in-panel return.
Missing aid/cap/state -> disabled with truthful unknown/loading/retry.
Anonymous action -> inherited login. Old account/video/host -> refused.
Paging failure -> preserve exact target and loaded window. Permission/risk error ->
readable failure, no bypass. Write unknown -> lock + automatic read; exceptional coin recovery requires fresh
relation plus explicit acknowledgment. Read failure -> visible retry synchronization.
Confirmed favorite rejection restores loaded membership selection; no duplicate POST.

The original engagement slice was validated with static review, diff checks and
a Windows `-SkipTests` build. Its protocol, account and headset acceptance was
recorded separately. Follow AGENTS.md for current verification scope.

## 5. Evidence / Limitations
See task research/engagement-protocol.md for exact local PiliPlus source evidence.
Active reference App like/coin requires access_key; this cookie-based session uses
documented web counterparts without login changes. Current reference comment UI
uses gRPC; retained HTTP helpers are source evidence only. Manual API acceptance,
risk policy, moderation and dual-host hardware behavior remain pending.

## 6. Verification Required
Verify scoped cookie/session and view preflight, stale completion rejection,
exact paging retry, null versus zero, parent comment restoration, unknown outcome
retention and shared Back/keyboard ownership. Use isolated transport fixtures for
automated checks. Compiled code does not establish live endpoint or headset acceptance.
`WatchHistoryTest` guards account-independent playback binding/resume and denies
the saved interaction UID for cloud history in incognito.

## 7. Wrong / Correct
Wrong: truncate code=0.5 to success, treat missing membership as false, or invent
comment counts from preview rows. Correct: require integral numeric status and
explicit validated metadata; retain missing optional counts as null.
Wrong: replay a coin/comment after timeout or infer failed posting from a hot-list
omission. Correct: preserve unknown outcome, refresh for context, require explicit
owner acknowledgment, and never resend automatically.
Wrong: restore the whole old thread-parent state or let a canceled request clear a
new request's busy flag. Correct: restore comment fields only and guard completion
with identity plus request token. An unavailable identity still has a guarded Back
escape through closeUnavailableEngagement.

## Context entry admission (2026-10-27 review)

claimEntry(id, admitted) captures a live host predicate. valid(view) rechecks it
at UI dispatch and through EngagementSession.forAction immediately before bytes:
current selected BV, current overlay route, RESUMED lifecycle. Recomposition and
the asynchronous identity binder alone are too late to revoke an old callback.
Release/rebind/open-comment clears both the lease and its captured predicate.
Manual rapid-BV/route/background switching must verify no stale action is sent;
no automated tests or device execution are authorized in this task.

## P2 rich comments and profile follow

VideoRichText is shared by description and comments. Parse bounded HTTP emote/picture
metadata without inventing media; unknown emotes remain readable source text. Per comment:
48 emote definitions, 9 pictures; commentImages uses the existing 24-entry ref-counted
sampled loader. Inline thumbnails stay static; original GIF/APNG/animated WebP use the existing independent image viewer. No new preview panel. Timestamp clicks carry BV/cid/request
identity through ViriViriAppState.seekText, reject unresolved or out-of-duration positions,
and use the existing PlayerSession; no new player/output or playback-branch dependency.

EngagementController.claim requires a live RESUMED/route/video predicate, rechecked before
mutation bytes. Hide invalidates immediately; comment Back restores the parent thread first,
then closes only the drawer. ImmersiveLeftPanel retains its detail scroll while replaced.
No BROWSE requirement for comments: actual detail module visibility owns dismissal; retain
comments on 2D-to-immersive handoff with OpenPlayback instead of opening center content.
Account changes rebuild comment mode and rows, never retain old-account drafts or media.

FollowButton belongs to CreatorProfileEntry/UserProfileScreen. Hide on own UID, anonymous
uses existing login, unfollow needs explicit confirmation, blocked targets are not silently
unblocked. Protocol: reference userRelation GET /x/relation?fid; relationMod POST
/x/relation/modify, act=1/2 and re_src=11, original cookie session and CSRF, space origin.
Do not copy browser fingerprints or introduce access_key/session alternatives.
FollowController binds target/actor/session revision; final write admission rechecks visible
host and route/UID immediately before bytes. Ref-counted reads cancel without visible owners,
16 cold states maximum. One follow write globally; never cancel a sent write on host change.
At most 32 expected actor-target outcomes survive read/session eviction; new reads only clear
an unresolved expectation when actual relation matches. Explicit failure remains visible;
unknown is never automatically resent. No real requests during agent verification.

## UX-013 comment preview / vote contract

### Scope and signatures
VideoComment carries nullable likeCount/liked, actual parent/root, sourcePage and at most two direct previews.
CommentPage.root supplies the full-thread root. EngagementController.likeComment / retryCommentVote
project CommentVotes through EngagementState.commentVotes; CommentActions is shared by every full row.

### Protocol and ownership
POST /x/v2/reply/action uses oid=aid, type=1, rpid, action=1 (like) or 0 (unlike),
original cookies and scoped csrf. Never reuse video relation.liked or action=like ledger keys.
Owner keys actor UID/session revision/aid/rpid; unresolved lock keys UID/aid/comment-like:rpid
survive revision replacement. Revision replacement clears raw actor state; prior-session accepted
booleans are not reused. Keep current window plus one retained parent window, previews max two
per root and nonrecursive. Mutation receipts cap 128; unresolved records count toward existing
32-operation admission limit and are never evicted. No per-preview detail fetch.

### Validation and error matrix
- Missing/invalid optional like/action -> unknown, never zero/false; action 0/2 means unliked, 1 liked.
- Top row root must be zero when supplied; child root must match actual parent root. Invalid optional
  preview is omitted without breaking a valid parent; full rows/root retain strict aid/type/UID checks.
  Read-only nested previews may omit/null root: inherit the validated enclosing root only
  in that context. Explicit root conflicts, malformed IDs, aid/type/UID conflicts are still
  rejected; full thread rows still require actual root. Preview actions open the validated
  parent thread, never mutate the optional preview directly. Scan at most 10 source entries
  for two valid unique previews in source order; key Compose rows by parent/child rpid.
- Active identity/window/host lease and actual displayed row membership required before POST bytes.
- Code=0 confirms optimistic count/icon, explicit rejection rolls back; one global write at a time.
- Read stamps plus 30-second accepted receipt grace prevent stale reads from undoing feedback;
  retained parent snapshots never replace canonical votes. Accepted terminal state updates raw
  canonical observations too, so receipt eviction does not reveal an old parent-row value.
- A vote invalidates pre-write comment reads; if one was loading, resume the exact nextPage/offset
  after terminal completion only while its original visible window still owns it. Preserve loaded rows
  and scroll, and never resume a changed window.
- UNKNOWN keeps target locked and does not resend. Read only known /x/v2/reply/reply using real root
  and former sourcePage; only a fresh matching explicit action settles. Omission/moved/deleted row,
  missing action, opposite state or denial keeps uncertainty. Exceptional retry is GET only.

### Good / base / bad cases
Good: like a root in the thread, return to retained main list: same icon/count and prior scroll.
Base: no preview or count provided: show truthful thread entry / unknown count, no guessed children.
Bad: rapid account/video/host change or timeout: old completion cannot publish into new identity,
no duplicate POST and no inference that a missing hot-list row means write failure.

### Verification required
The original comment-vote slice used static review and a Windows `-SkipTests`
build. Regression checks should cover stale response stamps, parent restore,
capacity/eviction, UID/revision isolation and unknown target omission in the
parser, controller, cookie preflight and shared host UI. Hardware and protocol
acceptance remain separate from build success.

### Wrong / correct
Wrong: remember a like boolean inside each composable or copy a retained root snapshot into vote state.
Correct: all appearances derive from CommentVotes; cached row content only identifies the target.
Wrong: infer a failed POST from absence on a thread page and resend.
Correct: preserve uncertainty; retry reading the real target without resubmitting.


## Compact comment and favorite presentation (2026-10-28)
EngagementScreen owns local composerExpanded keyed by identity/window/mode. Default
is a single-line entry; input/reply expands the same editor. Collapse finishes/releases
its input connection and retains controller draft/reply target. Host pause collapses;
window replacement uses existing parent/draft restoration. Comment admission guards
also apply to queued keyboard commands. Back/refresh use semantic icon buttons, with
one top-level back action. Back explicitly disables its hover tooltip while retaining its accessible Chinese label; other icon hover labels remain. Enter never submits a comment.
EngagementEntry FAVORITES save/close sit at the upper-right. Save uses unchanged
idle/changed/loaded/loading/error/unknown gates and controller.favorite; closing
only dismisses the selector. No coin/like protocol or ledger changes. Both hosts
use these same composables; keyboard pose and panel registrations are unchanged.
