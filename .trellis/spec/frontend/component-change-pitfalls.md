# Component Change Pitfalls

Source review date: 2026-11-26; playback stage reviewed again on 2026-11-28.
Use this code-spec before changing a shared component, an app host, component
metadata or its documentation. It records
existing contracts and prevention rules; it does not authorize completing an
unimplemented feature or operating a headset/account.

## 1. Scope / Trigger

Apply this checklist when a change crosses component/state/host boundaries,
changes input or media ownership, or updates a component's status in the docs.
For the current inventory and usage examples start at the
[Component Catalogue](../../../docs/components/README.md), then read the
[shared UI](../../../docs/components/shared-ui.md),
[core](../../../docs/components/core.md) or
[app](../../../docs/components/app.md) handbook.

Before editing, record one observable acceptance target and inspect the direct
call chain: state/reducer -> host callback -> UI -> existing verification.
Finish one coherent slice before compiling. If the requested behavior changes,
update the task PRD and target before extending the patch. Follow the
[Trellis workflow](../../workflow.md) for task/context/check/spec bookkeeping;
do not reset another task or discard unrelated WIP to make a check green.

## 2. Signatures and ownership checkpoints

These are existing entry points to inspect, not a new abstraction or second
implementation:

| Boundary | Actual entry points / data | Owner to preserve |
| --- | --- | --- |
| Component metadata | `LibraryComponents.descriptors`, `AppComponentCatalogue.descriptors()`, `ThemeComponentRegistry.of(...)` | The module implementing the component supplies its descriptor |
| Theme admission | `ThemeJsonParser.parse(text)`, `ThemeValidator.validate(theme, catalogs)`, `ThemeValidator.inspect(theme, catalogs)` | Core produces values/issues; app supplies real external catalogues |
| UI composition | `ComponentCompositionResolver.resolve(group, registry)` | Pure ordered result; a host must explicitly consume it |
| Video / geometry | `PlayerSession`, `PlaybackStageController.setParameters(...)`, `flush()`, `PlaybackStagePanelRenderer.apply(...)` | Single player/output owner and one production geometry commit path |
| Stage text / transparency | `updateStageDanmakuMesh(panel, geometry)`, `PlaybackStageTransparency.orderPanelAperture(config)` (on the selected role) | Retain the text mesh and order transparent scene materials; do not change layer geometry or hit targets to fix visual stacking |
| Field / keyboard | `AppInputController.dispatch(action, epoch, hostAdmitted)`, `AppInputField`, `InputComposer.reduce(state, action)` | Field owns document; controller owns binding/generation; engine worker owns conversion |
| Spatial manipulation | `SpatialManipulationBinding`, `SpatialManipulationSystem`, `SpatialPoseModifier.modify(...)` | One admitted session and final pose/geometry commit per root |
| Account actions | `EngagementController.claim(...)`, `claimEntry(...)`, `EngagementSession.forAction(admitted)` | Captured account/video identity and visible host lease |

Consult source signatures before copying a design example. In particular,
`SpatialPanelShell` has an `overlay` slot, not an `actionBox` parameter.
The actual right context rail is `ImmersiveRightPanel` in a Compose
registration, even though the app catalogue still contains an old XML
`implementationRef`. Fix documentation against source; a docs-only task must
record stale Kotlin metadata without changing it.

## 3. Contracts and recurring pitfalls

### 3.1 A descriptor or fixture is not a runtime implementation

`ThemeComponentRegistry` is a descriptor lookup, not reflection, a Compose
factory or scene creation. `ThemeComponentRegistry.of` uses `associateBy`:
duplicate IDs overwrite previous values rather than throwing. Keep directory
uniqueness and normalized case/dash collision checks before relying on it.
Three app entries are explicitly unimplemented; 18 theme IDs have no registered
implementation. The current sets and naming rules are in the catalogue.

`ThemeParseResult.isUsable` checks parsing-level errors. It does not substitute
for semantic validation. `validate` returns ERROR issues; use `inspect` to see
WARNING issues and the independent overlay topology report. Omitting an
anchor/entity/component/surface catalogue skips that existence check. Missing
grab verification evidence can still produce an inspect warning. Never invent
catalogue members or headset records to make the default fixture look deployed.

