# Focused owner re-acceptance

Original e72293d6: owner found native CAPTCHA display/submit blocked; masked web
password input incorrect; site stuck submitting until manual Verify; duplicate
personal entries; profile and engagement entry crashes. Account name and UP data
reads succeeded. All other scenarios remain untested.

1. On both2D/immersive only one own-profile top entry. Anonymous opens login;
logged-in opens own profile without crash. Own profile has Account management.
2. UP avatar/name -> actual profile opens and returns without crash. Upload pages,
failed-page retry, A/B/A switches, play/Back original scroll and host handoff remain.
3. Like/coins/favorites/comments open without crash and explicit return works.
In2D system Back follows current overlay; immersive uses visible in-panel Back.
Opening/closing does not re-resolve media or detach/recreate video output.
4. Native login CAPTCHA displays actual challenge, accepts interaction and submits
once. Script/network error offers Reload; cancel/close/new challenge invalidates
old callbacks. No fabricated verification or relaxed SSL is permitted.
5. Official web password supports typing/backspace/cursor with masking ON. Toggle
visibility only if desired; no need to expose plaintext to make input work.
6. Official web login+verification returns automatically after native /nav confirms.
If site remains on submitting, manual Verify remains available. Failure/timeout
never claims login; close/reopen/same-URL attempts cannot accept old completion.
7. Existing account restore/logout and profile/engagement identity invalidation
must remain correct; no native secret, cookie or CAPTCHA payload in logs/artifact.

No automated tests added/run. Read-only existing crash evidence only. Agent did
not launch/install/click/device-write or execute real account actions this turn.
Windows -SkipTests build and final stamped APK status recorded separately.
All post-fix device and real account behavior remain PENDING until owner verifies.
