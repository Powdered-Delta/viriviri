# App language and independent scene and theme preferences

Follow-up from the i18n handoff on `codex/cockpit-scene`. The earlier resource audit is already committed.

## Acceptance

- The shared 2D and immersive Settings screen offers Simplified Chinese and English. Simplified Chinese is the default even on an English system, and the selected language survives a process restart.
- Changing language refreshes application labels without changing the current scene, theme, or playback host. Built-in theme names are translated; user names are not.
- The last explicit immersive environment selection survives restart. Missing, invalid, or unavailable selections fall back to Media Room without rewriting the stored choice during startup. Temporary debug switches are not saved.
- Theme mode, the last selection for each mode, and custom schemes survive restart. Missing or invalid fields fall back to the corresponding existing defaults without resetting valid choices.
- Run the Windows build and unit tests; do not install or launch on the headset. Commit only this follow-up.

## Ownership

- `LocaleManager` owns the app language. The shared settings page requests changes; existing hosts handle locale configuration changes without recreation. The immersive host refreshes its already-inflated native labels.
- `AppPreferences` stores the environment ID, independent of language and appearance. The immersive host restores it when the authored environment and runtime stage are ready, using the same transition as the existing selector.
- `AppAppearance` retains its independent preference file and stable theme IDs. No panel, anchor, visibility owner, hit-test surface, relative depth, or video output ownership changes.

Meta Spatial SDK lifecycle reference: <https://developers.meta.com/horizon/documentation/spatial-sdk/spatial-sdk-activity-lifecycle>
