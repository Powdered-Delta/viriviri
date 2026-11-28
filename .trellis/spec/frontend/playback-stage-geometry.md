# Playback Stage Geometry

## Curvature input boundary (2026-10-21 clarification)

Flat and cylinder shapes switch automatically through curvature input. Raw control
radius is inclusive from 1.5 to 8 metres: exactly 8 remains a cylinder; only a
radius above 8 becomes Flat. From Flat, the first finite positive tightening delta
enters Cylinder(8) exactly, without subtracting that delta. Further tightening
reduces radius; loosening increases it and crosses into Flat only above 8.
Zero/non-finite input leaves the state unchanged; loosening Flat stays Flat.

Persistence decoding, app controls and core raw normalization must agree at the
inclusive maximum. A raw radius of 8 at scale 2 produces an effective radius of
16, still curved. Never apply the raw threshold to the derived effective radius.
Cover the actual control-to-codec-to-host-to-layout path as well as boundary
transitions. Historical SDK rebuild Gate A failed headset clipping alignment. Exercise the
current cockpit shape and compositor policies with the visual checks below.

## Whole-group similarity scaling (2026-10-21)

Raw control/persistence curvature stays in PlaybackStageParameters. The controller
bakes scale once into width, height, effective radius and surface separations.
Effective radius = raw radius * scale. `PlaybackStageLayerGeometry.baseLocalZ`
is the already-scaled surface separation. SDK axis-origin video/backdrop
carriers use that base minus effective radius when curved. Surface-origin text
and all flat layers use the scaled base directly.
The stage parent chain and video footprint stay at unit scale. Never pass effective radii through fromRadius:
raw 7.9 at scale 2 renders radius 15.8 without becoming flat, and raw 1.5 at
scale 0.7 renders radius 1.05 without a minimum clamp. World parent translation
is not scaled. Preserve the accepted full-frame texture mapping. Headset aperture
drift acceptance remains separate from mathematical and build verification.

## 1. Scope / Trigger

Stage scale, source/target aspect, curvature, layer separation and panel readiness.
This is runtime ownership, not static scene authoring. Existing scene hierarchy,
visibility/input owners, compositor policy and Media3 output ownership stay separate.

## 2. Signatures

```kotlin
PlaybackStageController<T>(widthMeters, heightMeters, resolve, commit)
setParameters(PlaybackStageParameters(scale, targetAspect, curvature))
setVideoSize(width, height, pixelWidthHeightRatio)
setDanmakuDepth(value)
invalidate()
flush()
close()
PlaybackStagePanelRenderer.apply(layout, panels): Boolean
RetainedStageVideoOutput<Output, Presentation>.updateGeometry(next: PlaybackStageLayerGeometry)
updateStageDanmakuMesh(panel: PanelSceneObject, geometry: PlaybackStageLayerGeometry)
```

## 3. Contracts

- App-state and video-size callbacks only submit inputs. The controller serializes
  input changes and frame commits and keeps one immutable derived layout.
- The geometry system resolves VIDEO/BACKDROP/DANMAKU before any commit. Missing
  panels retain pending work; no independent video/overlay applied flags exist.
- Commit the newest complete layout, coalescing intermediate inputs. A replaced
  panel identity requires replay even if inputs did not change. False commit stays
  pending. Close prevents further resolution/commit and drops retained identities.
- Renderer owns all live shape, UV and carrier-pose mutations. Registration
  factories use controller geometry but do not acknowledge application.
- Video, backdrop and shared danmaku/caption output consume final per-layer
  geometry from `PlaybackStageLayout`. `PlaybackStagePanelShapeOptions` maps
  SDK configuration; text uses the same final width/height/radius in its vertex writer.
  Only the renderer creates the video shape and sets its axis pose; the host
  owns the decoder output and attachment.
- The SDK video aperture and layer share the final `videoContent` shape and
  sample the full frame (`videoTextureCrop` is `Crop.NONE`). The renderer does
  not crop the live video output; it clears crop on the retained backdrop after
  reshape. Danmaku vertices map the full viewport to UV [0,1]. A fixed 1920x1080 pixel
  budget does not prove FIT bars in a direct decoder Surface. Do not derive a
  UV crop from source/output aspect or divide physical dimensions by UV.
