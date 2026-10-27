# Bilibili Recommendation Playback

## Scenario: Shared Recommendation and Playback Session

### 1. Scope / Trigger

Use this pattern when ViriViri loads Bilibili recommendations and plays a
selected item through the same process-scoped Media3 session in a 2D Horizon OS
window and an immersive Spatial panel.

### 2. Signatures

```kotlin
fun BilibiliPlaybackProvider.loadRecommendations(): List<Recommendation>
fun BilibiliPlaybackProvider.createMediaSource(videoId: String): MediaSource
fun ViriViriAppState.selectRecommendation(recommendation: Recommendation)
fun PlayerSession.beginOutputHandoff()
fun PlayerSession.attachImmersiveSurface(surface: Surface)
fun PlayerSession.attach2dSurface(surface: Surface)
```

### 3. Contracts

* Recommendations use `GET /x/web-interface/wbi/index/top/feed/rcmd` with the
  web-feed parameters. The response source is `data.item` and only a usable
  `bvid` becomes a `Recommendation`.
* Playback resolves `cid` with `/x/web-interface/view`, obtains public WBI key
  material from `/x/web-interface/nav`, then signs `/x/player/wbi/playurl`.
* The provider exposes only neutral `Recommendation` and Media3 `MediaSource`
  objects. UI code and Activities must not construct Bilibili URLs, parse DTOs,
  or sign requests.
* DASH video must select an AVC track and audio must select an MPEG-4 audio
  track. The DASH HTTP source includes the selected video page as `Referer` and
  a stable, non-credential user agent.
* Anonymous requests send no account Cookie, SESSDATA, access key, CSRF value,
  device identifier or playback heartbeat. Explicit authenticated sessions attach
  scoped cookies only to HTTPS Bilibili API requests (never media CDN headers).
  No credentials or login response bodies are logged. See bilibili-login.md.
* `ViriViriAppState` owns retryable playback resolution for the selected video.
  Selection and explicit retry share one source-resolution path. Starting either
  cancels the prior resolution job, increments a request ID, and bounds source
  resolution to 45 seconds. Only the latest request may set the existing
  `PlayerSession` MediaSource or publish its error; retry is disabled while
  resolution is active. A superseded job exits silently, while a current timeout
  settles to a readable retryable viewer error.
* Recommendation pagination advances web-feed `fresh_idx` and `brush` together
  from the loaded-result count. Search pagination advances the WBI-signed
  `page` parameter. Refresh or a new search cancels/invalidates earlier list
  requests; one current source may have at most one append request in flight.
  Append results are de-duplicated by `videoId`. A short page or page with no
  new IDs terminates pagination.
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
* The immersive Browse command records the current selected video ID, calls
  `returnToRecommendations()` so the existing `video_selector_panel` shows its
  shared list instead of the Viewer screen, then opens the core Browse canvas.
  An active `ImmersiveBrowseSession` returns the canvas to Playback after any
  explicit recommendation selection, including a selection of the currently
  playing video. Its `Back to playback` action is a neutral AppState command;
  the Spatial Activity alone maps it to the core Playback canvas. The app state
  remains the only owner of the subsequent media-source request and player
  update.

### 4. Validation & Error Matrix

| Condition | Required behavior |
| --- | --- |
| Recommendation HTTP/API/JSON failure | Keep the browse UI alive and display a recoverable error. |
| Missing `bvid` or incomplete recommendation item | Skip the item without failing the full list. |
| Duplicate item in a later feed/search page | Retain first occurrence and do not reinsert the video. |
| Later page HTTP/API/JSON failure | Preserve already loaded items, end append loading, and show a recoverable inline error. |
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
* A future local-history repository must remain outside the Player, panel, UI,
  and provider. Bilibili history synchronization is a later explicit-login,
  opt-in feature; anonymous playback must not send history reports, heartbeats,
  cookies, SESSDATA, CSRF values, access tokens, or device identifiers.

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
Button(onClick = { appState.selectRecommendation(video) }) { /* ... */ }
```

`ViriViriAppState` delegates parsing to the provider and updates the shared
viewer state while the active host manages only its output Surface.

## Multipart playback and right Context rail (2026-10-23)

### 1. Scope / Trigger
Context parts/UGC collection/current-BV related videos. No automatic queue takeover.

### 2. Signatures
BilibiliPlaybackProvider.createMediaSource(videoId, quality, contentId: Long? = null)
BilibiliPlaybackProvider.danmakuContentId(videoId, contentId: Long? = null)
Internal loadVideoContext(videoId), loadRelatedVideos(videoId).
AppState.selectContextPart(contentId), selectContextVideo(video), retryVideoContext().

### 3. Contracts
view.data.pages -> VideoPart(cid, page, part, duration); invalid cid skipped.
view.data.ugc_season.sections[].episodes -> ordered collection sections/videos.
archive/related?bvid -> related list; skip current BV and deduplicate BV.
Explicit positive cid bypasses first-page cid resolution for media and danmaku.
Selection retains cid across quality/retry. DanmakuOverlay runtime keys on BV+cid.
Context state is separate from center browse state. Part/context selection must
preserve browse return target and scroll. Separate detail/related jobs and errors;
request generation + currently selected BV gate completion after cancellation.

### 4. Validation / Error Matrix
Empty/single-P with no collection video rows -> default directly to related videos,
not fake collection items. Missing BV/cid -> skip row. VideoContextState.detailsLoaded
starts false on a new BV and becomes true only with a gated successful detail result;
retain it and the payload during same-BV retries. Never infer empty from initial loading,
errors, a collection title alone or a mismatched BV. ImmersiveRightPanel derives the
default from parts.size > 1 or sections.any { videos.isNotEmpty() }; explicit per-BV
tabSelection wins. New BV resets the preference. Related loading/empty/error/retry
and existing browse/playback return remain unchanged. Pancake Viewer has no right rail;
do not add a second context host or player for this behavior.
Detail failure -> retryable details error; related result remains usable and vice versa.
Late A result after B selection or A/B/A -> ignore stale generation even if BV matches.
User selects P2 -> video and danmaku use P2 cid, not merely highlighted title.

### 5. Good / Base / Bad Cases
Good: explicit P2 selection changes immutable cid, source and overlay runtime.
Base: HTTP412 shown as a detail error, not successful empty data.
Bad: all parts call createMediaSource(BV) with no cid or reuse P1 overlay runtime.

### 6. Tests Required
VideoContextTest covers part order/dedup/invalid cid, section order and episode
cid, immutable part selection metadata/URL and first-part highlighting/empty data.
Headset checks still required for source content, input, scrolling, thumbnail and menus.

### 7. Wrong vs Correct
Wrong: select a P2 row but resolveContentId(BV) unconditionally chooses P1.
Correct: retain Recommendation.contentId, pass to media/danmaku provider methods,
and include it in the overlay remember key. Do not create a second player.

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
6. Verification: this task forbids automated tests and devices. Static trace +
   Windows -SkipTests build only; user must accept real/empty/failure/long text,
   quick switching and dual-host return. Build is not data/UI acceptance.
7. Wrong: fixed no-description placeholder or independent host fetch. Correct:
   one shared identity-guarded detail source and VideoDescription in both hosts.