Source:
[catalogue implementation](../../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeCatalogs.kt),
[validator](../../../spatial-workbench-core/src/main/kotlin/com/m0e_n00b/spatialworkbench/core/ThemeValidator.kt),
[directory tests](../../../app/src/test/java/com/m0e_n00b/viriviri/AppComponentCatalogueTest.kt).

### 3.2 Reuse must not transfer platform ownership into a library

Core stays pure Kotlin; shared Compose receives core values, visual tokens and
callbacks. `ViriViriAppState`, Bilibili, Activity routing, Media3, platform input
connections and Spatial entities stay in app. Do not move an app-specific
composable into the shared module while retaining those imports.
Run the [boundary check](../../../scripts/verify-component-boundary.ps1) for
library changes. Its pass covers the workbench core/Compose rules, not every
module or a completed multiplatform migration. Existing resource and software
keyboard APIs are reported as portability debt, not a silent portability guarantee.

`StageCoordinator` belongs to the separate playback-stage-core module and is
not the app's current production renderer. Do not introduce a fallback renderer
or interpret its JVM tests as evidence for production geometry.
See [directory boundaries](directory-structure.md) and
[playback-stage-core](../../../playback-stage-core/README.md).

### 3.3 Geometry, visibility and media resources have different owners

Static placement belongs to the authored scene; dynamic host state owns
visibility/input; Compose owns visual state and callbacks. Before changing a
panel, record owner, parent/anchor, visibility state, hit-test owner, relative
depth and video-surface ownership. A keyboard, rail, backdrop or danmaku layer
does not acquire another video Surface or player.

The production controller derives one complete layout, and the renderer applies
the matching video/backdrop/danmaku geometry. Submit/invalidate through that
owner rather than writing a carrier transform from another callback. Raw
curvature and derived effective radius are different inputs: never feed the
scaled effective radius back through raw-control normalization. The rejected
retained-video reshape path is not a reusable recommendation.

Likewise, root movement, keyboard shape and collider changes belong in the
same accepted manipulation pipeline. A native grab observation must not
independently move a target already owned by a controller session. See
[stage geometry](playback-stage-geometry.md),
[Surface handoff](media3-surface-handoff.md), and
[Grab bar and stage manipulation](../../../docs/ui-structure-and-terminology.md) for exact contracts and history.

Cockpit grab-depth input is one part of that controller session. The capturing
controller's vertical stick adjusts the stage's bounded world Z. Consume stage
stick tuning and seek during the capture and until the released sticks return
to neutral. Keep the stage-trigger edge and A shortcut on the same grouped
workbench handler. Reserve A for the workbench in cockpit mode and retain the
original click mask in the media room.

SDK 0.13.2 synthesizes a trigger for select events when the raw buttons are
empty. A hand already reporting squeeze can miss transport and rail click
masks. Extend the click mask only for hands on panels that already accept
clicks. Keep the SDK's held/changed states and input focus intact. An
application-side rewrite of the entire panel stream made pinch input fail on
the headset. Combine pinch bits into one held state only for the stage's
trigger edge, and admit native grab only through the existing grab-bar collider.

### 3.4 Input callbacks must retain the identity of the rendered host

The original field is the sole document owner. `InputReadout` is an explicitly
opted-in, bounded read-only projection, never a second editor; password values
must not enter it. Keep keyboard controls non-focusing. Finishing/collapsing a
console must not release a newer field's connection or steal its focus.

Capture the epoch and admission predicate when the UI callback is created.
Do not obtain a fresh lease inside an old click callback. Queued commands must
recheck binding, generation and host admission both before engine work and
before applying the result. Candidate IDs represent a particular revision and
consumption range; do not select by label or reuse an old candidate after
another field/language/session takes ownership.

The current `CinemaInputConsole` expands hidden candidate remainder over the
letter-board area, controlled by `InputConsoleSkin.expandedCandidatesCoverBoard`.
The collapsed band fits natural-width chips and reports the visible count;
the expanded grid must not duplicate those chips or enlarge/reposition the
keyboard. Preserve fixed composition/candidate heights. Do not copy an older
popup-above-the-strip design as if it were current behavior.

