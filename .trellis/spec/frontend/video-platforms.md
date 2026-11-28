# Video Platform Boundary

## Scope / Trigger

Use this spec when adding a video service, changing content IDs, search/pagination,
playback-source parsing, danmaku loading or platform capability admission. This is
a compiled adapter boundary, not a runtime code plugin or a theme renderer.

## Contracts

- `VideoPlatform` owns a stable descriptor and all service-specific transport,
  endpoint, signing, DTO and error mapping. The app chooses one platform for a
  process lifetime. Host switching does not change platforms or construct another
  player.
- `MediaIdentity(platformId, videoId, partId)` and `CreatorIdentity` carry opaque
  strings. Never parse a shared key as a BV/CID/UID, deduplicate by raw video ID,
  or use a display name as identity. Bilibili converts numeric IDs inside its
  adapter. Optional old `Recommendation.contentId`/`authorUid` fields are legacy
  metadata, not a cross-platform identity contract.
- Providers explicitly populate `Recommendation.platformId`. Supply opaque
  `partId`/`creatorId` when known; a whole video or no public creator may use null.
  Never derive either from legacy `contentId`/`authorUid`. The old Bilibili
  constructor default exists for compatibility; consumers reject returned
  identities from a different selected platform.
- `VideoPageRequest.cursor` is opaque to state/UI. A null cursor starts a query;
  `VideoPage.nextCursor == null` ends it. Only the provider maps cursors to
  Bilibili `fresh_idx`/`brush`/`page`. A new query invalidates earlier responses;
  duplicate-only pages cannot cause infinite load-more loops. Reject repeated or
  previously visited next cursors. Fresh cursors with empty/duplicate content
  pause automatic prefetch but preserve explicit continuation; request failures
  require explicit retry. Never substitute page length for the cursor.
- `VideoListFilterState` is semantic input. Bilibili `order` values and playback
  `qn` values stay at the Bilibili boundary. Local list filtering and remote
  search translation are distinct operations.
- `PlaybackSource.Progressive` and `PlaybackSource.Merged` are pure descriptions.
  The Android host creates Media3 sources for the existing `PlayerSession`.
  Local asset URIs are valid; they must not be forced through an HTTP-only
  factory. Bilibili API session cookies must never propagate to media/image
  requests. Any future scoped media authorization is adapter-owned, not implicit
  account-header forwarding; credentials and signed source descriptions must not
  be logged.
- A playback intent generation is not an applied player-source generation. Record
  the full identity/generation only after the existing player's source is set;
  pending/failed intents cannot load or render new-media danmaku on the old clock.
  Overlay keys must change when an applied request becomes ready; remembering a
  null source only by intent identity/generation is unsafe.
- Blocking operations with a UI deadline use an app-lifetime worker and await
  its result separately. `withTimeout { withContext(IO) { blocking() } }` still
  waits for an uninterruptible child. Cancel workers on timeout/new selection,
  reject late results, and create Android sources only after current-request
  admission. Do not claim arbitrary adapter I/O has been forcibly stopped;
  retain transport-level timeouts.
- Optional features are capabilities, not proof that an implementation exists.
  UI and command/network admission both check support. Unsupported content
  operations fail explicitly; an unavailable platform never falls back to
  Bilibili. Recommendation/search lists, details/related and danmaku windows
  distinguish empty success from unsupported or failed requests. Hot keywords
  retain their legacy best-effort default/previous-value policy. Bilibili feed
  and creator upload rows retain legacy non-object skipping; strict row-schema
  validation in this slice covers search/related, not every legacy list.
- Bilibili account, WebView login and interaction controllers remain a separately
  composed legacy add-on. Do not call their constructors for other platforms:
  account construction itself restores storage and may issue requests. This
  stage does not define a generic multi-platform login/CSRF/interaction protocol.
- Public creator browsing is `CreatorProfileProvider`, separate from account
  identity. Cache keys and retained upload windows include creator platform.
  Retain at most three creators, five 30-item pages per creator and 128 opaque
  cursor bookmarks including the null first-page cursor. Reject self-loops and
  non-adjacent cycles within retained bookmarks before committing a response;
  legitimate backward navigation may reuse its immediate successor. Creator
  loading is explicit, not automatic prefetch; fresh empty/duplicate pages do
  not imply termination. Errors/pauses offer both original-page retry and an
  independent first-page reset. Keep old pages/bookmarks until reset succeeds,
  then replace them and invalidate the old window/view revision. Released
  bookmark history offers return-to-first, not an unlimited cycle-detection
  guarantee. Profile/uploads share the blocking-operation deadline helper and
  retain creator/session/upload-request late-result guards.

