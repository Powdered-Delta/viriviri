# Empty-route three-zone playback control

## Confirmed intent
The user wants playback controls in WORKBENCH_EMPTY, split vertically into three
regions selected by pointing. Horizontal thumbstick motion steps backward/forward:
top 30 seconds, middle 5 seconds, bottom one video frame.
This is one existing flat center panel, not three new Spatial objects.

## Acceptance target
Only the visible empty route owns this three-zone input. The highlighted pointed
region determines step size. The input must not also adjust curvature/scale,
change search focus, or dismiss the route. Preserve the return-to-list/search chip.

## Proposed defaults, awaiting preference
- Keep the existing right-controller convention: right ray selects, right stick acts.
- Top/middle preserve the original play/pause state.
- A frame action pauses and remains paused; frame means adjacent presented video frame.
- One step per deflection; rearm after stick returns to center.
- Entering a region with a held stick does not trigger; leaving/route switch resets.

Two preference questions were presented asynchronously: frame pause semantics and
one-shot versus held-repeat behavior. Do not treat absence of response as approval.
The current deliverable is an interaction plan; runtime behavior is not implemented.

## Technical findings
- RecommendationUi.kt currently shows a return chip under WORKBENCH_EMPTY and
  allows a parent blank click to dismiss. Interactive zones must replace that rule.
- AnalogMediaStageTuningSystem owns right-stick stage tuning, disabled while
  workbench is visible. Playback controls need one separate, mutually exclusive owner.
- SpatialVideoSampleActivity currently configures Media3 1.4.1 CLOSEST_SYNC.
  That setting cannot establish adjacent-frame accuracy.
- EXACT seeks to a requested timestamp. It alone is not an adjacent-frame API;
  variable frame rate and reverse stepping require real timestamps/index evidence.
- VideoFrameMetadataListener runs on playback thread before rendering. Its callback
  does not by itself establish what frame is visible on the headset.
- PLAYBACK-001 remains unresolved and linked; no rejected video reshape restoration.

## Implementation slices after interaction decisions
1. Region/deflection state and visible feedback in the existing empty route.
2. Host/controller adapter and ordered 30s/5s seeks, media identity and route guards.
3. Precise forward/reverse frame path using timestamp evidence, plus paused frame
   retention and PLAYBACK-001. Do not label a fixed millisecond nudge as one frame.

## Ownership
Static scene and panel placement unchanged. Spatial Activity owns lifecycle and
controller reads; app/player owns seek state; Compose owns region layout/feedback.
No video Surface ownership is assigned to the new controls.

## Verification boundary
No device operations or test runs authorized by this design message. On-device
acceptance remains deferred. Validate route exit, held input on entry, zone crossing,
seek boundaries, quick input, 24/25/30/60fps and variable-rate sources when requested.

## Sources
- docs/empty-route-playback-control.md
- AndroidX media tag 1.4.1 SeekParameters.java and VideoFrameMetadataListener.java
- Official Meta 2D-panel documentation; metavr docs search failed to reach STEFI.
