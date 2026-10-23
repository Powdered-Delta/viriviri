# Research: account engagement protocol

- **Query**: Offline current PiliPlus like, coin, favorite and text comment protocols and safe integration boundary.
- **Scope**: Internal application source and local reference source only; no network requests, credentials, device operations, tests or builds.
- **Date**: 2026-10-24
- **Acceptance target**: Persist one exact source-backed API map and uncertainty/retry guidance for the unified 2D/immersive implementation; change this research file only.

## Findings

### Files found

All PiliPlus paths below are relative to `D:/Workspace/_refs/PiliPlus/`.

| File | Evidence |
| --- | --- |
| `lib/http/api.dart:40-149,170-187,710` | Web action alternatives, active App endpoints, favorite/comment endpoints |
| `lib/http/video.dart:317-331,368-387,449-463,545-622` | Relation read; coin/like; text comment add/delete |
| `lib/http/fav.dart:633-653,709-747` | Favorite batch mutation and per-video folder membership |
| `lib/http/reply.dart:21-89` | Retained HTTP top/thread readers |
| `lib/utils/accounts/account_manager/account_mgr.dart:44-104` | Cookie scope versus App access-key/signing distinction |
| `lib/models_new/video/video_relation/data.dart` | `like`, `favorite` bool; `coin` number |
| `lib/pages/video/introduction/ugc/widgets/triple_mixin.dart:24-58` | Copyright and donated-count coin cap |
| `lib/models_new/fav/fav_folder/list.dart` | Folder `id`, `mid`, `title`, `fav_state`, `media_count` |
| `lib/models_new/reply/{data,cursor,pagination_reply,reply,control}.dart` | Comment records, pinned records, cursor and input-disabled metadata |
| `lib/models_new/reply2reply/{data,page}.dart` | Thread root/list and `page.num,size,count` |
| `lib/pages/video/reply/controller.dart:47-54` | Current video comment UI actually uses gRPC, not retained HTTP helper |
| `lib/pages/common/reply_controller.dart:130-160` | Root/reply composer and closed-comment gating |
| `lib/pages/video/reply_new/view.dart:384-410` | Post response use, actual root/parent and optional mentions |

Application boundary: `app/src/main/java/com/m0e_n00b/viriviri/BilibiliAccountController.kt:25-66,205-213`, `BilibiliSession.kt:20-82`, `BilibiliPlaybackProvider.kt:355,449,476-505`, `BilibiliLoginApi.kt:155-184`.

### Exact minimal API plan

Use `https://api.bilibili.com` only. All POSTs are UTF-8 form URL encoded; send scoped captured account cookies, `csrf` taken from the captured session's `bili_jct` for the exact API origin/path, and existing appropriate HTTPS Origin/Referer. Never put cookie/CSRF/access-key into UI state, logs or exception text. Anonymous reads stay cookie-free. No POST has been executed for this research.

1. Resolve the selected BV through the existing `/x/web-interface/view?bvid=...` provider flow and keep returned positive `aid`, matching `bvid`, `copyright` and owner UID. Do not infer aid/UID from visible text or generate IDs. A video page's `cid` is NOT comment/favorite/coin subject `aid`. Scope operations to captured `(bvid, aid, account UID, session revision)`.
2. Read `/x/web-interface/archive/relation?aid=<aid>&bvid=<BV>` using that captured account. PiliPlus `videoRelation` is unsigned cookie-authenticated. Data is `like: Boolean`, `coin: number of coins already donated by this account`, `favorite: Boolean`. Missing fields are unknown; do not coerce to false/zero. This single request is a better source than separate historical has-like/has-coins endpoints that are only commented in `api.dart`.
3. Like web POST `/x/web-interface/archive/like`: `aid=<aid>`, `like=1` for selected liked, `like=2` for selected unliked, `csrf`. This is the cookie API explicitly documented in the reference, not its active App path. Read relation after uncertain/error/success reconciliation as appropriate.
4. Coin web POST `/x/web-interface/coin/add`: `aid=<aid>`, `multiply=1|2`, **`select_like=0`**, `csrf`. Reference method defaults `selectLike=0`; do not silently select `1` or implement three-in-one. UI amount is additional donation, not new total. Reference cap: `copyright==2` (repost) has total cap 1; otherwise reference treats it as cap 2. With verified original/repost metadata, amount options must be positive and <= cap minus actual `relation.coin`; if metadata/state is missing, expose unknown/error and reload rather than invent remaining allowance. Server remains authoritative for balance, own-video restrictions and changing limits. Never automatically retry coin POST.
5. Favorite chooser GET `/x/v3/fav/folder/created/list-all?up_mid=<captured UID>&rid=<aid>&type=2`. Parse actual folder list and `fav_state==1`; folder mutation ID is `id`, not `fid`. Preserve membership baseline separately from current selection. Membership absent/unparseable is unknown, not automatically unselected.
6. Favorite POST **active reference path** `/x/v3/fav/resource/batch-deal`: `resources=<aid>:2`, `add_media_ids=<comma joined newly selected IDs>`, `del_media_ids=<comma joined newly cleared IDs>`, `csrf`. No-op diff sends nothing. Avoid accidentally applying legacy `/deal` fields (`rid,type`) to batch-deal. Re-read membership after mutation; do not claim all intended selections saved if server result/read is ambiguous. No folder create/delete, unfav-all, default-folder auto-save, or unrelated resources.
7. Top comments, `type=1` for ordinary video and `oid=aid`:
   - Retained authenticated HTTP helper: GET `/x/v2/reply?oid=<aid>&type=1&sort=1&pn=<page>&ps=20`; sort 1 is hot, sort 0 is time. Page starts 1. Parse actual `replies` plus pinned `top`/`top_replies` where returned, deduplicate by `rpid`.
   - Retained anonymous helper: GET `/x/v2/reply/main?oid=<aid>&type=1&mode=3&pagination_str=<URL encoded JSON {"offset":"..."}>`. Initial offset empty; subsequent exact `cursor.pagination_reply.next_offset`, stop on `cursor.is_end`. `mode=3` is hot, mode=2 time in helper. Use JSON serialization, not manual quote replacement.
   - These are existing unsigned HTTP paths in current source, not claims of live server acceptance. Current video controller uses App/gRPC. No `/wbi/reply` endpoint occurs in these helpers. Existing project WBI machinery can be reused only with an evidenced signed contract; do not invent WBI signatures, make up cursor offsets or fall back across endpoint families on risk errors. A denied endpoint is a readable failure.
