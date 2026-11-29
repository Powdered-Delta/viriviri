<!-- TRELLIS:START -->
# Trellis Instructions

These instructions are for AI assistants working in this project.

This project is managed by Trellis. The working knowledge you need lives under `.trellis/`:

- `.trellis/workflow.md` — development phases, when to create tasks, skill routing
- `.trellis/spec/` — package- and layer-scoped coding guidelines (read before writing code in a given layer)
- `.trellis/workspace/` — per-developer journals and session traces
- `.trellis/tasks/` — active and archived tasks (PRDs, research, jsonl context)

If a Trellis command is available on your platform (e.g. `/trellis:finish-work`, `/trellis:continue`), prefer it over manual steps. Not every platform exposes every command.

If you're using Codex or another agent-capable tool, additional project-scoped helpers may live in:
- `.agents/skills/` — reusable Trellis skills
- `.codex/agents/` — optional custom subagents

Managed by Trellis. Edits outside this block are preserved; edits inside may be overwritten by a future `trellis update`.

<!-- TRELLIS:END -->

# ViriViri Project Rules

ViriViri is a Kotlin/Android app for Meta Quest with 2D and immersive hosts. Current source and
production call sites are authoritative; prototypes, descriptors, and old experiments are not.

## Scope and Reuse First

1. **State one observable acceptance target** before editing. For a narrow change, use `rg` and
   follow the direct path: state/reducer -> host callback -> UI -> tests. Read the affected callers
   before changing a shared default or constant. Expand the search only when the scope requires it.
2. **Find the live implementation before writing a helper, component, or duplicate route.**
   Start at the [component catalogue](docs/components/README.md) and
   [component pitfalls](.trellis/spec/frontend/component-change-pitfalls.md); confirm the
   declaration, production callers, and tests. A descriptor or passing fixture does not prove
   that a component is wired. See the [reuse checklist](.trellis/spec/guides/code-reuse-thinking-guide.md).
3. **Reuse in this order:** call the existing implementation as-is; configure or compose it for
   the variant; then fix or extend it in its existing owner. Keep unaffected callers' defaults
   and lifecycle intact. For example, reuse `SpatialPanelShell` slots and `WorkbenchTheme` tokens
   for UI, or extend the existing `SpatialManipulationSystem` path for drag behavior.
4. **Write custom code only for a concrete gap.** In the task or PR, name the existing path
   considered and why it does not fit. Keep the new code small, cover the new case and affected
   existing paths, and do not copy the implementation into another host or add a parallel
   fallback for the same action.
5. **Finish one coherent change** across the affected state, host, UI, and tests before compiling.
   If the request changes, restate the acceptance target and update the task/design record when
   required before extending the patch. Leave unrelated follow-ups separate.

## Runtime Ownership

| Responsibility | Owner |
| --- | --- |
| Static scene geometry, fixed objects, and panel anchors | Meta Spatial Editor / `mse-agent`, in [Main.metaspatial](app/scenes/Main.metaspatial) and its authored scene data |
| Pure rules and state contracts | `spatial-workbench-core`, without Android or vendor objects |
| Shared visual state, theming, and action callbacks | `spatial-workbench-compose`, without routing, network, field, or player ownership |
| Routing, visibility, hit testing, input bindings, media, and runtime entity lifecycle | Existing `app` host, controller, or ECS system |

- **Author static objects in the editor.** Do not hardcode fixed placement with `Entity.create()`
  or hand-edit exported scene files. If the editor tooling is missing, set it up first; if it cannot
  be used, ask before making a Kotlin exception. In mixed work, keep static anchors authored and
  attach dynamic behavior in the host or system. See the [scene guide](docs/scene-development-guide.md)
  and `mse-agent readme`.
- **One interaction, one owner.** Panel callbacks, backdrop dismissal, stage clicks, and input
  fallbacks must not independently run the same transition. Hiding a panel must also remove it
  from hit testing; Compose alpha alone does not do that.
- **For every panel change, record** owner, parent/anchor, visibility source, input and hit-test
  ownership, relative depth, and video `Surface` ownership (normally none). Use the
  [project coordinate conventions](docs/spatial-coordinates.md) rather than generic XR examples.

## Regression Triage

Reproduce on the production path with the same input and starting state. Compare a working path,
locate the owning layer, and consult recorded failures before adding a workaround.

