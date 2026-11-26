# Verification

- Windows `scripts/build-windows-debug.ps1` succeeded with JDK 17. The five JVM test tasks reported 598 tests, zero failures, errors, or skips; `:app:assembleDebug` produced the APK.
- Added regression coverage for reconstructing the language settings owner, default and unsupported locales, stable scene IDs and unavailable Cockpit, and missing, malformed, or partially invalid theme choices.
- `aapt2` confirmed `zh-CN` and `en`, the four Activity locale configuration flags, and representative language and theme translations in the APK. App and shared Compose default and English resource keys match.
- Scoped `git diff --check` and terminology identifier checks passed. The existing unrelated `DEV.md` whitespace change was left untouched.
- No headset installation or launch; runtime language switching and process restart were not exercised on hardware.
