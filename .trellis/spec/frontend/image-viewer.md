# Image Viewer

## 1. Scope / Trigger
Comment picture -> independent original-source viewer. ImageViewerController and ImageViewerPanel are reusable and know no comment state, account, player or scene. ViriViriAppState validates the displayed comment lease, row and image before converting to ImageSource. A retained identity/window ties the viewer lifetime to its originating route.

## 2. Signatures
ImageSource(key,url) -> ImageViewerController.open/close/claim/release/retry/save/share -> ImageViewerState. ImageViewerPanel(controller,onShare,palette,modifier) is shared across hosts. ImageViewerLease(token,host) guards displayed actions. Native exports are saveViewerImage(context,image) and viewerShareIntent(context,image).

## 3. Contracts
- One active asset <=24 MiB original bytes and <=2048 edge /4M pixel preview. No image history or unbounded bitmap cache. Reuse normalizedThumbnailUrl; thumbnail/emote requests continue through AvatarImageLoader. Original requests use HTTPS only, at most five redirects, no account cookies, bounded read/connect timeouts and interruption checks. Up to two download workers; new token cancels and rejects old completions.
- Exclusive RESUMED host lease. Close/switch revokes it. Share preparation must not launch a chooser from an old/paused host. Save/share serialization survives cancellation, no automatic repeat. Errors are inline; caller must not report system share completion as success.
- MediaStore insert with pending publication, original bytes/MIME, Pictures/ViriViri. Failure/cancellation removes pending rows. No broad storage permission for app-owned API34 media.
- FileProvider exposes only cache/shared-images, temporary read URI + ClipData. Declare SEND image/* package query for no-target detection. Cache <=8 files/64 MiB, recent files retained 24h to protect active receivers; reject overflow. No file:// or whole-root paths.
- Static CommentImageViewer authored in MSE, local -0.08m, .95 x1.10m, initially hidden. Host reparents authored local pose to video_selector_panel; no Kotlin Entity.create for fixed layout. syncImageViewerPanel alone owns visibility and covered-rail collision. Compositor viewer5 > workbench4 > danmaku3 > backdrop2 > video1 through typed settings conversion.
- Shared panel owns no video Surface and never invokes output handoff. 2D overlays retain existing content and consume background hits. Comment Back closes image first. A host switch can reset zoom but retains source/asset and comment list state.

## 4. Validation & Error Matrix
Invalid/empty source, HTTP failure, insecure redirect, redirect overflow, >24 MiB or unsupported decode -> visible error + explicit retry. No partial asset publication. No target -> preserve image + explain save alternative. Provider/IO/storage error -> inline failure, no claimed success. Close/new token -> cancel old jobs; old callbacks cannot close/replace/launch for new image. Old host -> no export launch.

## 5. Good / Base / Bad Cases
Good: open loaded row picture, zoom, save original; preview downsample does not alter exported bytes. Base: no image => hidden viewer; closing retains comments and player. Bad: anonymous old-row callback after video/identity change => refused; old download completion after close => discarded.

## 6. Tests / Verification
No added/run tests or device operations per user. Static review + Windows build-windows-debug.ps1 -SkipTests, git diff --check. Build success and manual acceptance recorded separately. GIF preview static; no tiled deep zoom. Quest external chooser and gallery availability remain device acceptance items.

## 7. Wrong vs Correct
Wrong: expand image inside comment row and use that bitmap for saving, or create a new fixed Kotlin Entity/PlayerSession. Correct: validate comment lease -> independent original asset/controller -> scene-authored panel or 2D overlay; export original bytes and never touch media output.
