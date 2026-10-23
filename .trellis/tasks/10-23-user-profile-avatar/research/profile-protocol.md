# Profile protocol research

Research date: 2026-10-23. Current local PiliPlus source inspection plus anonymous public GET probes only; no credentials, device operations, automated tests or account writes.

## Current reference

- `D:/Workspace/_refs/PiliPlus/lib/http/member.dart`: `memberCardInfo`, `memberInfo`, `searchArchive`, `spaceArchive`.
- `D:/Workspace/_refs/PiliPlus/lib/http/api.dart`: `/x/web-interface/card`, `/x/space/wbi/acc/info`, `/x/space/wbi/arc/search`.
- `lib/models_new/member_card_info/{data,card}.dart` under reference: profile response.
- `lib/models_new/member/search_archive/{data,list,vlist,page}.dart`: web submissions.
- `lib/utils/wbi_sign.dart`: nav WBI key derivation, sorted parameters, wts timestamp and MD5.

## Profile read

Current PiliPlus uses unsigned GET `/x/web-interface/card?mid=<UID>&photo=false`. Anonymous UID 2 probe succeeded with code 0. Verified fields: `data.card.mid` is string `2`; `name`, `face`, `sign` are real nickname, avatar and introduction; `level_info.current_level` was 6; `Official` had role/title/desc/type, type 0 and a real title; outer `data.archive_count` was 44 and `data.follower` was present. UID must be stable numeric identity, never guessed from nickname. Normalize card.mid and ensure it equals requested UID.

`Official.type=-1` denotes unverified. Hide missing certification fields. Preserve null versus zero: zero followers/submissions and level 0 can be real; absent/null fields must not become invented zero from JSON opt defaults. Empty introduction can use a neutral placeholder. The legacy `official_verify` object has a different shape from `Official`.

The richer acc/info endpoint is unnecessary here. PiliPlus memberInfo/searchArchive also include random dm_img fingerprint parameters; do not copy/invent them or bypass any access/risk response.

## Submission read

Reuse existing provider nav WBI/BilibiliWbi signer. Anonymous probe succeeded, code 0, with exactly these signed query parameters and no cookies/fingerprint parameters:

```text
mid=2
pn=1
ps=20
tid=0
order=pubdate
platform=web
web_location=333.1387
wts=<current seconds>
w_rid=<existing WBI signature>
```

Endpoint `/x/space/wbi/arc/search`. Headers `Origin: https://space.bilibili.com`, `Referer: https://space.bilibili.com/2`, regular browser User-Agent. `data.page` returned `{pn:1,ps:20,count:43}`. This differs from profile archive_count 44: use submission page.count for pagination.

`data.list.vlist[]` fields: `bvid`, actual owner `mid`, display `author`, `pic`, `title`, `length` colon duration (probe 00:22), numeric `play`, epoch `created`. Probe pic was http://i2.hdslb.com/...; normalize supported image URLs to HTTPS using existing loader policy. Missing or blank BVID must be skipped. Zero play is valid. Preserve known access hints `is_charging_arc`, `is_lesson_video`, `is_pay`, `jump_url` through existing playback resolution; never bypass restrictions.

Advance requested page independently from filtered/deduped item count; dedupe BVID. Use response count and progress to decide end; zero count means valid empty. Nonzero API code means failure/retry, not empty success. No repeated probing to evade risk controls.

## Existing project boundary

`app/src/main/java/com/m0e_n00b/viriviri/BilibiliPlaybackProvider.kt` owns nav WBI signing, private GET transport and account-owner `sessionCookieHeader(url)` callback. GET disables redirects and disconnects in finally. Keep profile reads in this boundary; never attach account cookies to avatar/CDN/media requests. Existing HTTP limits are 15-second connect/read; generation invalidation or cancellation must prevent switched-user stale results even when old blocking transport still finishes.

`BilibiliSession.kt` limits cookies by HTTPS bilibili.com host/path/expiry and encrypts persisted material. Do not change account protocol or expose cookies in profile models/logs.

Anonymous public API success is only protocol evidence at research time, not proof of device interaction, logged-in behavior or future availability.