## Danmaku Time Windows

`DanmakuDataSource` binds one media identity and exposes `windowDurationMs` and
`loadWindow(startMs, endExclusiveMs)`. The duration is stable, within 100 ms to
one hour; the lower bound matches the bucket resolution and bounds render-side
load admission. Window bounds are aligned, absolute milliseconds and
half-open. Creating a source does not do network I/O. Loading runs on a worker.

The generic `DanmakuStreamSource` must not know a CID, seg.so, the Bilibili protobuf
parser or the six-minute protocol boundary. Bilibili alone translates windows to
1-based segment indices and lazily resolves the CID. A second adapter must work
with a different window duration and nonnumeric part IDs without runtime edits.

Retain a shared data/measurement source and a separate scheduler per canvas.
Seeking must request the containing window, prefetch near a boundary, and rebuild
only that canvas's active lanes. Closing a source invalidates late loads. Only a
visible playing canvas can trigger recovery of the current window. Recover a
failed load after backoff or supersede an overdue started load, with at most
five attempts for a window. Preserve successful empty windows and queued work.
Only the current attempt may publish its result. Use the media playhead to
schedule events and a separate monotonic flight clock to move visible text.
Playback speed changes emission timing in real time, while the flight speed of
already emitted text stays the same. Stop the flight clock while paused or
buffering.

## Danmaku Track Admission

The 100 ms bucket is an event index, not a release cadence. Compare the event's
original timestamp to the media position before trying to place it. Use the
flight clock for track occupancy, and never queue an event past its due tick
just because no track could accept it.

`DanmakuGroupDispatcher` chooses the eligible output group and then its first
safe track. Screen and headset use the full logical track set; the side rails
partition it, alternate preference, and try the opposite rail if needed.
Side-mode fixed comments remain on the screen. Group membership is a partition,
not a request to duplicate, reset, or retime an active event.

In each scrolling track the newest item must clear the entry edge, and an
incoming faster item must stay behind until the predecessor exits. See the
[PiliPlus renderer's pinned track check](https://github.com/bggRGjQaUbCoE/canvas_danmaku/blob/435063d093bdc0dde70616a2c30552411c9e13e0/lib/danmaku_screen.dart#L394-L415).
Compare painted widths (including stroke); do not reserve a rolling track for
the full crossing time. Keep the renderer's minimum track width relative to
glyph scale consistent with admission, including on narrow canvases and mode
switches. Fixed tracks still require the full dwell interval. Production drops
surplus due items, with a rolling active-item ceiling independent of fixed
items. Test short reuse, a long catching-up follower, a dense time sequence, and
side fallback/mode transitions against the production runtime.

## Startup Configuration

The packaged JSON selects an already registered platform ID. It is not an
endpoint/Cookie/class-name injection mechanism. Reject unknown versions, duplicate
or unknown keys, wrong types, malformed encoding, extra trailing content and
oversized input before any platform factory runs. Default Bilibili selection is
explicit in the packaged configuration, not a fallback for missing/invalid data.

Factories are lazy: only the selected service and its permitted add-ons may be
created. Config changes require rebuilding/restarting this packaged-config stage;
there is no in-app editor or live platform/session hot swap.

## Verification

1. Run configuration/registry tests covering valid default/Fake selection,
   malformed and unknown input, and zero unselected factory invocations.
2. Exercise the production content session from Fake recommendations and search
   through details, part selection, source resolution and a real generic danmaku
   source. Assert no Bilibili factory/account initializer is invoked.
3. Cover cross-platform same-raw-ID and cross-part/stale-request rejection,
   pagination termination, capability rejection and empty success separately.
4. Keep Bilibili protocol/quality/part tests and canvas/seek tests. Use isolated
   fixtures or fake transport, never live account mutation.
5. Run `git diff --check`, component boundary verification and the Windows debug
   build script after one complete vertical slice. No APK installation/launch or
   headset writes without explicit current-turn authorization.

A JVM contract test and a packaged sample do not prove Quest decoding, rendering,
real Bilibili gateway compatibility or successful authenticated operations. State
those verification limits explicitly.