- Local child rotations are identity. For text, local vertex Z is
  `r * (cos(arcX / r) - 1)`, and the ECS carrier stays at its scaled base.
  Applying the SDK's axis offset to a stale quad or the surface-centered
  text mesh moves the entire overlay by the radius. Update stage/bar spacing
  before writing poses; ECS `TransformParent` propagates them. Do not write
  native position/rotation as another source of truth.
- Preserve the player, decoder `PanelSurface` and UI Panel/Surface/Display.
  For any changed video geometry, one new SDK `PanelShape` builds both the aperture
  and compositor on a fresh presentation using the same decoder output. Never use
  `reshape()`, geometry-driven player rebinding, local multiplier or world
  scale/footprint to resize the video. Identical video geometry is a no-op.
  Stage pose and visibility remain ECS-owned. Both scenes use `MeshCollision.LineTest` on the video
  carrier for the native cursor. Stage actions use the full stage viewport
  through `AnalogMediaStageTuningSystem`, which yields to eligible foreground targets.
  Render-policy/debug depth/reset changes must go through submit/invalidate.

## 4. Validation / Error Matrix

| Condition | Required result |
| --- | --- |
| Non-16:9 source | Full decoded-frame UVs; source aspect belongs in physical shape |
| One panel missing | No geometry commit; newest layout retained |
| Parent/components unavailable | Renderer returns false; revision stays pending |
| Panel replaced | Replay whole current group |
| Curvature changes, aspect unchanged | New layout still commits |
| Curved zoom or aspect change | One final `PanelShape` for aperture/layer; the same decoder Surface remains bound |
| Resize returns to creation geometry | Same decoder Surface, no accumulated scale or Z correction; text retains the same mesh |
| 9:16 curved source | Screen danmaku draws across the full 16:9 viewport, including outside the fitted video |
| Front UI overlaps correctly aligned text | Order scene materials separately from compositor layers; keep both geometry and UI alpha intact |
| Native commit throws | Do not acknowledge revision; propagate failure |
| Activity destroyed | Close controller before SDK teardown |

## 5. Good / Base / Bad Cases

- Good: portrait + scale + radius inputs arrive before panels; one complete latest
  layout lands after readiness, with full-width danmaku.
- Base: unchanged input/identity on idle frames produces no reshape.
- Bad: resetting only carrier Z before the matching flat shape arrives; or marking
  aspect diagnostics applied when one native panel never received the geometry.

## 6. Tests Required

