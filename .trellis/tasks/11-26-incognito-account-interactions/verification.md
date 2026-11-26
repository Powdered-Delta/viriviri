# Verification

- `git diff --check` passed.
- Windows `scripts/build-windows-debug.ps1` passed with
  `META_SPATIAL_EDITOR_CLI` pointing to the installed v16 CLI. The five unit test
  tasks reported 607 tests, zero failures, and zero skips. `:app:assembleDebug`
  produced `app/build/outputs/apk/debug/app-debug.apk`.
- Eight fake-transport incognito tests cover passive anonymous reads, signed
  actions, cancellation before sending a stale action, explicit comment retry
  and continuation, and return to anonymous reads on refresh. The session
  tests also cover legacy vault compatibility.
- The Android vector matches the approved SVG's four paths, stroke widths,
  caps, joins, and `#CB7787` color. The asset has no background. The new
  Simplified Chinese and English resource keys match.
- No live Bilibili account or comment limit was tested. No APK was installed
  or launched on a device.