8. Thread GET `/x/v2/reply/reply?oid=<aid>&type=1&root=<top-level rpid>&pn=<page>&sort=1`; helper adds `csrf` for authenticated read. Starts page 1. Response has `root`, `replies`, `page.num,size,count`; honor returned size/count and preserve exact failed page. A preview `replies` array embedded on a root is not the complete thread or an independent page. Keep root and thread IDs tied to the same aid/session.
9. Post root text `/x/v2/reply/add`: `type=1`, `oid=<aid>`, `message=<text>`, `csrf`; omit root/parent (helper omits zeros). Post a reply: same plus `root=<top-level rpid>`, `parent=<actual target rpid>`; replying to the root sets both equal to root rpid, replying to a child keeps root and uses child's rpid as parent. Never set root=child rpid. Reference comment documents max 1000 characters; trim/validate nonblank and bound input without splitting surrogate pairs. No pictures, dynamic sync, mentions or extra writes required for plain text. `code=0` indicates accepted request; parse actual `data.reply`/`rpid` where available. It is not proof of public visibility or moderation clearance.
10. Delete own text `/x/v2/reply/del`: `type=1`, `oid=<aid>`, `rpid=<actual target>`, `csrf`. Expose only when actual reply `mid`/`member.mid` matches captured current UID and metadata belongs to aid/type. Reject conflicting/missing ownership data; no nickname comparison or uploader/moderator deletion privilege extension. Deliberate product confirmation should identify target; revalidate identity on submit. Reference generic relogin error for every nonzero delete code is not reliable classification.

### Response and retry semantics

- Require actual numeric `code` and valid expected response structure. HTTP 200 alone is not success; missing/malformed code is not 0. Reference generally treats only `code==0` as success and otherwise forwards server message; it does not contain a full authoritative code table for coin/favorite/comments.
- Existing application confirms `-101` means unauthenticated. Local reference `lib/http/error_msg.dart` explicitly labels `-352` risk validation failure. Reference comment composer treats `12061` and `12002` as blocked-comment cases and displays the API message. Exact distinctions, all coin error codes and current rate limits were NOT established offline; do not assign fabricated meanings. Preserve bounded code plus sanitized message; do not log raw body.
- CSRF rejection, forbidden/risk, insufficient coins, cap exceeded, deleted/closed subject, unavailable endpoint, denied ownership and unsupported media are real failures; do not claim success or generate bypass/fingerprint fields. Never copy reference antifraud integrations, buvid activation, random fingerprint payloads or dynamic repost behavior.
- Network timeout/disconnection/response parse failure after POST dispatch is **unknown outcome**, not failure-to-send. For coin and comment add, no automatic repeat, coroutine retry, endpoint fallback or SDK retry interceptor. Do not offer an ordinary retry that resends unknown non-idempotent work. Offer read-refresh/check and clearly retain uncertainty; matching text is not a reliable deduplication key.
- Like/favorite/delete should still reconcile reads after unknown outcome before a new deliberate action. Even target-state APIs can have rate limits or unexpected side effects; do not generalize mathematical idempotence into automatic POST replay.
- Post `code=0` without parseable returned comment is accepted but comment display unavailable; read refresh, never repost. A newly submitted comment absent from hot list is not proof it failed. Moderation/pending/visibility cannot be proven by successful posting or one read.
- Cancelled IO may still reach server. Lock each action before launch, capture immutable session/video then dispatch once, invalidate UI on account/video/host changes, and discard old results. Lock release must not unlock a new scope's operation. Reads may retry the exact cursor/page explicitly; retain loaded content on failure and bound retained top/thread/folder state.

