# Direct-chain evidence

ImmersiveRightPanel is hosted only by SpatialVideoSampleActivity.mode_panel via Compose.
Pancake Viewer has shared selection/playback/details but no right-rail tab UI.

ViriViriAppState.loadVideoContext publishes a new BV with loadingDetails=true atomically;
only success clears loadingDetails without detailsError. Errors set detailsError; every
completion checks contextRequests generation and selected BV. A new detailsLoaded flag
starts false for each BV and becomes true only on a gated successful detail response.
Same-BV retry retains that provenance and its previous detail payload. This avoids
switching back to an empty collection tab while related retry reloads both requests,
or if that later detail retry fails. Initial pending/error is never treated as empty.
No description sentinel or assumptions about related results are needed.

Current collection UI shows parts only when size > 1. parseVideoContext filters invalid
cid, missing BV and empty collection sections. Use sections.any { videos.isNotEmpty() }
to match actual rows and handle any future empty section safely. A collectionTitle alone
is not playable content. One parsed part is not a selectable multi-P section.

Tab preference was global rememberSaveable(0), so B could inherit A's selected tab.
Use nullable per-BV saved preference: explicit user choice wins, otherwise derive the
successful-empty default synchronously. This avoids a transient empty tab frame and
side-effect driven selection loops; a delayed A snapshot cannot choose B's default.
Keep separate existing per-BV LazyListState and all related loading/error/retry/empty rows.
No request dispatch, scene transforms, materials or output ownership changed.
