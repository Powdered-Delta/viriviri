# Bilibili account login

短信和密码表单先显示可整行点击的协议复选框。勾选后启用相应操作，短信发送结果显示在获取按钮旁。2D 登录期间，内置键盘停靠在表单下方，表单保留独立滚动区域。

## Current implementation

The account icon opens the profile in both hosts. The incognito toggle is next to History. When enabled, My uses the transparent Akarin bun and the personal account profile is hidden. An explicit sign-in action opens `AccountScreen`. SMS (+86 mainland numbers) and phone/email password login use `AppInputField` and the in-app keyboard. Next focuses the second field. Done submits the form. Each field offers a system-keyboard action. Password fields stay masked and disable prediction.

The App protocol references the [PiliPlus source at the reviewed revision](https://github.com/bggRGjQaUbCoE/PiliPlus/tree/b2d6a5befb6dd292b9f7ad98794f3620f6dfb818).

| Reference file | Contract applied here |
| --- | --- |
| lib/http/login.dart | App SMS/password endpoints, RSA salt, cookie_info and safety-center flow |
| lib/pages/login/controller.dart | Reactive CAPTCHA, 60-second resend wait, 5-minute SMS expiry, status=2 verification |
| lib/utils/app_sign.dart | Sorted component-encoded parameters, timestamp, MD5 app signature |
| lib/common/constants.dart | Public android_hd client protocol constants |
| lib/pages/login/geetest/geetest_webview_dialog.dart | HTTPS fullpage/gettype loading, bind-mode success/error/close callbacks |

This is an independent Kotlin implementation of the observed protocol. No Flutter
source, libraries, assets or UI are imported. PiliPlus is GPL-3.0; its source remains
in the reference checkout. See [upstream source](https://github.com/bggRGjQaUbCoE/PiliPlus).

## Flow and ownership

AccountScreen owns temporary form values. BilibiliAccountController serializes
operations, discards late generations, and exposes AccountUiState without session
cookies or passwords. BilibiliLoginApi runs on IO. App identifiers are randomly
generated, not read from hardware; they are only sent for explicit App login.

- SMS: /x/passport-login/sms/send; when required, solve the returned CAPTCHA and
  retry. Submit through /x/passport-login/login/sms with cid=86, public-key encrypted
  dt and signed client parameters.
- Password: fetch fresh /web/key, encrypt salt + password using RSA PKCS#1, and
  submit /x/passport-login/oauth2/login. A -105 response requests CAPTCHA.
- Status=2: fetch bound-phone information, obtain safety-center CAPTCHA, send
  loginTelCheck SMS, verify the code and exchange its authorization code at
  /x/passport-login/oauth2/access_token.
- Convert cookie_info.cookies, then call /x/web-interface/nav. A login response
  without usable SESSDATA or a valid logged-in profile is never published as success.
- An explicit official website fallback handles other security requirements.
  The fallback uses the system keyboard; native fields use the in-app keyboard.
  WEB_PASSWORD editor metadata is mapped to ordinary secure PASSWORD for headset
  IME compatibility, preserving DOM masking and disabling suggestions/learning.
  Bounded stable-session observation invokes /nav automatically; explicit Verify
  remains for recovery. Neither CAPTCHA success nor a cookie alone confirms login.
- Native CAPTCHA uses the official v3 gt bootstrap and onReady -> verify. Verification
  HTTPS subframes have a separate allowlist; they must not be blocked as top-level
  navigation. Load errors offer reload; changed challenge/attempt/reload replaces
  the AndroidView itself, disposing the prior WebView and rejecting late callbacks.

The center panel retains its existing parent, dimensions, visibility owner and
relative depth. It owns no video Surface. On 2D, the existing player composition
is retained underneath the account UI. There are no new scene entities.

## Session storage and scope

BilibiliSessionVault stores AES/GCM encrypted cookies using an Android Keystore
key in noBackupFilesDir. Session writes and removals are processed in order,
independently of form disposal. Chromium website storage is cleared on WebView
disposal and its cookies on startup; it is not the restoration source. Unused App
access/refresh tokens are not retained. Passwords/codes are not saved or logged.

Only HTTPS bilibili.com origins can receive native cookies. Authenticated API
requests do not follow redirects. The Media3 CDN data-source factory has no
account cookies. Login refreshes recommendations; it does not report watch history
or send playback heartbeats. Expired sessions prompt re-login; automatic refresh
tokens and multi-account management are outside this slice.

Incognito browsing, including the default comments list, does not send account
cookies. Search and watch history stay on the device regardless of login or
incognito mode, and the existing resume preference still applies. Incognito
shows only local watch history; leaving it does not upload those records.
The encrypted session retains the verified account UID so startup in incognito
need not verify the session online.
An interaction can use that session only after an explicit action. If Bilibili
specifically requires sign-in to view comments, a labeled button lets the user
retry the comment request with the account. Later account-backed pages also
require a click. Refresh returns to anonymous requests, and risk denials are not
automatically retried with credentials.

Logout immediately removes the in-memory account, queues durable removal and
clears website cookies. This is local sign-out, not revocation on other devices.
Network failure during restore retains the encrypted session for retry. A confirmed
expired session is removed. Storage failure is shown separately from network errors.

## Acceptance boundaries

The user explicitly deferred headset acceptance on 2026-10-23. Status is
implementation/build complete, **pending device verification**, tracked as
LOGIN-001 in [device acceptance](device-acceptance.md).

Windows compilation and diff checks are recorded in the Trellis task. No new tests
or device operations were requested. Real SMS delivery, password success, Geetest
touch/drag, safety-center exchange, persistence after process death and logout must
be manually accepted on the device. No user account credentials were used during
implementation and no SMS was sent by the agent.
