# Cockpit seated position, compositing and environment controls

- Adjust the seated reference forward and slightly down relative to the hull. Move the default screen 20 cm closer with matching grab range.
- Restore the wordmark home action at the left and add concise clock and headset battery status to the header.
- Add continuous environment brightness and make passthrough independent of both virtual scenes and their UI.
- Restore the reset lid with hover-led animation and preserve the current confirmation/reset action.
- Fix curved cockpit danmaku aperture/texture registration and verify CPU geometry, packaged GLXF and Windows build.

## Verification

- Windows export, all five unit test tasks and debug assembly passed (567 tests, zero failures or skips).
- APK contains the exported backdrop, adjusted hull and separate reset lid. Mesh counts match the original by material when recombined.
- Headset visual confirmation remains for the seated view, passthrough stability, lid motion and glyph edges.

## Second headset feedback

- Lower the minimum brightness for both virtual scenes.
- Bring the Dock and transport toward the viewer, with transport above the Dock. Bring the browsing and side panels closer while keeping them deeper than the Dock. Raise and bring the Header closer.
- Restore native ray and cursor feedback on the fitted cockpit video surface. Preserve the geometric stage click, grab bar, passthrough and 2D paths.
- Remove the separate cockpit stage-text aperture, including outside narrow video, while retaining the full stage viewport and shared curvature.
- Show the currently selected danmaku mode on the Dock button.
- Assess the whole-screen grab versus a retained grab bar with grip-session Z input. Implement no grab gesture change in this revision.

### Second feedback verification

- Windows debug build and all 567 unit tests passed. The APK contains the six revised anchors and prior reset-cover asset.
- Existing playback geometry tests cover the full stage viewport and narrow video fitting. A direct PanelConfigOptions JVM test was removed because SDK 0.13.2 initializes Android Build.BOARD even without a headset.
- Headset confirmation is pending for the native stage ray, curved edge compositing and layout at user-adjusted sizes.

## Accepted cockpit workbench and grab controls

- Screen click and controller A share the same grouped-workbench toggle. The initial group is playback, details and playlist. Dock actions adjust an open group and can still open panels independently.
- With no selected video, the same workbench action opens the list. An accepted choice hides the list.
- Keep the grab bar. While holding it, the owning controller moves the stage depth with the vertical thumbstick under the current world-Z limits. Thumbstick input returns to the stage after recentering.

### Workbench and grab verification

- Windows Debug build and 575 unit tests passed, including the grouped-workbench and grab-depth regressions.
- APK contains the scene, SDK panel input mask adapter and workbench classes without duplicate DEX class definitions.
- Headset verification remains for the physical A key, stage click, and grabbed-stick feel.

## Personal page, texture stability and viewing refinements

- Put the guest-mode switch next to History on the personal page, and keep guests on the personal page on entry.
- Trim the shared transport surface. Lower the cockpit transport and move the wider side panels close to the transport depth. Bring the cockpit header near the nominal media-room header depth.
- Advance danmaku flight by real playing time while using media time for event admission. Reduce the headset-only text size.
- Keep authored environment meshes attached and bind the cockpit panorama through the app's stock skybox. Preserve the separate passthrough state.
- Give cockpit helmet markings a soft glow and a scene-specific toggle, independent of helmet danmaku.

### Viewing refinements verification

- Windows debug build and 577 unit tests passed. The APK contains the exact cockpit panorama drawable, three packaged MediaRoom textures and four updated cockpit anchor positions.
- Read-only Quest logs of the running instance contained no matching texture-load or GPU failure entries. The stock skybox replacement and the elimination of GLXF mesh reattachment are built; headset confirmation of the sky and intermittent white rendering remains pending.

## Local history, skybox poles and playback recovery

- Store one local Bilibili history row per upload, including the latest watched part and its progress. Compact legacy duplicate rows without changing cloud or part-specific resume matching.
- Reduce radial distortion at the cockpit panorama poles and retain the horizon composition.
- Lift the native cockpit stage cursor clear of video and text layers. Keep the same ray and input targets.
- Recover the current shared danmaku window from bounded transient failures and started-load stalls without switching video. Leave successful empty windows, pause and disabled danmaku alone.

