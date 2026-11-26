# Image Viewer

## 1. Scope / Trigger
Comment picture -> independent original-source viewer. ImageViewerController and ImageViewerPanel are reusable and know no comment state, account, player or scene. ViriViriAppState validates the displayed comment lease, row and image before converting to ImageSource. A retained identity/window ties the viewer lifetime to its originating route.

## 2. Signatures
ImageSource(key,url) -> ImageViewerController.open/close/claim/release/retry/save/share -> ImageViewerState. ImageViewerPanel(controller,onShare,palette,modifier,hostKey,hostActive) is shared across hosts. ImageViewerLease(token,host) guards displayed actions. Native exports are saveViewerImage(context,image) and viewerShareIntent(context,image).

## 3. Contracts
- One active asset <=24 MiB original bytes and <=2048 edge /4M pixel preview. No image history or unbounded bitmap cache. Reuse normalizedThumbnailUrl; thumbnail/emote requests continue through AvatarImageLoader. Original requests use HTTPS only, at most five redirects, no account cookies, bounded read/connect timeouts and interruption checks. One serialized download/decode worker; new token cancels and rejects old completions.
- Exclusive RESUMED host lease. claim(token,owner,admitted), pauseHost(owner), bind/unbind(lease,ImageView), togglePlayback(lease). ImageViewerState.playing retains intent; activeHost invalidates old renderer UI. Close/switch revokes it. Share preparation must not launch a chooser from an old/paused host. Save/share serialization survives cancellation, no automatic repeat. Errors are inline; caller must not report system share completion as success.
- MediaStore insert with pending publication, original bytes/MIME, Pictures/ViriViri. Failure/cancellation removes pending rows. No broad storage permission for app-owned API34 media.
- FileProvider exposes only cache/shared-images, temporary read URI + ClipData. Declare SEND image/* package query for no-target detection. Cache <=8 files/64 MiB, recent files retained 24h to protect active receivers; reject overflow. No file:// or whole-root paths.
- Static CommentImageViewer authored in MSE, local -0.08m, .95 x1.10m, initially hidden. The host restores that local pose under video_selector_panel in the media room or cockpit_right in the cockpit. syncImageViewerPanel owns visibility, and the visible viewer is the nearer hit surface. The typed settings give the viewer compositor order 5, above workbench order 4. The cockpit stage-text mesh uses the scene pass.
- Shared panel owns no video Surface and never invokes output handoff. 2D overlays retain existing content and consume background hits. Comment Back closes image first. A host switch can reset zoom but retains source/asset and comment list state.

- ViewerAnimation owns one native drawable, attached to only one host ImageView. claim/release/pauseHost stop it and detach synchronously before transfer; close/switch stop, clear callbacks and recycle APNG. Background retains the bounded decoded asset but runs no animation. Spatial hostActive combines activity resumed and actual panel visibility; 2D uses Activity lifecycle with explicit onPause revocation. Completion callbacks are generation guarded; finite loops permit replay. GIF/WebP resume restarts (system API), APNG resumes elapsed position. Keep zoom/pan and intrinsic loop metadata.
- GIF/WebP use Android ImageDecoder.decodeDrawable at bounded target size. APNG uses com.linecorp:apng:1.12.0 (Apache-2.0), buffers full source frames: requested decode width/height is NOT a memory limit. Preflight PNG chunks, acTL/fcTL count, frame rectangles/duration, <=200 frames and conservative 64MiB frame budget. All animation canvases <=2048 edge /4M pixels; actual APNG allocation checked too. Over budget, malformed animation or missing native library -> explicit static fallback; retain original exports. One in-flight decode, cancellation owns/disposes late resources outside runInterruptible return delivery.

- System GIF/WebP metadata is preflighted to <=1000 frames before decoder allocation; static GIF/WebP skip animation decoder creation. APNG rectangles must fit source canvas, and aggregate duration must fit native signed Int milliseconds.

## 4. Validation & Error Matrix
Invalid/empty source, HTTP failure, insecure redirect, redirect overflow, >24 MiB or unsupported decode -> visible error + explicit retry. No partial asset publication. No target -> preserve image + explain save alternative. Provider/IO/storage error -> inline failure, no claimed success. Close/new token -> cancel old jobs; old callbacks cannot close/replace/launch for new image. Old host -> no export launch.

## 5. Good / Base / Bad Cases
Good: open loaded row picture, zoom, save original; preview downsample does not alter exported bytes. Base: no image => hidden viewer; closing retains comments and player. Bad: anonymous old-row callback after video/identity change => refused; old download completion after close => discarded.

## 6. Tests / Verification
The original implementation used static review, git diff --check and a Windows `-SkipTests` build. Follow AGENTS.md for current verification scope. Record build and manual acceptance separately. GIF/APNG/animated WebP require manual acceptance for playback/pause, finite replay, background, hidden workbench, rapid switch and dual-host ownership; compare exported originals. No tiled deep zoom. Quest external chooser and gallery availability remain device acceptance items.

## 7. Wrong vs Correct
Wrong: expand image inside comment row and use that bitmap for saving, or create a new fixed Kotlin Entity/PlayerSession. Correct: validate comment lease -> independent original asset/controller -> scene-authored panel or 2D overlay; export original bytes and never touch media output.
