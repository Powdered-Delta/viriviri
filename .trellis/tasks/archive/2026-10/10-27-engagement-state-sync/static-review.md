# Static review — UX-011

- Source inspection only. No automated tests, real API calls or device operations.
- Verified local PiliPlus actionLikeVideo / onPayCoin / TripleMixin / coinVideo / coinWithLike default.
- Validated matching BV view before reference cap fallback; exact numeric copyright handles integral numeric representations. Displayed copyright remains nullable.
- Like optimism rolls back on explicit rejection; code=0 updates only touched fields. Coin response false never fabricates like success; without option no extra like POST.
- Only current identity applies aggregate deltas. Read tokens canceled before POST; pending writes continue through host changes. Re-entry read waits for same-video pending, old completion triggers fresh read instead of publishing old payload.
- Confirmed receipt key actor/aid, 16 entries; reversible likes grace 30 seconds; accepted coin counts monotonic. Unknown coin target uses actual server response, not merged receipt, before clearing unknown. Unknown like invalidates an earlier like receipt so a new outcome cannot be hidden.
- Comment/favorite callbacks retain protocol and ownership; mutation helper merges only action fields. No comment controls, scene, output Surface, account protocol or playback branch changes.
- LF endings preserved. Details retry is available even if no aid/lease was obtained, with current-video/route/RESUMED admission; amount re-clamps after fresh state.
- Remaining acceptance requires user account / headset, including previously affected videos, server read latency and select_like response behavior.
- Final protocol-type review: missing/null optional like feedback uses reference behavior, explicit false is honored, malformed non-Boolean feedback cannot fabricate a successful like. Final HEAD build covers this guard.
