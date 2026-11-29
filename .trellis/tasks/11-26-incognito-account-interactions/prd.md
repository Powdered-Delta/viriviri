# Private browsing with explicit account interactions

## Acceptance

- In both hosts, My shows the approved rose-pink Akarin bun without an asset
  background while private browsing is on. The regular avatar or fallback
  person icon returns when it is off.
- Private browsing sends no account cookies for ordinary requests, including
  search, video details, playback, profiles and public comment reading.
- Watch history stays on this device and is recorded in both hosts regardless
  of sign-in or incognito state. Keep existing records and respect the
  playback resume preference. Incognito shows only local history; recording
  and leaving incognito must not report or backfill history to Bilibili.
- Search history stays on this device and is shared by both hosts, regardless
  of sign-in or incognito state. Keep existing entries visible and record
  nonblank search submissions without waiting for results. Starting the app
  in incognito or changing accounts/modes must not reset the list. Automatic
  session refreshes must not add entries. Keep individual removal and clear
  working in incognito.
- If Bilibili explicitly requires sign-in to read comments, offer a labeled
  account retry. Do not retry automatically or change the browsing mode.
  Subsequent account-backed pages also require an explicit click.
- User-initiated like, coin, favorite, follow and comment actions use the saved
  account without changing the browsing mode. Authenticated preflight reads
  are admitted only for their explicit action. Preserve existing write guards,
  recovery and normal confirmations; add no mode-specific confirmation.
- Reuse the existing transient message host once on entry. Use one short
  shared notice per interaction area, without adding icons to each action.
  The incognito description says history stays on this device. Localize new
  text in Simplified Chinese and English.
- In both CC menus, an empty anonymous Bilibili catalogue explains that
  signing in may reveal captions. Incognito users with a saved account can
  explicitly check subtitles for the current part without leaving incognito.
  Keep public/embedded tracks selectable. Distinguish a successful signed
  empty result, a sign-in requirement, and a request failure.
- Credentials from the explicit CC action go only to the current part's
  subtitle metadata request, never to the subtitle CDN or other browse
  requests. Changing the media or account discards the previous results.
  Do not retry as the account when opening or reopening the CC menu.

## Verification

- Check anonymous reads and signed action admission across mode/account/host
  changes using fake sessions and transport. Build and run tests on Windows;
  do not use a live account or install or launch on a headset.
- Verify that playback records and resumes from local history without an
  account gate, while a saved interaction UID cannot admit cloud history in
  incognito. Use fresh searches and videos when checking persistence manually.
