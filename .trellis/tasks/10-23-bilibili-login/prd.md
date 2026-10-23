# Bilibili login without scanning

## Acceptance target
Account entry -> native SMS/password fields using AppInputField -> interactive
Geetest -> authenticated account -> encrypted restoration -> local logout.
Reuse existing center workspace and 2D host. No QR dependency.
Mainland +86 SMS initially; password login accepts phone/email.

## User steering: follow PiliPlus
Reference local D:/Workspace/_refs/PiliPlus at
b2d6a5befb6dd292b9f7ad98794f3620f6dfb818. Match its App login request
contract, reactive CAPTCHA, cid=86, app signing, cookie_info conversion,
password status=2 native safety-center SMS verification and OAuth code exchange.
Use independent Kotlin protocol/UI implementations; preserve viriviri editor and
storage boundaries. Do not add Flutter, QR, multi-account, history synchronization
or logging of upstream credential response bodies. Public client protocol constants
are protocol identifiers, not user credentials. Persistent session remains cookies;
unused app access/refresh tokens are not retained.

## Boundaries
- Controller owns auth state; form owns temporary credentials.
- Cookies never enter UI state, search history, prediction or logs.
- Android Keystore AES/GCM storage under noBackupFilesDir.
- ViriViriUiState.accountOpen selects the existing center content; scene and
  video ownership unchanged. No SearchWorkspaceRoute enum is added.
- Provider sends cookies only to HTTPS Bilibili API, never media CDN.
- Password security challenges use native safety-center SMS flow, with official
  passport WebView as an explicit fallback when unsupported.
- Only explicit user actions send SMS/login. Agent does not use credentials.
- Cancel invalidates pending results. Restore failures preserve existing sessions.
- Logout clears local native and WebView sessions. No history reporting.

## Verification
Compile complete slice with build-windows-debug.ps1 -SkipTests; inspect route,
session scope and diff. No additional tests requested, no device operations.
Real account, CAPTCHA and security verification require manual acceptance.

## Research
- https://passport.bilibili.com/login
- bilibili-plugins/bilibili-api-collect login_action password.md and SMS.md
- https://docs.geetest.com/sensebot/apirefer/api/web
- Android official cryptography, Keystore and CookieManager references
- Official Meta 2D panels doc (metavr doc search network unavailable)
