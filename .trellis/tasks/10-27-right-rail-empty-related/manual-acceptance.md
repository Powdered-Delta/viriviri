# Right rail addition — user acceptance pending

P1 UX-007/003/005 have already passed user acceptance. Only this addition is pending.
The agent performs no device operations or account writes.

- [ ] Select a single-P video with no UGC collection: once details succeed, right rail directly shows related videos, without first choosing an empty tab.
- [ ] Select a multi-P video without a collection: normal collection default lists all valid parts.
- [ ] Select a single-P video with collection videos: normal collection default lists those videos; title-only/empty sections alone do not prevent fallback.
- [ ] Initial detail loading or failure stays loading/error with retry, never treated as a confirmed empty result. Successful retry chooses the appropriate default.
- [ ] Related results cover loading, empty, failure and retry. Same-BV retry does not switch back to empty collections while both requests reload.
- [ ] Explicit tab selection and each list scroll remain usable; switching to a different BV resets the preference and evaluates only its own successful details.
- [ ] Rapid A/B/A selection and pending retries do not let old results decide a new video's default or show old related rows.
- [ ] Play a related/collection video or part, preserve browse return/scroll, and go 2D -> immersive -> 2D -> immersive. No new rail or player in 2D; current video/context remains correct.
- [ ] User explicitly accepts this addition. Other P2/P3 remain stopped.
