# UI identifier static check

Scopes: app/src, spatial-workbench-core/src, spatial-workbench-compose/src, app/scenes, app/src/main/components

Checked 380 simple/dotted backticked identifiers by whole word. New unresolved identifiers: [].

Baseline-only historical/external/contract references outside these scopes (unchanged by this patch): IsdkPanelDimensions, OUTER_DISMISS_SUPPRESSION_MS, PinyinCandidates, StageApplyResult, StageCoordinator, StageFrame, StageInput, StageLayout, StageRenderer, onStageTriggerHeld, solveStageLayout, videoSurface, window_2d. File names, code snippets and paths were excluded; changed diagram identifiers were also checked at direct call sites.

This is a static documentation check, not an automated application test. Existing source-defined contract references in playback-stage-core are outside the explicitly prescribed check roots. Historical deleted identifiers are retained as history, not new runtime claims.

UX-007 correction: checked 383 backticked identifiers across prescribed roots (dotted names resolve each member, filenames excluded); no new unresolved identifiers versus HEAD. withLayerOrder and toPanelConfigOptions resolve in Activity source.
