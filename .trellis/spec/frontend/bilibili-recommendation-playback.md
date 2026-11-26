# Bilibili Recommendation Playback

## Scenario: Shared Recommendation and Playback Session

### 1. Scope / Trigger

Use this pattern when ViriViri loads Bilibili recommendations and plays a
selected item through the same process-scoped Media3 session in a 2D Horizon OS
window and an immersive Spatial panel.

### 2. Signatures

```kotlin
fun VideoPlatform.loadRecommendations(request: VideoPageRequest): VideoPage
fun VideoPlatform.resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource
fun BilibiliPlaybackProvider.loadRecommendations(freshIndex: Int, pageSize: Int): List<Recommendation>
fun BilibiliPlaybackProvider.resolvePlaybackSource(videoId: String, quality: PlaybackQuality, contentId: Long?): PlaybackSource
fun ViriViriAppState.selectRecommendation(recommendation: Recommendation, scrollPosition: ListScrollPosition): Boolean
fun PlayerSession.beginOutputHandoff(to2d: Boolean)
fun PlayerSession.attachImmersiveSurface(surface: Surface)
fun PlayerSession.attach2dSurface(surface: Surface)
```

### 3. Contracts

* Recommendations use `GET /x/web-interface/wbi/index/top/feed/rcmd` with the
  web-feed parameters. The response source is `data.item` and only a usable
  `bvid` becomes a `Recommendation`.
* Playback resolves `cid` with `/x/web-interface/view`, obtains public WBI key
  material from `/x/web-interface/nav`, then signs `/x/player/wbi/playurl`.
* The app consumes neutral cards/pages and a pure `PlaybackSource` through
  `BilibiliVideoPlatform` and `PlatformContentSession`. `PlatformMediaSourceFactory`
  builds Media3 sources for the existing player; the protocol provider does not
  create a player or Surface. UI and Activities must not construct Bilibili URLs,
  parse DTOs, or sign requests.
* DASH video must select an AVC track and audio must select an MPEG-4 audio
  track. The returned stream descriptions include the selected video page as
  `Referer` and a stable, non-credential user agent.
* Anonymous requests send no account Cookie, SESSDATA, access key, CSRF value,
  device identifier or playback heartbeat. Explicit authenticated sessions attach
  scoped cookies only to HTTPS Bilibili API requests (never media CDN headers).
  No credentials or login response bodies are logged. See bilibili-login.md.
* `ViriViriAppState` owns retryable playback resolution for the selected media.
  Selection and explicit retry share one description-resolution path. Starting
  either cancels the prior await, increments the request generation, and waits
  at most 45 seconds through `awaitPlatformOperation`. A sibling app-lifetime IO
  worker cannot hold this deadline open even if adapter code is uninterruptible;
  such work may finish later, but its description cannot be admitted. Only a
  timely, current request may build/set the existing `PlayerSession` source or
  publish its error. A superseded request exits silently; a current timeout is
  retryable. Applied identity/generation is recorded after successful player
  source assignment, never merely because a new intent started.
* `BilibiliVideoPlatform` interprets query/page-size-scoped opaque cursors. It
  advances feed `fresh_idx`/`brush` one step per response. A short feed page can continue;
  an empty raw feed or explicit end marker terminates. Search `page` retains its separate
  short-page termination policy. Common state consumes only `VideoPage.nextCursor`: null is terminal,
  and short pages from another platform can continue. Refresh/new search
  invalidates old requests; one append may be in flight. Deduplicate by full
  `MediaIdentity`, reject repeated/visited cursors, and pause automatic append
  on fresh-cursor pages with no new identity while allowing explicit continue.
  Failed requests require explicit retry instead of repeated near-end loading.
* `Recommendation.coverUrl` is consumed only through the app-state-owned,
  bounded `ThumbnailRepository`. It normalizes protocol-relative/HTTP URLs to
  HTTPS and exposes loading, ready, and failed view states. Compose renders
  these states but must not make thumbnail HTTP requests or assemble API URLs.
* `Recommendation.access` is a presentation-neutral capability derived only
  from explicit public list fields. `is_chargeable_season=true` maps to
  `CHARGING_EXCLUSIVE` and renders the compact `充电` cover badge. `rights.elec`
  indicates that a creator accepts charging; it does not prove exclusive access
  and must not create the badge. Never infer an access badge from title text,
  author text, `playurl` structure, a missing DASH response, or a playback
  error.
* The immersive Browse command records the current selected video ID and shows
  the shared list in `center_content_panel` through the Browse canvas. In the
  cockpit, the host also projects Browse into the video-list Dock selection.
  An accepted recommendation selection closes the center list, including
  explicit selection of the currently playing item. The app state owns the
  media-source request and player update.