| Symptom or change | Check first |
| --- | --- |
| Curvature, resizing, clipped text, or a paused frame advances | Use the existing `PlaybackStageController` path for video, overlays, and hit geometry. Preserve the decoder output during geometry-only updates; check the displayed frame separately from player position. Do not revive the rejected retained-video reshape path. [Production stage](docs/production-stage-rendering.md) and [known issues](docs/playback-known-issues.md). |
| Missing cursor dot, inconsistent hits, or double actions | Separate native hit geometry, visibility, material draw order, and action dispatch. When hover and clicks still work, check draw order before moving a panel or adding a collider. Keep one input path. [Ray troubleshooting](docs/immersive-ray-hit-troubleshooting.md). |
| Sky turns white or only a solid color remains when dimmed | Check that the panorama texture is still bound. Keep sky brightness, scene lighting, and display brightness separate. Verify texture detail at intermediate brightness rather than checking only that the scene gets darker. |
| Async work outlives an input field, account, media, or host | Keep the original identity and authorization to act; reject stale work before dispatch and stale results before updating the current UI. Reconcile a sent write against its original identity instead of resending on an unknown outcome. Do not use live account writes as an incidental test. [Account contract](.trellis/spec/frontend/account-engagement.md). |

Record new reproducible pitfalls in the owning spec or troubleshooting guide: symptom, cause or
rejected approach, what to inspect first, and the regression check. Keep this file as the entry point.

## Quest Tools and Permissions

- **Docs first.** Load [hz-quest-verify-first](.agents/skills/hz-quest-verify-first/SKILL.md) before
  answering or coding Quest-specific behavior. Use the `metavr` MCP docs tools or
  `npx -y metavr docs search "<query>"`; fetch the full page for exact APIs and manifest entries.
  Check the [pinned SDK versions](gradle/libs.versions.toml) and use
  [hz-spatial-sdk](.agents/skills/hz-spatial-sdk/SKILL.md),
  [hz-platform-sdk](.agents/skills/hz-platform-sdk/SKILL.md), or
  [hz-immersive-designer](.agents/skills/hz-immersive-designer/SKILL.md) as applicable.
- **Use current tools.** See the [metavr CLI reference](.agents/skills/metavr-cli/SKILL.md) or
  `npx -y metavr --markdown-help`; do not guess flags. Before device-side work, run
  `npx -y metavr doctor` and `npx -y metavr device list`. If platform-tools are stale or the
  headset loses authorization after an OS update, update the tools and verify authorization first.
  Use [mcp.example.json](mcp.example.json) for setup; never expose or commit the local `mcp.json`.
- **Device actions require explicit authorization in the current turn.** This applies to CLI,
  MCP, scripts, and ADB. Without it, do not deploy an APK, install, update, launch, stop, clear,
  or uninstall an app, capture a headset screenshot, or change device state, settings, or files.
  Read-only device status and existing logs are allowed when relevant. A build request does not
  authorize device actions. See the current workflow in the
  [Quest debugging guide](docs/quest-device-debug-loop.md).

## Verification and Handoff

Run Android verification on **Windows**. Choose the smallest check that covers the affected risk:

| Change | Required check |
| --- | --- |
| Docs only | Check relative links, anchors, and changed source identifiers; no Android build |
| Pure reducer or utility | Targeted JVM test for the owning module |
| Shared Compose | `.\gradlew.bat :spatial-workbench-compose:testDebugUnitTest` |
| App behavior, resources, panel registration, scene export, or cross-module contracts | `.\scripts\build-windows-debug.ps1` once after the complete change and targeted checks; rerun only for build-relevant edits |

- For changes to a shared Workbench module, also run the
  [module boundary check](scripts/verify-component-boundary.ps1).
- Read the target block before editing and preserve its encoding and line endings. If a CRLF
  repair is necessary, record the original convention, normalize once, and check `git diff --numstat`.
  Run `git diff --check` for the patch, before building or committing. Preserve unrelated local
  changes and their staging state.
- Report what was actually verified. A build, fixture, or synthetic ray probe is not proof of
  headset visibility, pointer feedback, or playback continuity. Use the
  [device acceptance checklist](docs/device-acceptance.md) for the relevant authorized checks.

## Documentation Sync

Update the [UI structure reference](docs/ui-structure-and-terminology.md) and its diagrams with
the implementation in the same patch:

| Change | Sections |
| --- | --- |
| Spatial panel, entity, or registration added, removed, or renamed | 2, 3, 5 |
| `PanelSlot`, `WorkbenchModule`, route, or state machine changed | 3, 4, 6 |
| Stage constants or derived geometry changed | 2 |
| Feature wired or retired, or a name becomes ambiguous | 6, 7 |

Verify changed runtime identifiers with a whole-word search in `app/src`, `app/scenes`,
`spatial-workbench-core/src`, and `spatial-workbench-compose/src`. Distinguish `[实现]` (live),
`[契约]` (core-only contract), and `[未接线]` (named but not wired). Update the affected
component handbook when an API, default, or owner changes. Link the
[target architecture](docs/immersive-ui-low-code-architecture.md) and
[Workbench prototype](docs/prototypes/workbench/README.md) as design references, not runtime facts.