## Curvature alignment and lighting isolation

- Align cockpit stage text and native cursor with the committed curved video geometry. Keep request-level source recovery separate from rendering.
- Keep texture binds on scene selection. Slider updates only lighting parameters, with a lower minimum ambient intensity.
- Match cockpit header depth to the media-room default, lower cockpit transport further, and add mild curvature to the Dock and helmet overlay.

### Geometry and lighting verification

- Windows debug build and all 586 unit tests passed, including legacy history compaction, bounded danmaku recovery and surface-origin mesh alignment.
- APK inspection confirmed the pole-corrected panorama and final cockpit header, transport and Dock anchors.
- Headset confirmation remains for curved cursor placement, scene brightness changes and curved HUD/Dock appearance.

## Documentation freshness review (2026-11-26)

- Reconciled the current implementation manuals, component references, build and device workflows, and Trellis specifications with the cockpit worktree.
- Recorded recurring geometry, cursor, material, danmaku recovery and local history failures in the component pitfalls guide. Added repeatable headset cases to the device acceptance matrix.
- Scanned 447 repository Markdown files and resolved 816 repository-relative link or heading references. Older requirements, research and device reports retain their original evidence. Local temporary paths in earlier evidence identify the original run.
- Windows build, 586 JVM tests and APK inspection were from the previous implementation pass. This documentation pass did not rebuild, install or run the app.

## Headset feedback on cockpit text and lighting

- The previous hand-authored text mesh lost curvature alignment on the headset. Switch its geometry to the existing SDK cylinder generator and axis origin. Keep its viewport-sized premultiplied-alpha output.
- Show the onboard HUD toggle with the theme accent as its selected background. Put video brightness directly below scene brightness in the existing navigation panel. Apply the video setting to the compositor RGB scale on adjustment and after video panel replacement.
- Use the plant texture as lit base color and retain the sky mesh, material and texture bindings during brightness adjustments.
- Windows debug build passed with 584 JVM tests. APK inspection confirmed both panoramas and the masked plant base-color texture with zero emissive strength. APK SHA-256 `54A67A0A6BD70FF5B411D1528C307252A4B4065A22B06AC09CEE978AA70BCB69`.
- The updated package still needs headset checks for text curvature and clipping, matching plant/sky dimming, and the video brightness slider after video shape changes.

## Projection, control overlap and zoom follow-up

- The user accepted the previous cockpit text, vegetation/sky lighting and HUD style changes. They reported that the media-room centre panel covered the lower brightness slider, the pointer was displaced or invisible at minimum size and maximum distance, and zoom advanced the video frame.
- The media-room navigation moves above and nearer than the centre-panel lip. Immersive picture brightness scales video, UI, captions and danmaku RGB, with separate scene light and retained UI opacity.
- Both scenes use a geometric ray projection onto the committed fitted video surface. The ray and dot render as transient visuals and yield to closer native scene hits. No stage click is dispatched by the cursor system.
- Equal-ratio zoom scales the existing video panel and keeps its decoder Surface. Changes in aspect or relative curvature still replace the video output.
- Windows build passed, all 586 JVM tests passed, and the APK includes the pointer feedback and SDK cursor suppression hook. APK SHA-256 `529E5DC28D8A827A31E95AF417B28E189FB6EB93B6D322776FB39AC3DB463865`. No device deployment. Visual acceptance is pending for this package.

## Shared hand-pinch target ownership

- A pinch locks a panel, the stage, the grab bar or empty space per hand at acquisition. The stage requests the existing workbench action once. The grab bar starts the existing constrained transform session. The native panel dispatcher retains Android press, drag and release handling.
- SDK 0.13.2 forwards raw squeeze without synthesizing a trigger when raw bits exist. The panel bridge normalizes a routed hand pinch to the registered click mask, including masks that originally excluded grip. The application keeps physical controller grip and A behavior separate.
- Windows debug build and 592 JVM tests passed, including six target lock, cancellation and SDK fallback cases. APK SHA-256 is `4EA098B2790F8FF0880704507BB1CAB71966332D9800DF198522237A138EAC66`. Headset gestures remain pending under the device acceptance checklist.

