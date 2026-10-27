# Independent comment image viewer

## Acceptance target
Clicking a comment picture opens an independent original-source image viewer. In immersive mode the scene-authored panel follows left_rail, 8 cm in front, rather than expanding comment rows. Shared 2D overlay supports bounded zoom/pan, retry, close, saving original bytes to Pictures/ViriViri and sharing via Android chooser. Closing retains comment scroll and PlayerSession/output.

## Scope and decisions
- One active image, generation + exclusive RESUMED host lease. Switch/close invalidates old load and export callbacks; account/video/comment route invalidation closes viewer. No account writes or Surface ownership.
- Reuse existing URL normalization and comment thumbnail loader. Separate original image repository/controller, one current asset <=24 MiB; displayed bitmap <=2048 edge, <=4M pixels. No image history. HTTPS redirects only, no account cookies.
- Private share cache <=64 MiB /8 files; retain recent grants for 24h, refuse new exports when full rather than deleting files a receiver may use. Original file retained, not a recompressed preview. Public MediaStore uses pending publication and rollback.
- Scene editing through installed MSE v16 only. Viewer occupies separate compositor layer above workbench; rail hit target disabled while open. Single close owner, no outside-dismiss handler.
- GIF preview may be static; save/share preserves original file. Long images use zoom/pan, no tiled deep zoom. Quest share targets availability requires device acceptance.
- No automated tests, device actions, installation or real account writes. Windows build -SkipTests + static review + diff check only; archive final-commit APK separately from manual acceptance.

## Verification
Implementation and static review complete. Windows -SkipTests candidate build passed (one initial compile failure fixed); final committed build/archive pending. Manual acceptance pending, not performed by agent. Manual: thumbnail entry; original/retry/large image; zoom/pan/reset; close/scroll; save success/failure; share cancel/no-target/reopen; rapid image changes/close; video/account invalidation; 2D/immersive switch; no playback output rebuild.

## Static review results
- Actual GLXF export contains CommentImageViewer, panel ID, Visible(false), .95x1.10 dimensions and local z=-.08. Source scene authored with mse-agent v16; no static Entity.create added.
- Original-origin check uses current comment view/row/picture, identity/window + selected BV. New generation rejects late loads/exports. New host claims exclusive lease, paused hosts cannot launch share. Activity observer canceled on destroy.
- Rail collision is recomputed from actual Panel after VR recreation (not a stale boolean); closing restores rail input. Generic existing stage guard treats any Panel hit as occlusion, including this one.
- Comments Back closes viewer first; opening/closing does not remove comment list. 2D viewer is limited to content area, so global host-switch controls remain reachable. Hide input console on open, preserve text draft.
- MediaStore pending rollback, no-target share query, URI read grants, serialized export worker, bounded memory/cache all inspected. Actual native behavior and visual comfort remain manual acceptance items.

## Latest user acceptance — 2026-10-27
User explicitly accepted installed cbee21e269fcbe29587fa1d0bb31d980261030cb. Build and user acceptance recorded separately; previous pending statements are historical. No assertion that every exceptional fixture/scenario was exercised.
