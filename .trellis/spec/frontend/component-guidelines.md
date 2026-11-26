# Component Guidelines

> How components are built in this project.

---

## Overview

App UI is shared between the Horizon OS 2D host and immersive panel hosts.
App components may receive ViriViriAppState; reusable workbench-compose components
receive core values, visual tokens and callbacks and must not depend on that app
type. UI does not own protocol calls or media output.

---

## Component Structure

### Convention: Maintain the source-backed component catalogue

Use [Component Catalogue](../../../docs/components/README.md) as the documentation entry point.
The shared UI handbook lists every LibraryComponents descriptor; the app handbook
distinguishes AppComponentCatalogue metadata, actual panel registration and legacy code.
Update the matching row and usage contract when an API, owner, default or lifecycle changes.
Include state owner, parameters/slots, callbacks, error behavior, a real source link and
verification scope. A descriptor is metadata, not proof of runtime wiring. Mark declared
but unimplemented entries explicitly and retain unresolved theme IDs as gaps.
For spatial panels, link the current entity tree, depth and input ownership in
docs/ui-structure-and-terminology.md rather than duplicating geometry constants.

Before developing or modifying a component, read
[Component Change Pitfalls](./component-change-pitfalls.md). It connects directory
metadata to runtime wiring, generation-bound input, captured account mutations,
geometry/media ownership and the smallest appropriate verification scope.
Use its error matrix and wrong/correct examples alongside the linked specialist
specs; a catalogue row or passing fixture is not runtime acceptance evidence.

### Convention: Host actions as callbacks

**What**: UI components expose callbacks for platform actions such as entering
immersive mode or returning to the 2D panel.

**Why**: The same UI can be hosted by Meta today and PICO later without
importing vendor SDKs in shared UI code.

**Example**:

```kotlin
@Composable
fun BrowseScreen(
    videos: List<VideoSummary>,
    onSelectVideo: (VideoId) -> Unit,
    onEnterImmersive: () -> Unit,
) {
    // Render shared UI only.
}
```

### Convention: App-owned input and offline conversion

AppInputField bridges Compose TextFieldValue to a lifecycle-bound InputConnection
using InterceptPlatformTextInput (Compose 1.7.3). The owning field is the only
document source. AppInputController retains the active connection/input session and
an explicitly opted-in bounded read-only InputReadout for search and comment TEXT fields.
The readout is a separate transient flow, never a second document or global UI state;
passwords never enter it, ViriViriUiState, prediction, history or logs.

InputComposer and InputEngine contracts live in spatial-workbench-core. The
input-method-engine Android library contains Wolvic-derived Pinyin lookup and
OpenWnn Japanese conversion, with pinned offline assets. Run all SQLite / JNI
operations on the controller's single worker and close them on that worker.
Tag asynchronous commands with the target generation, reject stale candidates,
and perform connection edits on the UI thread. Candidate IDs identify a specific
consumption range, not just the resulting text.

InputKeyboardLayout selects a three-column text keyboard or a telephone-style
digit pad from the active field. Keep the action label in sync with the reducer
and use the field's selected keyboard mode for caret changes and login Next.
Chinese predictions use the active session purpose; the search ranking promotes
exact domain entries while ordinary text retains the base ranking.
An explicit InputFieldHandle.system() / controller system action forwards the field's platform request. System text changes must not
silently submit a search. Generic callers must expose that explicit system action.

The existing input_method_panel remains parented to MediaStage with unchanged
placement. SpatialVideoSampleActivity owns panel visibility/lifecycle and reads
InputUiState; the 2D PancakeActivity hosts the same AppInputConsole inline. No
input component owns a video Surface. Buttons on the console must not steal
editor focus. Update docs/ui-structure-and-terminology.md with ownership changes.

### Convention: Transient Messages

**What**: Short-lived feedback uses the shared `TransientMessageState` reducer
and `TransientMessageHost`, not Android system Toasts or ad hoc panel code.
Core owns the FIFO queue and message validity; the Compose host owns the
visible timeout and dispatches `Advance`, `Dismiss`, or `ActionTriggered` back
to its host callback.

