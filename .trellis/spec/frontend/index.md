# Frontend Development Guidelines

> Best practices for frontend development in this project.

---

## Overview

This directory describes frontend conventions and implementation boundaries. Template rows denote unfinished guides. Historical implementation notes retain their original verification scope.

---

## Guidelines Index

| Guide | Description | Status |
|-------|-------------|--------|
| [Directory Structure](./directory-structure.md) | Module organization and file layout | Filled |
| [Component Guidelines](./component-guidelines.md) | Component patterns, props, composition | Filled |
| [Component Catalogue](../../../docs/components/README.md) | Source-backed module/descriptor inventory and UI, core, app usage handbooks | Filled |
| [Component Change Pitfalls](./component-change-pitfalls.md) | Source-backed failure modes, stage regression triage, stale callbacks and unknown writes | Filled |
| [Hook Guidelines](./hook-guidelines.md) | Compose effects and lifecycle conventions | Template |
| [State Management](./state-management.md) | Local, app, and remote state ownership | Template |
| [Quality Guidelines](./quality-guidelines.md) | APK naming; broader quality guide unfinished | Partial |
| [Type Safety](./type-safety.md) | Type patterns and validation | Template |
| [Media3 Surface Handoff](./media3-surface-handoff.md) | Platform-owned ExoPlayer Surface lifecycle and shared UI contract | Filled |
| [Playback Stage Geometry](./playback-stage-geometry.md) | Single geometry commit, retained video output, text origin and transparency ordering | Filled |
| [Playback Stage Core](../../../playback-stage-core/README.md) | SDK-independent contracts; production renderer lives in the app | Filled |
| [Quest Spatial Panel Debugging](./quest-spatial-panel-debugging.md) | Quest Spatial SDK panel lifecycle, visibility, orientation, and media diagnostics | Filled |
| [Video Platform Boundary](./video-platforms.md) | Startup-selected adapters, opaque identities, capability admission and danmaku windows | Filled |
| [Bilibili Recommendation Playback](./bilibili-recommendation-playback.md) | Bilibili protocol adapter and shared selection/playback regression contract | Filled |
| [User Profile and Avatar](./user-profile-avatar.md) | Stable UID, bounded profile/uploads, shared host entry and playback return | Filled |
| [Image Viewer](./image-viewer.md) | Original-source viewer, bounded assets, scene placement, save/share | Filled |
| [Account Engagement](./account-engagement.md) | Captured session/video identity, explicit mutations, unknown outcomes and shared host comment/favorite UI | Filled |
| [Bilibili Login](./bilibili-login.md) | App login, CAPTCHA, safety-center verification and encrypted session ownership | Filled |

---

## How to Fill These Guidelines

For each guideline file:

1. Document your project's **actual conventions** (not ideals)
2. Include **code examples** from your codebase
3. List **forbidden patterns** and why
4. Add **common mistakes** your team has made

The goal is to help AI assistants and new team members understand how YOUR project works.

---

**Language**: All documentation should be written in **English**.