Source: [controller](../../../app/src/main/java/com/m0e_n00b/viriviri/AppInputController.kt),
[console binding](../../../app/src/main/java/com/m0e_n00b/viriviri/AppInputConsole.kt),
[candidate UI](../../../spatial-workbench-compose/src/main/java/com/m0e_n00b/spatialworkbench/compose/SearchComponents.kt).
For lifecycle/field options see [component guidelines](component-guidelines.md)
and [input engine](../../../input-method-engine/README.md).

### 3.5 A sent write and a replaceable read have different lifecycles

Capture the actual UID, session revision, BV/aid, generation and current view
lease before an account mutation. cid is not aid. Recheck original scoped
cookies/CSRF and visible-host admission immediately before request body bytes;
never resolve a new current account inside deferred work. A canceled read must
not clear a newer request's loading state; an old completion must not publish
into a new account/video/window.

Do not cancel and resend a POST merely because the host changed or a timeout
occurred. Missing/malformed status or transport uncertainty is UNKNOWN;
explicit rejection and accepted code 0 are different outcomes. Keep unresolved
locks outside evictable read caches. A missing hot-list comment does not prove
failure, and acceptance does not prove moderation/public visibility. Preserve
the existing read reconciliation and exceptional acknowledgment boundary.
Follow/vote/comment identities and receipts remain their own domains.

See [account engagement](account-engagement.md) for the complete state machine,
limits and protocol boundaries; [login](bilibili-login.md) owns authentication.
This rule is a static contract review target, not permission to send real writes.

### 3.6 Reproduce the failure at the layer that owns it

- **The sky or environment turns white when moving the brightness slider.**
  In Spatial SDK 0.13.2, `setAlbedoColor()` replaces the material's albedo
  binding with a solid-color texture; the built-in textured-unlit shader
  does not multiply the panorama by a tint. Do not use that setter to dim a
  textured sky. `ImmersiveSky` binds `skyPanorama` at initialization and on
  scene selection; brightness only updates the separate `skyBrightness`
  shader uniform. `applyEnvironmentLighting()` still owns the scene lights.
  Preserve GLXF mesh bindings and the plants' lit base-color textures. Check
  the panorama detail at intermediate brightness on both scenes and through
  a light toggle; merely getting darker does not prove the texture survived.
  Radial stretching at the skybox poles belongs to panorama projection.
  The separate display slider dims the video layer and UI compositor layers
  in RGB without changing their opacity. Cockpit stage text and world-depth UI
  dim in the Compose draw pass. Reapply the current factor after layer replacement.
  [Current environment and navigation](../../../docs/ui-structure-and-terminology.md)
- **Visible ray with an invisible dot.** The SDK draws the ray and dot from
  its native hit on the `MeshCollision.LineTest` video aperture in both scenes.
  Application trigger and stick handling uses the full stage and respects
  closer interactive panels. Check the native video hit and the successful
  `appliedLayout` before changing a visual or collision offset. Check the
  centre and edges at minimum size and maximum distance, flat and curved.
  [Ray troubleshooting](../../../docs/immersive-ray-hit-troubleshooting.md)
- **Danmaku stops across modes for the same video.** First check whether
  `DanmakuStreamSource` has a failed or started-but-stalled current window.
  While playing with danmaku visible, the source can retry within its bounded
  per-window budget. Queued requests and successful empty windows remain
  valid. Preserve request and attempt identity so late responses cannot
  overwrite a replacement. When only curved screen text is wrong, reproduce
  the geometry issue above. Keep event admission and seek on media time,
  with flight and fixed-text duration driven by `DanmakuFlightClock`.
  Check 0.5×, 1×, 2×, pause, seek, and mode changes on the same video.
  [Ray troubleshooting and shared-window recovery](../../../docs/immersive-ray-hit-troubleshooting.md)
- **Multipart uploads appear as duplicate local history rows.** Group local
  Bilibili history by upload, keep the latest complete record including its
  part and progress, and compact existing local records when reading.
  Exact playback identity still includes the part. Exercise both an existing
  local store with duplicates and subsequent writes to different parts.
  [Local history implementation](../../../app/src/main/java/com/m0e_n00b/viriviri/WatchHistory.kt)

### 3.7 Playback stage regression triage

Keep screen geometry, decoder output and drawing order as separate checks.
Use the same video and controls in the cockpit and media room before changing
an anchor or adding an environment-specific code path.