### 4. Validation & Error Matrix

| Condition | Required behavior |
| --- | --- |
| Recommendation HTTP/API/JSON failure | Keep the browse UI alive and display a recoverable error. |
| Missing `bvid` or incomplete recommendation item | Skip the item without failing the full list. |
| Duplicate item with the same complete identity in a later feed/search page | Retain first occurrence; a distinct platform/part identity is not a duplicate. |
| Search/related missing required arrays, non-object rows or invalid status code | Report a protocol failure; no valid prefix or successful empty substitute. Recommendation feed/creator vlist row skipping and hot-search best-effort are intentionally retained. |
| Repeated/visited next cursor | Retain accepted unique items, clear continuation and expose reset/refresh recovery; do not request further pages or auto-loop. |
| Fresh cursor with no new media identity | Pause automatic prefetch and retain explicit continue; page length alone does not end generic pagination. |
| Later page HTTP/API/JSON failure | Preserve already loaded items, end append loading, and show an explicit retry action without automatic retry. |
| Missing/invalid/unavailable cover | Preserve fixed thumbnail geometry and display a loading or failure placeholder. |
| Public charging-exclusive list field | Render the non-interactive `充电` cover badge. Absence or `rights.elec` alone renders no badge. |
| Missing `cid`, WBI key, DASH object, AVC track, or MPEG-4 audio track | Enter viewer error state; do not replace the prior request's player source. For charging/restricted candidates, treat absent DASH as a possible access restriction, not proof of a decoder failure; capture only bounded result metadata and never attempt credential bypass or speculative MP4 fallback. |
| Retry selected playback resolution | Cancel the prior attempt, then re-run only the selected BV's existing source-resolution path. While resolving, reject another retry; stale retry/selection results cannot change player source or viewer error. |
| Current source resolution exceeds 45 seconds | Clear loading, display `Video source resolution timed out`, and enable existing Retry without changing the current player source. |
| A slower prior selection completes after a newer selection | Ignore the stale completion; a cancelled superseded attempt publishes no error. |
| 2D or immersive output changes | Capture position and play intent, then attach the target to the same player. |
| Old 2D Surface is destroyed after immersive attaches | Detach by identity only, then release the application-created Surface. |

### 5. Good / Base / Bad Cases

* Good: the app starts at recommendations, a selection updates the shared viewer
  state, and one player renders on the active 2D or immersive output.
* Base: an endpoint or codec is unavailable; the selected title remains visible
  with a user-readable error and the user can return to recommendations.
* Bad: an Activity creates another ExoPlayer, or a Composable requests a
  Bilibili endpoint directly.

### 6. Tests Required

* Unit test the WBI key permutation, invalid key data, sorted signing parameters,
  and forbidden-character removal.
* Unit test the recommendation endpoint contract so changes do not silently
  replace the verified web feed with another endpoint.
* Unit test stale selection completion, timeout error mapping, and
  current-surface-only detachment when those state helpers are extracted or changed.
* Device test initial recommendation/search pages, automatic next-page append,
  duplicate suppression, cover success/failure placeholders, item selection,
  viewer playback-resolution error and Retry behavior, return to browse, both
  directions of 2D/immersive playback handoff, and retained playback position.
* `LocalWatchHistory` shares on-device history across the two hosts. Bilibili
  records keep one row per platform and video identity. Existing duplicate rows
  compact to the most recently watched full part identity, position and
  completion status. Deleting a local row clears that video entry. Reopening it
  plays the retained part; ordinary part selection resumes only a matching part.
  Signed-in history pages may read and explicitly delete cloud history, with
  local/cloud reconciliation still matching the part. Playback does not report
  history or send heartbeats. Guest mode omits account credentials and skips
  recording the guest playback in local history.

### 7. Wrong vs Correct

#### Wrong

```kotlin
@Composable
fun RecommendationRow(video: Recommendation) {
    Button(onClick = { URL(video.videoUrl).readText() }) { /* ... */ }
}
```

The UI now owns an unstable protocol, bypasses errors, and cannot coordinate the
shared player session.

#### Correct

```kotlin
Button(onClick = { appState.selectRecommendation(video, scrollPosition) }) { /* ... */ }
```

`ViriViriAppState` delegates parsing to the provider and updates the shared
viewer state while the active host manages only its output Surface.

## Multipart playback and right Context rail (2026-10-23)

### 1. Scope / Trigger
Context parts/UGC collection/current-BV related videos. No automatic queue takeover.