### Existing session/provider boundary

`BilibiliAccountController` owns live cookies and encrypted persistence; existing `cookieHeader(url)` resolves mutable current session at call time. That is unsuitable inside a delayed write captured for an earlier account. Add only a small explicit immutable snapshot/revision interface at this boundary, with copy of `BilibiliCookies`, verified UID and a session revision changed on login/restore/logout. Session revision must not reuse login form generation, since editing/cancelling a form is not the same event as account change. Acquire snapshot at click and verify still current before dispatch/publication.

`BilibiliCookies.header(url)` already checks HTTPS Bilibili origin, host/domain/path/expiry and orders narrower paths first; `copy()` is available. CSRF extraction must use this scope rather than reading all stored entries or preferences. Do not touch encrypted vault contents during development. Existing anonymous provider transport has read-only GET methods and supports scoped injected headers; keep account interaction API calls in provider/account-owned code, never Compose. Account CDN images/player surfaces remain cookie-free and unchanged.

### Related specs

- `.trellis/spec/frontend/bilibili-login.md`: session scope, vault, existing login and risk boundary.
- `.trellis/spec/frontend/bilibili-recommendation-playback.md`: provider/UI separation and inherited player ownership.
- `.trellis/spec/frontend/user-profile-avatar.md`: captured callback leases, real UID and playback return preservation.
- `.trellis/tasks/10-24-account-engagement/prd.md`: explicit prohibition on actual writes/tests/device operations during this work.

## Caveats / Not found

No live read or write acceptance has been asserted. No public documentation was needed or consulted. Active PiliPlus App video action implementations use `app.bilibili.com/x/v2/view/like` (`like=1|0`) and `/x/v2/view/coin/add`; account interceptor injects access_key and AppSign. Current application's persistent session is cookie-based; using those active App methods without token support would not reproduce reference behavior. The documented web cookie variants deliberately avoid a login rewrite, but still require later owner manual acceptance. Current comment UI uses gRPC; retained HTTP helper support is evidence of implemented protocol, not proof current web server availability. Exact error-code tables, hard server text counting, moderation behavior and authoritative server rate limits remain unverified; surface them truthfully. Do not add account-token exchange, fingerprint/evasion or automatic fallback to make an endpoint appear successful.
## Supplemental parsing evidence

- Comment row fields come from `lib/models_new/reply/reply.dart:95-143`: actual `rpid`, `oid`, `type`, `mid`, `root`, `parent`, `count`, `rcount`, `ctime` (epoch seconds), `like`, `state`, `invisible`, nested `member`, `content`, and embedded preview `replies`. Preserve missing numeric values as missing; `count` and `rcount` are separate upstream fields and the source does not establish an interchangeable semantic. Use actual root child count without inventing totals from preview length. `like` is the row like count; no comment-like action is in task scope.
- `member.dart:48-54` reads **string** `mid`, `uname`, `avatar`; `content.dart:20-25` reads `message`. Parse UID safely as integer; do not require string-vs-number JSON representation to match application arithmetic type. `ctime` can drive actual timestamp formatting. No fake avatar/name/count when absent.
- `top.dart` represents `top.upper`, `top.admin`, `top.vote`; `top.upper` is a full reply-shaped `Upper`. `data.top_replies` is another optional list. Validate reply shape and deduplicate all pinned/regular results by rpid; never count the same root twice.
- HTTP response-level `control.dart` includes `input_disable`, `root_input_text`, `child_input_text`, `giveup_input_text`, `show_text`; these should inform disabled composer and truthful server hint. Individual row `reply_control.dart` instead has presentation metadata (`time_desc`, `location`, etc.); do not confuse these objects. Current gRPC composer checks subject inputDisable and rootText. Neither implementation provides a complete documented meaning table for numeric reply `state` or a reliable public-visibility confirmation.
- `video.dart:580-595` treats a successful post whose `data.reply` cannot be converted as `Success(null)` and does not send again. `utils/request_utils.dart:257-279` maps actual returned `rpid`, `member.uname`, `member.avatar` into gRPC UI fields; it does not manufacture a posting receipt from the draft. For this app, parse returned identity when valid, otherwise show accepted/refresh-needed without a fabricated comment row.
- `lib/models_new/fav/fav_folder/data.dart` includes `count`, nullable `list`, `has_more`. If a supposedly all-folder response reports more or is truncated by application bounds, do not silently treat absent folders as unselected and delete them. Keep deltas strictly limited to actual loaded baseline folders and never claim a complete chooser unless its completeness was established. `common_intro_controller.dart:260-278` computes additions/deletions from the loaded membership baseline and sends `resources='$rid:$type'`.
- The retained HTTP root comment model does not parse legacy `data.page`; a Kotlin HTTP implementation may need to parse legacy page metadata itself and handle missing metadata honestly. Cursor metadata (`cursor.is_end`, `pagination_reply.next_offset`) belongs to `/reply/main`; do not derive authenticated legacy next page from that anonymous cursor. No current `/wbi/reply` implementation was found in the targeted HTTP/video paths.