PlaybackStageControllerTest covers delayed/missing panels, latest-input coalescing,
replacement, failed commit retry, curve-only changes, debug changes, disposal and
actual SDK pose composition under rotated parents. Geometry tests cover aspect,
pixel ratio, complete-frame sampling and full-stage danmaku. Run Windows debug verification.
`PlaybackStageOverlayGeometryTest` replays a portrait source through flat,
multiple effective radii and scale changes. Exercise the text vertex/UV writer
and the video presentation owner from non-unit creation sizes, validating width,
height, output identity and absolute center Z, not just the carrier-pose delta.
It also checks relative material order, SDK alpha/shape preservation and the
opaque video/mesh-only exclusions. For SDK upgrades, re-check the actual panel
settings call path, alpha mesh creation, native cursor material order, layer scaling
and native mesh collision.
See the [current coordinate contract](../../../docs/spatial-coordinates.md#52-当前实现约束2026-11-27).
JVM tests do not verify headset pixels. Native short-ray and cursor feedback were confirmed in a headset
check; the full set of distance, scale, curvature and text-clipping cases
still needs visual coverage. See the [ray troubleshooting record](../../../docs/immersive-ray-hit-troubleshooting.md).

## 7. Wrong vs Correct

```kotlin
// Wrong: pose-only debug bypass plus independent overlay retries.
video.setPosition(flatPosition)
overlayPending = true

// Correct: replace all desired tuning values; frame owner commits one layout.
controller.setParameters(parameters.copy(curvature = PlaybackStageCurvature.Flat))
// PlaybackStageGeometrySystem.execute(): controller.flush()
```


## Production rendering

One production rendering path replaces the rejected custom aperture and removes
SDK_REBUILD/LEGACY runtime selection and SDK diagnostic backend. Core interfaces
remain contracts only; there is no app adapter or fallback backend.

`PlaybackStageGeometrySystem` schedules the latest-value main-thread commit
at a 33 ms target interval. The video ECS entity, visibility, input and decoder
`PanelSurface` stay in place. `RetainedStageVideoOutput` only replaces the presentation.
There is no independent video aperture, extra UV scaling, player recreation,
prepare, reload or seek. The Activity binds output only at lifecycle/handoff boundaries
and detaches it before destroying it. A failed presentation retries on the retained output.

Stage danmaku and captions share retained Compose View/Display/Surface output,
1280x720 dp at 160 dpi with no glass. In both scenes `createStageDanmakuMesh` directly draws the
premultiplied Compose texture (RGBA, no depth writes) without a compositor layer or backing mesh.
It must not depend on another panel's alpha aperture. Never choose a renderer by environment
for screen danmaku.

Crossing the cockpit boundary invalidates the existing geometry commit for
placement, not for changing the renderer or replacing View/Display/Surface. The stage
danmaku shape uses the full viewport and the shared effective curvature.
`updateStageDanmakuMesh` changes vertices on the existing mesh, with fixed
topology across flat and curved modes; do not call `reshape()` on text.
Only the retained backdrop uses `reshape()` in the geometry batch.
The SDK video mesh, video layer and native hit share the video carrier in both
scenes. Video keeps its own aspect-fitted compositor and aperture.
Backdrop, rail, and helmet retain their separate material and output
contracts. Headset checks must verify edge cropping, readability and scene
occlusion in both environments, including glyphs outside narrow video. For a repeatable curvature-dependent fault, compare
flat and multiple radii at the same stage size before changing renderer geometry.
For persistent blank output across modes, inspect shared window load state before
changing materials or mesh coordinates. `DanmakuStreamSource.recoverCurrentWindow`
can retry a failed or stalled current window while rendering is enabled and playback is active.

Only derived ECS local poses are written; TransformParent
propagates world transforms. Successful resource replacement is acknowledged
using the new panel identity. appliedLayout exists only after complete success,
is cleared on failure/missing panel/close and is used for geometric input.

Test replacement during commit without duplicate UI replay, latest request after
native failure, closed owner and existing scale/aspect/pose/resource contracts.
Exercise the production danmaku render mode and shape conversion on flat and
curved layouts, including the 70% / 1.5 m preset (effective radius 1.05 m).
Headset acceptance remains necessary for actual content, aspect/portrait,
foreground occlusion, video hide/restore and 2D/VR route handoff.

## Rejected video reshape candidate (2026-10-23)
Media3 1.4.1 resets first-frame state on any changed output and may render a frame
while paused. A retained decoder Surface with SDK video reshape was tried, but
FAILED headset checks: scale desynchronizes and entering a curve disappears.
That candidate was withdrawn. Replacing only the aperture mesh also failed on
device. The subsequent retained-zoom candidate reproduced flat or missing
curved text, and still replaced decoder outputs across shape changes. The
current path has a new presentation on the same media `PanelSurface`, without
using `PanelSceneObject.reshape` or independent aperture and layer writes.

Detailed failure record: [video reshape failure](../../../docs/video-reshape-failure-2026-10-23.md).
Only backdrop still uses retained UI reshape. Verify scale alignment, curved
visibility and paused-frame retention together on the headset.

## Historical headset rejection of the standalone aperture
At 5997374d31135c822985cad6a6903f750dc079ac the user reported that the custom video aperture did not follow curvature, danmaku geometry drifted in Z, and scale still differed. The 292 batches and Inspector snapshots came from the earlier shared-carrier APK. See the [historical handoff](../../../docs/playback-stage-handoff-2026-10-21.md) for both builds. A separate surface-centered cockpit text mesh passed mathematical tests but later drifted on headsets; text at 70% / 1.5 m was reported as flat and too near. The later shared alpha-only compositor path corrected the drift on device but still clipped outside portrait sources. The user subsequently accepted the geometry/output fixes using the current shared color mesh and retained decoder output; see [COCKPIT-Z](../../../docs/device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归). Do not extend that acceptance to the separate Workbench-order change.

## Creation-time compositor policy (2026-10-27)

The PanelRegistration.config candidate FAILED user acceptance at 2f1a487f:
stage group still covered workbench. Bytecode of the pinned 0.13.2 typed
registrations (ComposeView/LayoutXML/Activity/Intent) constructs PanelSceneObject
from settingsCreator.toPanelConfigOptions directly, bypassing config modifiers.
Therefore assign ordering inside PanelSettings.toPanelConfigOptions via
withLayerOrder: workbench 4, backdrop 2; video keeps 1. Screen danmaku is no longer a compositor layer. All creation,
retained UI reshape and diagnostics consume that same factory result. Never
mutate a diagnostic config to make it appear correctly ordered. The configuration
path and headset acceptance are tracked separately; see COCKPIT-ORDER below.
Do not rely on a delayed one-shot reshape after GLXF load: Activity/Intent panel
objects may not exist yet and skipped panels never receive that write. Keep
visibility, geometry, renderer materials, data and clock investigations separate.

### Scene material order (2026-11-28)

`LayerConfig.zIndex` orders compositor layers, not scene meshes. `ALPHA_BLEND`
does not write depth; an overlapping text mesh can therefore still appear in
front of a panel even when that panel's compositor index is higher.

- `PlaybackStageTransparency.applyTo(material: SceneMaterial)` sets
  `SortOrder.TRANSLUCENT` and `setRenderOrder`: `BACKDROP(-3)`, `TEXT(-2)`,
  `WORKBENCH(-1)`, then the SDK cursor at its default offset 0.
  This is a back-to-front material order within one scene
  sorting category, not extra layer indices or physical Z positions.
- The pinned `IsdkDefaultCursorSystem` creates both cursor variants in the
  translucent category without overriding their default offset. Raising the
  Workbench aperture to +1 let the later hole-punch cover the hit dot while the
  short ray, hover and clicks still worked. Keep the complete app order below 0
  (SDK minimum -3); do not change hit ownership or move the cursor to solve this.
- `PlaybackStageTransparency.orderPanelAperture(config: PanelShapeConfig)` is
  applied via `withLayerOrder` for the default policy. Skip mesh-only panels
  and non-`ALPHA_BLEND` layers (including OPAQUE video). Resolve the default
  `generateSceneMeshCreator()` before assigning `sceneMeshCreator`; under
  0.13.2 an already assigned creator bypasses default alpha/texture setup.
  Delegate SDK shape, shader, blend and depth behavior; adjust only the
  generated mesh's material sort settings.
- Do not move a carrier, change blend/depth-write mode, or hide all text to
  mask overlap. [COCKPIT-ORDER](../../../docs/device-acceptance.md#cockpit-order幕布文字与工作台遮挡)
  and [COCKPIT-POINTER](../../../docs/device-acceptance.md#cockpit-pointer工作台射线落点)
  cover panel content, transparent gaps, uninterrupted text and the native dot
  in both scenes. The user confirmed both reported fixes on 2026-11-28; the
  checklist includes cases not individually reported as tested.
  Configuration/unit success is not headset acceptance.

References for the pinned SDK: [LayerConfig](https://developers.meta.com/vr/reference/spatial-sdk/v0.13.2/com_meta_spatial_runtime_layerconfig/),
[PanelShapeConfig](https://developers.meta.com/vr/reference/spatial-sdk/v0.13.2/com_meta_spatial_runtime_panelshapeconfig/),
[SceneMaterial](https://developers.meta.com/vr/reference/spatial-sdk/v0.13.2/com_meta_spatial_runtime_scenematerial/),
[IsdkDefaultCursorSystem](https://developers.meta.com/vr/reference/spatial-sdk/v0.13.2/com_meta_spatial_isdk_isdkdefaultcursorsystem/).
For symptom-first checks, see [component pitfalls](component-change-pitfalls.md#37-playback-stage-regression-triage).

## User acceptance recorded (2026-10-27)
After 7251ff89 the user explicitly reports all three P1 items accepted, including
UX-007. Keep the earlier 2f1a487f rejection as history. This acceptance is user
headset feedback, separate from build/static evidence; no agent device operations.
The right-rail empty-context default add-on does not change rendering or geometry.

## Environment-specific placement

Cockpit bounds constrain the existing grab binding and the parameters before the normal stage
geometry commit. Environment switching restores the original anchor and parameters without
editing the user's room settings or starting a new playback session. The cockpit information
panels use authored world anchors, including the near, fixed transport anchor.
When cockpit size changes, move the grab root by the difference in bar offsets within the
geometry commit so the accepted stage centre stays within the same vertical range.
Dock actions update host visibility, and only the two right-column content actions share
a slot. Side, stage and headset danmaku share the single stage playback clock and
scheduler. Side rails use scene depth and extend behind the stage. Decorative HUD and
danmaku panels must remain non-hittable.