## Headset feedback on retained zoom and pinch

- The user confirmed that zoom preserves the paused frame, and reported cylinder texture Z drift during zoom, missing stage pointer visuals, and global pinch failure.
- That candidate updated the compositor with final dimensions and scaled the aperture through the panel. Its diagnosis did not distinguish mesh-local, layer-local, and world scale; see the 2026-11-27 investigation below.
- Stage pointer rendering uses the resolved world-space input pose, ignores noninteractive hits for occlusion, and renders after the video aperture. The native cursor override is applied only for an app-rendered pointer.
- Ordinary panels keep the SDK event stream and click focus. Accept the hand squeeze bits in the interactive panel masks, use pinch as the stage confirmation edge, and restore the SDK's scoped grab-bar handling.
- The Windows debug build and 588 JVM tests passed. The APK has a valid ZIP CRC and no longer includes the previous panel event rewriter. APK SHA-256 `F940B2AAF870ED9F5882104DF6DD577EF90BAAA8093DA72054012B21486AF65E`. The new build has not been installed on the headset.

## Cockpit stage text Z regression, previous candidate (2026-11-27)

- User reported stage text Z drift again. The installed Quest 2 APK hash `56D20DACDBA430DA7A4E87AA89E53CD43492F2A838210FBA8E0E02B983A5A128` matched the previous primary-workspace build; this was not a package mismatch. No new APK was installed while investigating.
- Native SDK 0.13.2 cylinder presentation multiplies the submitted radius by its carrier world scale. The previous double-scale hypothesis treated `PanelSceneObject.setScale` as a world-scale write; the pinned SDK call chain below disproves that equivalence. Existing JVM checks compared layout and carrier poses, which cannot see the native multiplier.
- The previous candidate updated the layer from the final aperture config and replaced the default SDK aperture mesh on the same video object. It was superseded after the user reported that the aperture still did not resize reliably.
- Keep the whole write path with `PlaybackStagePanelRenderer`: video and overlays share shape conversion, the video creation and retained resize share config, and the Activity only sees a yes/no retention check and owns decoder output lifetime. Regression tests use the production shape writer and check absolute center Z and the common arc at the fitted edge, including a non-unit starting size.
- Windows debug verification passed with 610 JVM tests and APK v2 signature verification. The build used `codex/cockpit-scene` at `f30ee9b8` plus uncommitted changes. APK SHA-256 `0DB1B97B3D67F148B500C67E71880751F7B16B384568BA9A2850DE064BDAF9D6`; not installed or visually verified on the headset.
- Before merging back to `main`, pass COCKPIT-Z in the device acceptance checklist: center and edges stay aligned through flat/curved zoom, the same paused frame survives, and native ray hits still match the aperture. Record the tested APK hash and any remaining failures separately from the Windows build.

## Shared stage resize and portrait clipping (2026-11-27)

- User reproduced both regressions in cockpit and media room: during zoom the fitted video can outgrow its opening or move in depth; curved viewport danmaku no longer drifts, but clips at a 9:16 video's edges. Flat text covers the full viewport.
- The earlier "double scale" note conflated mesh-local scale with the native object world transform. The pinned SDK's quad layer reads its own layer multiplier, while the cylinder reads world scale and its submitted radius. See the [verified multiplier paths](../../../docs/spatial-coordinates.md#51-等比缩放时的-z-偏移复发2026-11-27). There is no on-device GPU readback that proves which write went stale in the aperture replacement candidate.
- Keep the original SDK aperture, layer and decoder Surface during uniform zoom. Scale the aperture from its creation geometry; flat video uses the same relative zoom, curved video uses the same effective radius as the ECS axis. Both modes retain full-frame video UVs.
- Both scenes draw stage danmaku/captions directly on a full-viewport transparent mesh using the shared native cylinder geometry. This removes the text's dependence on the narrow video aperture. Side and helmet outputs, authored anchors and CC placement are unchanged.
- Cover flat and curved zoom from non-unit creation size, text mesh dimensions for portrait sources and computed center Z in JVM tests. Headset pixel alignment and occlusion are still pending.
- Windows debug build and 620 JVM tests passed; APK v2 signature verified. The build uses `codex/cockpit-scene` at `89b93180` plus the local stage changes. APK SHA-256 `280E768BC86EBEEFA95B34C8A304DD7110A7FF6D1A70CA43FCAF546DA59D09AB`. Not installed or visually verified on a headset.

