# Infrastructure Roadmap

This document records product and platform decisions that should shape future
implementation. It is not an implementation commitment or an SDK protocol
reference.

## Current Priorities

1. Finish and stabilize the redesigned immersive UX, especially the semantic
   Browse and future Library information architecture.
2. Validate the one-player, one-active-video-Surface Spatial media path across
   ordinary landscape and portrait sources.
3. Preserve device observations with build identity and bounded logs before
   attributing system behavior to viriviri.
4. Introduce persistent user data only when it has a stable product surface and
   explicit ownership, privacy, and deletion behavior.

## Quest Tracking Observation

The current debug wrist panel is only a tracking probe. Quest testing observed
intermittent spatial or hand-follow drift. The cause is not yet known: it may
involve Horizon OS tracking, `LOCAL_FLOOR` reference-space changes, or
application lifecycle behavior.

Do not change panel transforms, add yaw compensation, or re-anchor scene
objects based on this observation alone. A future reproduction must capture:

- `DEV <git-hash>` from the running headset build;
- whether every world panel drifts or only the wrist panel;
- the action path, including long-press reset, system menu, 2D/immersive route,
  passthrough, and hand-tracking availability transitions;
- process-filtered debug logs and a timestamped visual description. See the [device debugging workflow](quest-device-debug-loop.md).

If all fixed panels drift together, investigate the system reference space first.
If only the wrist panel drifts, investigate `AvatarBody` hand/head transforms and
visibility policy separately.

## Restricted Bilibili Content

The anonymous UGC provider assumes the signed web `playurl` response contains
`data.dash` with an AVC video and MPEG-4 audio track. A charging-exclusive video
may legitimately omit that structure for an unauthenticated or unauthorized
request. `Bilibili did not provide DASH streams` therefore means the provider
received no compatible ordinary UGC DASH payload; it does not prove a decoder
or spatial-video fault.

Before compatibility work, preserve the affected BV ID and capture only bounded,
non-sensitive protocol facts: endpoint result code/message, whether `data.dash`
exists, and whether an explicit access/charging marker is present. Never log
signed media URLs, cookies, SESSDATA, CSRF values, device identifiers, or full
response bodies.

A later restricted-content contract should distinguish at least:

```text
Playable: ordinary source resolved to compatible streams.
Restricted: source needs a Bilibili entitlement or authenticated access.
Unsupported: source type is outside the current UGC DASH provider contract.
Unavailable: transient API, network, or malformed response failure.
```

The list and viewer may eventually present Restricted as an unavailable/access
state. They must not attempt unauthenticated credential bypasses or speculative
MP4 fallbacks.

## Watching History

The local history is already available through the profile. The app repository keeps up to 200 records. For a Bilibili upload with multiple parts, it stores the most recently watched part and its progress as a single row. Selecting the local row opens that part. Automatic resume for a part selected elsewhere requires a match for that part. Recordings are shared across 2D and immersive hosts, and the history UI offers removal and clearing.

Cloud history is a separate view for signed-in users. It reads and removes server history using the existing account session. Playback does not upload local history or send a heartbeat. Guest mode suppresses authenticated requests and new local history writes while preserving the saved sign-in and existing history.

Uploading local history remains a proposal. It would require explicit user consent, separate controls, verified endpoints, and bounded, cancellable reporting. See [video platform capabilities](video-platforms.md).

## PiliPlus Reference

PiliPlus demonstrates why local and remote history must be separated. Its history
list, pause state, delete/clear controls, report endpoint, and progress heartbeat
are distinct account-aware operations. Its report and heartbeat requests use an
explicit authenticated account and CSRF value, while its history UI can query
server state. viriviri should borrow the separation of concerns, not copy the
protocol into its anonymous provider.