### 2. Signatures
```kotlin
fun VideoPlatform.loadVideoContext(identity: MediaIdentity): VideoContextDetails
fun VideoPlatform.loadRelatedVideos(identity: MediaIdentity): List<Recommendation>
fun VideoPlatform.resolvePlaybackSource(identity: MediaIdentity, quality: PlaybackQuality): PlaybackSource
fun VideoPlatform.danmakuSource(identity: MediaIdentity): DanmakuDataSource
fun ViriViriAppState.selectContextPart(identity: MediaIdentity, expectedContext: MediaIdentity)
fun ViriViriAppState.selectContextVideo(video: Recommendation, expectedContext: MediaIdentity)
fun ViriViriAppState.retryVideoContext()
```
Bilibili translates a positive numeric `identity.partId` to the protocol CID;
`Recommendation.contentId` is retained only as optional legacy metadata.

### 3. Contracts
Bilibili `view.data.pages` produces ordered `VideoPart` rows with full identities,
page numbers and titles; invalid CIDs are skipped inside its parser.
`view.data.ugc_season.sections[].episodes` produces ordered collection rows.
`archive/related?bvid` skips the current BV and deduplicates complete identities;
non-object rows fail the entire required array before any prefix is published.
Explicit positive part CID bypasses first-page resolution for media and danmaku.
Selection retains the opaque part identity across quality/retry. Overlay admission
uses `appliedDanmakuRequest()` and a nullable `ContentPlaybackRequest`; only the
identity/generation actually assigned to the player may use its clock. A pending
or failed intent renders no new-media danmaku. The source and frame-clock remember
keys are the applied request, not bare BV/CID or latest intent.
Context state stays separate from browse state. Part/context selection preserves
browse return target and scroll. Separate detail/related requests retain their
errors, blocking deadlines, generation and complete selected-identity guards.

### 4. Validation / Error Matrix
For Bilibili, a successful empty/single-part result without collection rows defaults
to related videos when that capability exists. Other platforms first gate supported
tabs; missing details capability is not an empty detail response. `detailsLoaded`
starts false on a new identity and becomes true only with a gated success; retain
it and payload for same-identity retry. Never infer empty from initial loading,
errors, a collection title alone or mismatched identity. Explicit `tabSelection`
is remembered by complete identity and overrides the supported default. Related
loading/empty/error/retry and browse/playback return remain unchanged; Pancake
Viewer gets no second context host/player. A detail failure does not erase usable
related results, or vice versa. A/B/A late results are rejected even if BV matches.
P2 selection must resolve and display P2 content, not merely highlight its title.

### 5. Good / Base / Bad Cases
Good: P2 changes full media identity, source and the applied overlay request.
Base: HTTP 412 is a retryable detail failure, not successful empty data.
Bad: resolving every part as a whole BV, or loading new-media danmaku on the prior
player source while its replacement is still pending.

### 6. Tests Required
`VideoContextTest` covers part order/dedup/invalid CID, collection order and episode
identities, immutable part metadata/URL and first-part highlighting. Platform,
resolution and canvas tests cover full identity/applied generation and stale loads.
Headset checks remain required for content, input, scrolling, thumbnails and menus.

### 7. Wrong vs Correct
Wrong: a P2 selection unconditionally resolves the first CID or keys the overlay
only by the latest requested BV.
Correct: retain `MediaIdentity.partId`, translate it only at the Bilibili adapter,
and admit `DanmakuOverlayProps.playbackRequest` from the applied player request.
Do not create a second player or Surface.

## Shared video description (2026-10-27)

1. Scope: UX-005 plain description in immersive Detail and 2D Viewer.
2. Signatures: VideoContextDetails.description: String?, parseVideoContext,
   VideoDescription(app, palette), retryVideoContext().
3. Contract: validated /x/web-interface/view BV supplies desc_v2[].raw_text
   (mention type 2 gets @) with desc fallback. Null means not loaded; a fetched
   empty string means actually empty. UI requires matching selected/context BV.
   Retain existing request generation/cancellation and independent related state.
4. Errors: loading and failure/retry must not appear as empty; retry affects
   shared details, no new UI-owned API call. Superseded request cannot publish.
5. Cases: ordinary text renders, long text folds to five lines and expands in
   a bounded 240dp scroll; switching BV resets expansion and hides prior content.
6. Verification: the original 2026-10-27 description task used static tracing and
   a Windows `-SkipTests` build only. The later platform slice adds JVM regression
   and a full Windows build; neither proves real/empty/failure/long text or quick
   switching and dual-host UI acceptance on a headset.
7. Wrong: fixed no-description placeholder or independent host fetch. Correct:
   one shared identity-guarded detail source and VideoDescription in both hosts.
