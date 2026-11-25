# V11 cockpit environment integration

## Acceptance
- Switch among passthrough, media room, and the V11 cockpit during playback without recreating the player or changing playback position. Effective geometry changes reuse the existing video-surface reattachment.
- Use the V11 hull and starfield, fixed cockpit header, five Dock entries and paired world-space depth danmaku. Video list, left Details and playback controls open independently. Playlist and Comments share the right pane.
- Keep size and curvature adjustable with cockpit-only bounds. Limit grab motion in cockpit and restore the existing layout when leaving it.
- Lights off is independent of appearance and works in both virtual environments. Cockpit low-light controls remain findable.
- Render cockpit visor marks relative to the tracked head, without an input collider.
- Verify Windows tests, scene export and APK. Quest device actions require a separate request.

## Verification

- Windows debug build and unit suites passed on the isolated worktree.
- APK entries were checked for both environment nodes, eight cockpit anchors, the hull and starfield.
- Quest visual, hit testing, and performance acceptance is pending.