## Retained video output and surface-centered text (2026-11-27)

- The subsequent read-only Quest 2 check matched the previous APK hash above. The user reproduced three failures on that build: curved text stayed flat and moved in depth or disappeared, geometry adjustment advanced a paused image, and text did not scale with the stage. No relevant stage log from the reproduction identified the first stale native geometry write.
- The previous text path coupled `reshape()` with moving the carrier to the cylinder axis. A quad that remained installed then received the radius as a whole-layer Z displacement. That explains how the symptoms can occur, but does not establish why the native mesh stayed flat. Both environments now update one surface-centered color mesh in place, with full-viewport UVs across shape and size changes.
- The previous shape replacement rebound the Media3 output; retained zoom alone could not prevent that at curvature changes. The current renderer constructs the default SDK aperture and compositor from one final shape over a retained decoder `PanelSurface`. Geometry changes do not rebind Media3. See the [coordinate contract](../../../docs/spatial-coordinates.md#52-当前实现约束2026-11-27) and [device regression checklist](../../../docs/device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归).
- Windows debug build and all 618 JVM tests passed, including vertex/UV, rotated-parent center/edge, and retained-output retry cases. APK v2 signature verified; SHA-256 `17613CA1C00A6B88C1EBAAA15E3CC8B3C42D857BC84370F309A7EFB74FBC0940` (`89b93180` plus working-tree changes). No install, headset visual acceptance, or merge to `main` for this candidate.
- On 2026-11-28 the user accepted the reported curved danmaku, stage scaling, and paused-frame fixes. This records user acceptance, not an agent-run headset check.

## Rolling danmaku track dispatch (2026-11-28)

- The user confirmed that rolling comments appeared a batch every few seconds. The 100 ms index preserved timestamps; the live scheduler reserved each occupied row for 7.5 seconds even though the text crossed in six.
- Follow the pinned PiliPlus renderer's tail-clearance and catch-up check. Add one dispatcher in front of the tracks for the current screen, side and headset outputs. Side mode tries alternating rails with fallback; accept an event into at most one group and keep active progress on mode changes.
- Acceptance: admit timestamped short comments throughout an existing crossing when the row has room, reject a follower that would collide later, preserve fixed dwell and clock/seek behavior, and bound dense input. No text merging, new settings, or spatial geometry/layer changes in this follow-up.
- Windows debug build and all 627 JVM tests passed. APK v2 signature verified; SHA-256 `2BF6E5E8C9988D4D00809435CCADDA651D20E035F3E3624C3C4AD0CA79F3C02D` (`3bcee1ba` plus working-tree changes). The agent did not install or visually test the APK. On device, replay a dense section in screen mode to check for gaps between arrivals, then switch to side mode and check that rolling comments appear on both rails without duplication.
- On 2026-11-28 the user confirmed that the new dispatch looked good and accepted this revision.

## Wrist quick controls (2026-11-28)

- Replace the left-wrist version display with one three-button panel in cockpit and media room: toggle virtual lights, toggle danmaku, and reset the active scene's screen position. Keep the active danmaku mode, captions, screen size, curvature and playback unchanged.
- Use the center of the panel as the pivot and place it 7 cm toward the headset from the dorsal watch position. Use the active local input pose rather than a fixed scene anchor. Keep standard UI compositor order. The Activity owns the panel lifecycle and commands; `WristAttachedSystem` owns pose and visibility; native panel input owns clicks. No duplicate hit path or video Surface.
- A new app session starts locked. Hold and release the lock control to unlock; an explicit lock button locks it again. Leaving the usable range, losing tracking and leaving the foreground hide the panel and cancel pending input without changing the lock state. This holds across immersive host recreation after a 2D handoff; the choice is not stored on disk.
- Verify the wrist position, hold/release, range transitions, and manual relock using both controller and hand input. The wrist and cockpit console send a target to the scene slider's `setImmersiveBrightness()`, remember one shared last nonzero level, and stay disabled in passthrough. Compare the buttons and slider at the same brightness for the reported missing textures; look for missing textures after brightness returns, not only at zero. Danmaku must follow the playback bar state. With the Workbench open and closed the opposite ray must select only the wrist action. Run the [headset checklist](../../../docs/device-acceptance.md#wrist-001手腕快捷面板) before marking device acceptance.

## Immersive playback tool input follow-up (2026-11-28)

- In cockpit, entering frame mode immediately hides the Transport panel and removes its ray target. Pause and slot events cannot re-open Transport while frame or exact seek owns its place. Closing a tool restores Transport only if requested by the original Dock or playback canvas.
- With the ray targeting the existing playback tools panel, its active option list handles vertical thumbstick scroll. Do not intercept clicks, change the stage or seek, alter the panel anchors, or create another video Surface. Validate in both scenes with the long options and CC lists; volume dragging remains unchanged.

## Skybox brightness regression (2026-11-29)

- The headset report confirmed the panorama became a solid white or gray field when changing scene brightness, including through the existing slider. Sharing the slider's entry point did not address the renderer.
- Spatial SDK 0.13.2 implements `setAlbedoColor()` by binding a solid-color texture to the same `albedo` slot. The shared sky material now keeps its panorama sampler separate from the brightness uniform. The SDK sky sphere, scene lights, and video brightness remain unchanged.
- Acceptance: the same panorama detail remains visible at intermediate brightness and comes back at the previous level after toggling the lights, in cockpit and media room. See the [headset checklist](../../../docs/device-acceptance.md#cockpit-01驾驶舱弹幕与分-p-历史).
- The Windows debug build and 646 JVM tests passed. The APK v2 signature, both original panoramas, and Vulkan 1.1 validation of the packaged sky SPIR-V (including multiview) passed. APK SHA-256 `92D2B1CB555D6B9438B8B2CD111581695B040C2E242AFE20E4AD5361B25901E1` (`0306cac3` plus working-tree changes). Not installed; headset visual acceptance is pending.

## Frame isolation and own-profile entry (2026-11-29)

- Both immersive environments temporarily hide other app panels and remove their input targets in frame mode, including while the tool is temporarily hidden. Keep the stage and optional screen overlays. Exiting restores the requested layout rather than resetting the Dock.
- Selecting My always reveals the Workbench center with the personal or guest route, even after closing Video List from the Dock. A repeated Browse route is not proof that the center panel is visible.
- Reuse existing panel registrations, transforms, layer order and video Surface. See the [headset checklist](../../../docs/device-acceptance.md#playback-002沉浸式盯帧命中与菜单滚动).
- The Windows debug build and 651 JVM tests passed; APK v2 signature verified. APK SHA-256 `E82EE752A795292CBABBD1608155365C20F13E057D4A24CC1C157EC77B629581` (`0306cac3` plus working-tree changes). Not installed or verified on a headset.

## Compact frame tool and normal playback settings (2026-11-29)

- The normal launch of a Debug APK must not expose stage depth, layer order or tap-guard tuning in Transport settings. Keep these options available only with the explicit `debugStagePlaybackTools` launch extra.
- Reduce the immersive frame tool to 86% of its previous linear size in both environments. Keep its center, logical UI dimensions, visibility and input owners, and video output unchanged. Reusing the tool for seek, preview or menus must restore full size. Do not resize the 2D tool.
- The Windows debug build and all 653 JVM tests passed, including the frame tool scale and anonymous guest 1080p fallback cases. APK v2 signature verified. APK SHA-256 `4AE770821BCD59B1005AC47ACBF84928D78188FD35B470FE2CCA837B7F365006` (`0306cac3` plus working-tree changes).
- The user reported that basic operations passed on the headset.
