# Static review — 2026-10-24

Acceptance target reviewed: stable creator/self UID -> shared profile -> bounded paged uploads -> existing PlayerSession -> originating UID/window/scroll on return, both hosts.

Read task PRD/check context, component/provider/account/Surface/profile specifications, protocol research, manual acceptance and implementation record. Inspected provider/profile/controller/avatar, creator metadata, app state, 2D Viewer overlay, immersive creator/center/canvas callbacks and runtime terminology diff. No automated tests, build, device action or account write was performed by the review agent.

Issues corrected:
1. New optional profile/creator/upload string mappings now inspect actual JSON strings through profileText. Explicit JSONObject.NULL stays missing, genuine string names remain intact, and jump_url=null no longer incorrectly excludes a usable BV upload. Optional numeric fields retain missing-vs-zero behavior.
2. Retained profile state was insufficient on 2D -> immersive when a selected video existed: Quiet Watch could hide center content. Initial scene visibility and host resume now select the existing Browse canvas for retained profile or its anonymous login route. Initialization avoids first applying Quiet Watch, whose existing callback closes account UI. No panel, scene object, output Surface or player lifecycle was added.

Verified by source inspection:
- Positive UID provenance is owner.mid, validated queried UID or authenticated account UID; profile response UID must match.
- Public card and WBI upload GETs stay in existing scoped provider transport; avatar/CDN loader has no account-cookie injection. No account/login protocol or interaction writes added.
- Independent profile/upload errors; generation invalidates old UID jobs, pending page stored per UID; request page advances separately from filtered videos. Deduped BV rows; three retained users, five 30-item pages each; explicit previous/more navigation across page-window boundaries.
- Avatar cache/publication maps bounded to 24 and semaphore to four workers; cancellation refcounts and request identity protect cleanup. Logical cancellation is immediate; underlying blocking networking remains bounded by existing HTTP timeouts.
- profileReturnUid restores playback origin even if another profile is opened meanwhile. 2D profile overlay retains Viewer/PlayerOutput composition. Uploads reuse startPlaybackResolution and PlayerSession; existing multipart/context paths preserve return target.
- User/author entries share UserProfileScreen/UserProfile model; account management separate. No edits/upload/private-message/follow controls. No comments/favorite/like/coin work.
- All edited source files inspected were LF; LF and UTF-8 without BOM preserved. Narrow diff reviewed. git diff --check passed after fixes. Added runtime-doc identifier components were checked with whole-word rg over required source/scene roots; results recorded in review handoff.

Limitations/pending acceptance:
- This is static source review, not executed behavior verification. Main owns Windows build -SkipTests and final artifact archive. Hardware/UI/network/account/handoff results all remain pending; see manual-acceptance.md.
- Retention is process-local. Evicted UID reloads; crossing the five-page window intentionally resets position, while ordinary append/back/host handoff retains it. API/signature/risk/permission failures are retryable and are not bypassed.
- Existing account subsystem, 3x controls and inherited device/codec behavior were not independently accepted by this patch.

Documentation result: 20 added inline identifier components matched whole-word source/scene search; missing: 0. Mermaid node labels/fence syntax are diagram syntax, not source identifiers.