| Symptom | What failed or can explain it | What to check first / what to preserve |
| --- | --- | --- |
| At 70% / 1.5 m, text goes flat, jumps in Z or no longer scales | The old text path paired `reshape()` with an axis-origin pose; if the previous flat mesh was still installed, the pose moved it by a whole radius. This explains the displacement, not why native reshape left old geometry. | Compare actual text vertices and carrier Z for flat and curved at fixed scale. Both scenes use one surface-origin text mesh with centre vertex Z = 0; upload new vertices in place, and never subtract the radius from its carrier. Only the SDK video and backdrop use the axis origin. |
| Video edge gets clipped or its centre moves during zoom | Reshaping a retained video object, scaling it alone, or updating the aperture and compositor separately all failed to keep them aligned in previous candidates. | Compare aperture and compositor against the same final width, height and radius, not just a logged pose. Create both from one `PanelShape` on a fresh presentation and keep ECS world scale at 1. Do not add another aperture, crop, or multiplier. |
| On a curved 9:16 video, glyphs disappear at the sides | A shared alpha-only text compositor path could still clip text at the video edge. A correct fitted video shape does not make a full-width text viewport. | Verify text UVs span [0,1] over the full viewport, with its own premultiplied colour pass, no independent text compositor layer and no depth writes. Turn the head to verify glyphs beyond both video edges; subtitles still align to the fitted picture. |
| Paused picture advances during size, aspect or curvature changes | Changing the decoder Surface can make Media3 render a new frame while paused. Retaining it only for uniform zoom left a rebind on other shape transitions. | Compare decoder Surface identity, actual picture/frame marker and player position separately. Retire only the video presentation; a geometry commit must not rebind output or seek. |
| Text aligns with the screen but covers Workbench | A compositor `zIndex` cannot order a scene colour mesh. `PanelRegistration.config` was also bypassed for the pinned SDK's relevant typed registrations. | Check the actual settings conversion and scene material order. Preserve SDK alpha apertures, panel Z and hit tests; do not hide the entire overlay or use a depth-writing mask for transparent UI gaps. See [scene material order](playback-stage-geometry.md#scene-material-order-2026-11-28). |
| Workbench still responds to hover and click and the short ray is visible, but the hit dot is gone | Workbench's `ALPHA_BLEND` aperture was ordered after the translucent SDK cursor. The dot overlaps the aperture; the short ray near the controller need not. | Check scene material order before collisions or Z offsets. Keep backdrop, stage text and Workbench apertures below the SDK cursor; verify the dot and the accepted text order together. |

