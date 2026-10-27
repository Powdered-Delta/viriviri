# Animated independent image viewer

## Acceptance target
GIF, APNG and animated WebP play in the existing independent viewer in both hosts. Icon play/pause controls retain intent across host switches. Only the active RESUMED host animates; background, close and image change synchronously detach and stop animation. Save/share export untouched original bytes.

## Scope and limits
Keep existing scene, Surface ownership, comment navigation and bounded original downloads. Android ImageDecoder handles GIF/WebP; LINE com.linecorp:apng:1.12.0 handles APNG. APNG buffers all frames: preflight PNG chunks, canvas, declared/actual frame count and conservative decoded budget before native decode. Oversize animations show a labeled static preview and still allow original export. One current decoded asset, serialized downloads, no history. Pause retains current frame; native GIF/WebP resume restarts its loop. Preserve intrinsic loop count and expose replay after natural completion.

## Verification
No automated tests or device operations. Static review of cancellation/late completion, exclusive host ownership, callbacks/recycle and raw-byte exports; Windows build-windows-debug.ps1 -SkipTests; git diff --check. Build and manual acceptance are separate. Archive final-commit APK and SHA-256. No merge or push.

System GIF/WebP metadata is preflighted to <=1000 frames before decoder allocation; static GIF/WebP skip animation decoder creation. APNG rectangles must fit source canvas, and aggregate duration must fit native signed Int milliseconds.

## Static review and candidate result
- Exclusive claim synchronously stops and clears previous ImageView, then changes activeHost. Old release/unbind cannot clear the replacement host. Activity onPause directly revokes only its own owner; spatial visibility participates in admission. Playback intent survives stop/transfer; close/new image disposes APNG.
- Generation-guarded completion callbacks cannot pause a new playback run. Finite APNG replay resets seek; GIF/WebP uses system restart behavior, explicitly labeled. Saving/sharing remains byte-identical and independent of decoder disposal.
- Serialized decode owns a captured result even when runInterruptible cancellation discards its return. Late results are disposed in finally. Source, preview, native frames, frame metadata and export cache bounded.
- Candidate build passed after fixing AndroidX callback non-null signature. No test tasks invoked. Final HEAD build/archive pending at source commit; final results live in external artifact manifest/log. APK static inspection found arm64 APNG PT_LOAD alignments 16384. License and third-party NOTICE packaged in assets/licenses.
- Manual acceptance remains pending; no device actions or account writes performed. No merge/push.

## Latest user acceptance — 2026-10-27
User explicitly accepted installed cbee21e269fcbe29587fa1d0bb31d980261030cb. Build and user acceptance recorded separately; previous pending statements are historical. No assertion that every exceptional fixture/scenario was exercised.
