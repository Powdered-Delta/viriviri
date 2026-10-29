# Complete component documentation and catalogue

## Goal

Provide one source-backed component directory, fill missing usage documentation and correct stale documentation without changing functional source, scenes, resources or build configuration.

## Requirements

- Follow the user's approved scope: documentation only; preserve all pre-existing work.
- Document all five Gradle modules, all 18 library descriptors, all 10 host descriptors, runtime panels outside that directory, core contracts, app services, ECS components and systems.
- Separate runtime implementations, pure contracts, unimplemented registrations and retained legacy code. Record all 18 unresolved theme IDs without pretending to implement them.
- Add module entry points and practical guidance for parameters, callbacks, state ownership, lifecycle, errors, extension and verification; link existing specialist docs instead of copying them.
- Correct the known stale panel mapping, shell example, registry claims and root feature list. Document stale Kotlin catalogue metadata rather than editing Kotlin.
- Capture source-backed development/modification pitfalls in Trellis specs, with concrete prevention, examples and verification routes; link specialist contracts instead of duplicating them.
- Keep user-facing docs in Chinese and Trellis coding conventions in English.

## Acceptance criteria

- [x] Root/module/spec entry points link to a unified directory.
- [x] Directory covers source files in all five modules and all registered descriptors exactly once in the appropriate list.
- [x] Shared UI, core and app documentation explain existing public contracts with source links and useful examples.
- [x] Current documentation distinguishes implemented, contract-only, unconnected and legacy behavior.
- [x] Relative links, documented identifiers, descriptor coverage and Markdown whitespace are checked.
- [x] Functional files match the pre-task snapshot; existing changes are preserved.

- [x] Trellis pitfalls spec documents source-backed prevention, examples and verification routes.

## Decisions

The preceding assessment and current user instruction define the accepted scope. No product or API decisions are required. Existing research and architecture documents retain their historical role; current-state corrections are explicitly dated where appropriate.

## Out of scope

Functional fixes, component registration changes, scene exports, builds, device operations, external publishing and completing unimplemented architecture.

## Verification

Documentation/source inventory, local Markdown link and identifier checks, git diff --check and before/after non-document hashes. No Android build is needed for this documentation-only slice.
