# Ordinary playback speed through 3x

- One shared list now supplies 0.75, 1, 1.25, 1.5, 2, 2.5 and 3x.
- Existing menu selection and speed label resolve from that list; no new speed owner.
- Updated the existing ordered-list test expectation; no tests added or executed.
- Windows scripts/build-windows-debug.ps1 -SkipTests: BUILD SUCCESSFUL, 1m 4s.
- git diff --check: PASS; narrow source changes, LF line endings retained.
- No scene, panel registration, geometry or player lifecycle changes.
- Scan/inspection remain unimplemented; 3x device playback is pending manual acceptance.
- No device writes. APK rebuilt after commit for matching build identity.
