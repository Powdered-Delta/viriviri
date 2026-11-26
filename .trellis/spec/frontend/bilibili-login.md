# Bilibili Login

## 1. Scope / Trigger
Account UI, auth requests, session storage/restoration, account-aware API reads.
Protocol reference is local PiliPlus b2d6a5befb6dd292b9f7ad98794f3620f6dfb818;
implementation details and manual acceptance are in docs/bilibili-login.md.

## 2. Signatures
AccountScreen -> BilibiliAccountController -> BilibiliLoginApi.
openAccountWorkspace / closeAccountWorkspace select ViriViriUiState.accountOpen.
BilibiliAppProtocol signs App parameters. BilibiliSessionVault owns persistence.

## 3. Contracts
- Existing center panel and 2D host, same keyboard. No new Spatial entity or Surface.
- Plain passwords/codes stay in form remember state (never rememberSaveable or global UI state).
- App SMS uses cid=86, not the web API's country-list id=1.
- Start the App request, handle -105/recaptcha_url, then retry with gee_* proof.
- Password status=2 uses native safety-center SMS and OAuth exchange; unsupported
  safety methods have explicit official web fallback. Never fabricate login success.
- Consume cookie_info.cookies and validate /nav before publishing account state.
- Cookies are scope-restricted, AES/GCM encrypted with Keystore under noBackupFilesDir.
- Ordered persistence survives form disposal, especially immediately after logout.
- App client IDs are random and only sent during explicit authentication.
- The My entry opens the personal page for signed-out and guest users. Sign-in
  requires an explicit personal-page action. The guest-mode toggle lives next
  to History on the personal page. Guest mode preserves the encrypted session
  for later use and withholds it from provider reads while enabled.
- Anonymous playback stays anonymous. CDN headers remain cookie-free.
- No automatic watch history reporting, learning, raw response logging or token refresh.

## 4. Validation & Error Matrix
Blank fields -> local error, no request. SMS key -> bound to exact phone, expires
after 5 minutes, resend wait 60 seconds. Stale CAPTCHA/job -> reject generation.
Network failure on restore -> preserve stored session. Confirmed -101 -> clear.
Storage failure -> separate recoverable message, no silent plaintext fallback.
WebView SSL error -> cancel, never bypass. Closing account cancels pending login.
CAPTCHA uses documented v3 initGeetest bootstrap, verify after onReady, bounded
load failure and explicit reload. AndroidView must be keyed by replacement View;
remembering a new WebView alone does not rerun its one-shot factory. Distinguish
allowlisted verification HTTPS subframes from top-level first-party navigation.
LoginWebView maps WEB_PASSWORD to ordinary PASSWORD EditorInfo for compatibility;
never change the DOM input to plaintext or enable prediction/learning.
Official web session observation is bounded to four minutes and one native /nav
check per changed stable session. webAttemptId rejects old callbacks. Manual Verify
remains available; CAPTCHA completion or cookie existence alone is not login success.

## 5. Good / Base / Bad Cases
Good: password risk verifies the masked bound phone then imports cookies.
Base: anonymous browse remains available without creating a login identity.
Bad: send cookies to CDN, put password in ViriViriUiState, persist login after cancel,
or lose the 2D player Surface when opening account UI.

## 6. Tests Required
When verification is requested, cover signature component encoding, cid=86,
reactive CAPTCHA, cookie_info import, domain/path/expiry limits, stale cancellation,
SMS phone binding and deadlines, risk code exchange, restore/offline/logout ordering.
Real account/CAPTCHA/device behavior must be recorded separately from compilation.

## 7. Wrong vs Correct
Wrong: web country id=1 sent to App SMS; code=0 alone marks login success.
Correct: App cid=86; usable cookies plus authenticated /nav complete the login.