[Component owners](../../../docs/components/app.md#71-生产舞台) ·
[Production render path](../../../docs/production-stage-rendering.md) ·
[Geometry/device regression](../../../docs/device-acceptance.md#cockpit-z舞台弹幕-z-偏移回归) ·
[Workbench occlusion/device regression](../../../docs/device-acceptance.md#cockpit-order幕布文字与工作台遮挡).

## 4. Validation and error matrix

| Trigger / symptom | Reject or preserve | Evidence to inspect |
| --- | --- | --- |
| Added descriptor, no reachable render path | Mark contract/unconnected, not implemented | Descriptor -> actual registration -> UI caller |
| Duplicate component ID | Do not accept overwritten lookup as valid | Directory uniqueness and normalized collision assertions |
| Parsed theme with no external catalogues | Do not claim anchors/entities exist | Real host catalogue plus inspect report |
| Missing panel during geometry update | Keep latest pending complete layout; no partial acknowledgment | Controller/renderer readiness and resource identity |
| Curved or scaled video change | Preserve full-frame sampling and single output owner | Raw controls -> derived geometry -> production commit |
| Correctly shaped text covers Workbench | Preserve geometry, clock, alpha and hit tests; verify scene material order separately | `withLayerOrder` and `PlaybackStageTransparency`; headset overlap with real text and transparent gaps |
| Old field/epoch/host callback | No edit, submission, pose or visibility transfer | Captured lease and recheck on both async boundaries |
| Candidate expansion | Keep keyboard geometry and editor focus | Natural-width visible count and hidden-remainder grid |
| Account/video/route changes before POST bytes | Refuse stale admission | Original session/identity and visible lease |
| POST result unknown | Keep lock; do not automatically resend | Outcome ledger and fresh matching read |
| Design sample disagrees with current signature | Correct current docs; label historical design | Exact source declaration and actual call sites |
| Existing dirty or untracked file | Preserve unless directly in scope | Before/after file hashes and scoped diff |

## 5. Good / base / bad cases

Good: a component API change is implemented through reducer, host and UI in one
slice; its descriptor and usage example match actual registration and ownership.
The current-state diagram and appropriate topic spec are updated together.

Base: a documentation-only change fixes a stale slot name and links a real
source signature. Source, scenes, resources and build inputs remain unchanged;
verification consists of links, symbols, coverage and diff checks.

Bad: a descriptor and fixture test pass are reported as a working theme renderer;
an old keyboard callback captures a new active lease; a coin timeout triggers a
second POST; or a narrow Markdown edit rewrites the entire file's line endings.

## 6. Verification and documentation synchronization

Use the cheapest check that catches the changed risk. Run Android verification
on Windows, after the complete slice, not after each small edit.

| Change scope | Verification target |
| --- | --- |
| Documentation only | Relative file/anchor links, documented symbols and defaults, descriptor/source coverage, `git diff --check`; no Android build |
| Pure reducer / utility | Relevant JVM test task and boundary checks where applicable |
| Shared Compose | `:spatial-workbench-compose:testDebugUnitTest` |
| App behavior, resources, panel registration, scene export or cross-module behavior | One coherent `.\scripts\build-windows-debug.ps1` pass after targeted checks |
| Actual spatial/media/account result | Separate authorized headset or protocol acceptance; build success is insufficient |

For future authorized automated checks, assert stale epoch/lease rejection,
identity-safe output replacement, one pose commit per root, preserved unknown
outcomes, and directory/reference difference sets. Reuse existing coverage;
do not add implementation-mirroring tests for reversible doc/style changes.
Historical task-specific test/device restrictions remain evidence for that
task; assess current user authorization and project rules before any execution.
Installation, launch and device mutations still need explicit current-turn user
authorization. Never run real account writes as incidental verification.

Before exact edits, read the target block and record LF/CRLF and encoding.
Preserve that convention. If normalization is needed, use one explicit UTF-8
without-BOM conversion and check `git diff --numstat` so a narrow edit cannot
hide a whole-file rewrite. Inspect pre-existing changes before staging;
never stage unrelated user files or treat all dirty files as this task's work.

When panel registration, ownership, depth, layout constants or route/state
contracts change, synchronize the matching sections and diagrams in
[UI structure](../../../docs/ui-structure-and-terminology.md), the
[coordinate reference](../../../docs/spatial-coordinates.md) where applicable,
the component handbook and the corresponding Trellis spec. Link
[target architecture](../../../docs/immersive-ui-low-code-architecture.md) and
[workbench prototype](../../../docs/prototypes/workbench/README.md) rather than
copying design vocabulary into runtime facts. Every backticked runtime symbol
in the UI structure document must resolve in source; table labels and status
tags do not introduce new APIs.

## 7. Wrong vs correct

Theme verification, with `theme` and actual `catalogs` supplied by the caller:

```kotlin
// Wrong conclusion: this does not verify host references or warnings.
check(ThemeValidator.validate(theme).isEmpty())

// Correct: inspect actual references and retain warning evidence separately.
val report = ThemeValidator.inspect(theme, catalogs)
check(report.isValid)
val warnings = report.warnings
```

Input callback construction inside the console's existing render scope:

```kotlin
// Wrong: deferred work silently uses whichever editor/host is current later.
val staleKey: (InputAction) -> Unit = { action -> controller.dispatch(action) }

// Correct: retain this render's epoch and admission; controller rechecks them.
val epoch = state.epoch
val admitted = captureInputAdmission()
val onKey: (InputAction) -> Unit = { action ->
    controller.dispatch(action, epoch, admitted)
}
```

Wrong: a coroutine catch block retries a coin/comment/follow POST after a
transport exception. Correct: preserve its original identity and UNKNOWN
outcome, release only the pending transport ownership, and follow the existing
read/acknowledgment contract without automatic resubmission.

Wrong: edit runtime code to match an outdated diagram during a docs-only task.
Correct: verify the source chain, update the diagram/usage claim, and explicitly
record any stale implementation metadata or unconnected design as such.
