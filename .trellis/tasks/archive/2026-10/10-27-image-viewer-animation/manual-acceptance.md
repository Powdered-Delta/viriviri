# Manual acceptance — pending

1. In both immersive and 2D hosts, open comment GIF, APNG and animated WebP originals. Verify motion/transparency, correct source, format label, independent panel and no inline expansion.
2. Pause each format: current frame freezes, icon/label changes. Resume GIF/WebP from start (label explains); APNG resumes position. Finite source loops stop and permit replay. Zoom, pan and reset work while playing and paused.
3. While playing, background app / open system chooser / hide workbench: animation stops. Return restores previous play intent. Repeat while paused: remains paused.
4. Switch immersive ->2D ->immersive with image open, both playing and paused. Correct image and intent remain; no concurrent hidden animation, stale callback, duplicated panel or blocked rail. Switch quickly between images and close during downloads: no late frames/errors/crash.
5. Close via X/Back: restore original comment position/input; existing video, danmaku and output unchanged. Switch video/account invalidates viewer.
6. Large animation canvas (>2048 edge or4M pixels), GIF/WebP >1000frames, APNG >200frames /64MiB decoded estimate or invalid animation: labeled static fallback, no crash. Original file >24MiB: existing load error/retry.
7. Save all three original formats: exported resolution, frames, animation and bytes match source, including static fallback. APNG remains PNG containing animation chunks. Share to an app supporting that format; it receives original file (receiving app may itself flatten it). Cancel/no-target/error retain viewer and explain result, no false share success.

No device or account actions performed by agent. Build success is not manual acceptance.