**Why**: The same message behavior works in a Horizon OS 2D window and an
immersive panel without adding a platform object, a second panel, a video
Surface, or a coroutine to core state. A persistent inline error remains the
source for recovery; a transient ERROR message is supplemental feedback.

**Required behavior**:

- Place `TransientMessageHost` in an existing Compose overlay slot; do not
  encode spatial coordinates or create a scene entity in the shared host.
- Dispatch actions through explicit callbacks. Shared code must not issue retry,
  routing, player, or network operations itself.
- Resolve severity styling from `CinemaPalette` roles. Do not hardcode colors.
- A host must render at most the reducer's current item; pending messages remain
  FIFO until timeout, dismissal, or action advances the queue.

### Convention: Semantic Palette Tokens

**What**: Shared visual components resolve semantic colors from
`CinemaPalette` / `CinemaColorRole`, including compact content markers such as
`CHARGING_BADGE` and `CHARGING_BADGE_LABEL`.

**Why**: Theme presets remain replaceable and independently validated. A
component may describe a badge's role, but it must not embed an RGB/hex color
that silently diverges from light or high-contrast themes.

**Example**:

```kotlin
val badgeColor = palette.composeColor(CinemaColorRole.CHARGING_BADGE)
```

### Convention: Distinct low/high immersion layouts

**What**: Low-immersion browse UI and high-immersion UI should be separate entry
composables.

**Why**: viriviri's high-immersion mode is not a simple enlarged 2D panel; it
has a different layout and later a custom spatial scene.

---

## Props Conventions

- Prefer immutable Kotlin data classes such as `Recommendation` and
  `ViriViriUiState`.
- Prefer explicit callbacks over passing Activity, Context, or SDK objects.
- Keep default preview/sample data in clearly named placeholders until real
  Bilibili data exists.

---

## Styling Patterns

Use the project's existing Compose Material dependency consistently. Spatial
panel registration, materials, and scene integration belong in
`SpatialVideoSampleActivity`, not in shared composables.

### Convention: Atomic Workbench rail components

**What**: Build Workbench rails from small shared atoms such as panel shell,
section, title, secondary text, action strip, creator row, fixed footer action,
and full-height collapse. Every atom receives one immutable
`WorkbenchPanelStyle` derived from `CinemaPalette`; app-level composables bind
only product data, availability, and callbacks.

**Why**: Browse and Detail may occupy the same existing angled Spatial panel.
Shared atoms keep their typography, surfaces, spacing, border, accent, and
disabled treatment coherent without creating another panel or copying colors
into route-specific composables.

**Forbidden**:

- Do not hardcode route-specific RGB values inside a Workbench rail atom.
- Do not import Meta Spatial SDK, Media3, Bilibili, Activity, player, Surface,
  or network APIs into shared atoms.
- Do not create a Spatial panel to represent a header, footer, comments mode,
  keyboard layer, or another internal state of an existing rail.

---

## Accessibility

Panel UI should keep text readable in a resizable Horizon OS panel. Use scalable
typography and avoid fixed assumptions about physical panel size.

---

## Common Mistakes

### Common Mistake: importing platform SDKs into shared UI

**Symptom**: A Compose screen cannot be hosted outside the current Spatial
Activity or creates a second video output.

**Cause**: Shared composables directly depend on Meta Spatial SDK, Activity
classes, protocol adapters, or `Surface` ownership.

**Fix**: Keep platform behavior in the Activity or `PlayerSession`, then pass
neutral state and callbacks into shared composables.


### Danmaku pixel typography and subtitle reservation

The retained stage overlay raster is 1280 × 720 dp at 160 dpi. Raw Paint sizes
are pixels. The default 38 px text and 4 px outline feed both stage rendering and
`DanmakuStreamSource` measurements. Provider font scale applies to measurement
and drawing. Side and helmet canvases scale glyphs to their own viewport and
remeasure the displayed width. Helmet glyphs use the additional 0.78 multiplier.
Reuse Paint.FontMetrics across items.

DanmakuRenderConfig.showArea defaults to .85 and bounds all families, including
BOTTOM_FIXED. danmakuBaseline uses the usable height plus font top/bottom and
half outline; clip the Canvas to the same usable height for oversized text.
The remaining bottom 15% reserves room for captions drawn on the same surface. Do not shrink,
translate or crop the spatial panel to reserve pixels, and do not create a new
subtitle panel or media output as part of this typography change.

All comment families use the scrolling baseline grid: drawable height divided
by scrollingLaneCount+1. Top-fixed occupies its first fixedLaneCount slots;
bottom-fixed occupies its last slots. Do not give fixed comments a separate
font-bounds-plus-gap spacing: user acceptance requires the regular visual pitch.
Retain font/outline boundary clamps and subtitle reservation for every family.
Lane admission and scrolling motion stay independent of vertical placement.

### Right Context rail and multipart identity

ImmersiveRightPanel renders parts/UGC collection and current-BV related videos
from ViriViriAppState.videoContext. Provider network calls stay outside Compose.
Details and related have independent loading/errors; generation + selected-BV
checks reject stale completions. Context selection preserves browse origin.
Preserve the full `MediaIdentity` and applied playback request across retries,
quality changes and danmaku resolution. Bilibili translates the part identity
into a CID at its adapter boundary. The media-room rail uses `mode_panel`.
The cockpit right panel shares a placement between the playlist and comments.
Each reuses its host's visibility and input owner and owns no media Surface.
Product display settings belong in Transport.

Treat Penpot as a layout reference. ContextRecommendationRow must expose uploader,
views and danmaku count, with two-line titles and a 16:9 duration-badged cover.
Reuse Recommendation fields and formatMetric; do not fetch per-row metadata.
Keep unknown counters distinct from zero and keep multipart rows compact.

Collection and related tabs own separate LazyListState instances and lazy
composition identities. Preserve each on tab switch; reset per BV. Context
rows request missing thumbnails on entry/publication eviction. Cache hits must
republish to the UI snapshot; inflight deduplication must not be evicted by the
completed-result LRU. Failed images retry explicitly, not on recomposition.
Limit downloads to four and decode one bounded HTTP response per image.
Collection arc.author/owner and stat populate the same video card contract;
never substitute the current BV cover for another episode with missing art.


### Compact composer and input readout contract (2026-10-28)

1. Scope: AppInputField.readoutLabel explicitly opts in TEXT fields. InputReadout
   contains at most 1000 UTF-16 units (safe surrogate boundary), label <=80, selection
   and composition ranges clamped to text. Other fields do not opt in.
2. Ownership: the original TextFieldValue/InputConnection alone edits the draft;
   AppInputConsole renders InputTextReadout in CinemaInputConsole.readout, a header
   composable slot. This horizontally scrollable readout follows the caret and cannot focus, submit or edit. No new panel.
3. Lifecycle: owner-bound dismiss releases/finishes composition before clearing focus;
   an old owner cannot clear the new host's focus. Hide, disconnect, release and SYSTEM
   handoff clear the projection. Commands and opt-in readout recheck live admission.
4. Validation/error: reject stale identity/window/route/host lease. Missing opt-in or
   non-TEXT kind yields no readout. Composition stays underlined and caret/selection
   are derived from the source. Multiline comment Enter composes or inserts a newline;
   only the explicit send icon calls post. No automatic retries of writes.
5. Good/base/bad: collapse/reopen retains draft and selection in the current window;
   an empty draft shows its target/hint; stale keyboard callbacks after host handoff
   cannot edit/send. Account/window replacement follows the existing draft boundary.
6. Historical verification scope for this change: static trace from both hosts through the
   shared console, `git diff --check` and Windows `-SkipTests` build. Manual caret, IME, and host
   acceptance was pending in that record. Use AGENTS.md for verification of new changes.
7. Wrong/correct: do not mount a second editable text field in the keyboard or copy
   its text back to the document. Render a bounded opt-in read-only projection instead.
