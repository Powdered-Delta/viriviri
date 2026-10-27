# Acceptance archival and history consolidation

## Acceptance target
Record the user's 2026-10-28 report: other checks basically passed on installed
3a356759. The reported back tooltip is removed in uninstalled 31e2415d and remains
pending hardware confirmation. Do not infer individual exceptional scenarios passed.

Rewrite only codex/account-engagement after unchanged profile baseline e44985e.
Fold 38 historical commits plus this acceptance bookkeeping into eight functional
commits; retain all source, task archives and journals. Preserve a backup ref and
old/new commit map externally. Whole-tree identity before/after rebase is mandatory.
No main merge, remote push, tests, device operations or real account writes.
Build final rewritten HEAD with Windows -SkipTests and archive independent APK,
SHA-256/build log and inherited basic acceptance vs tooltip-pending status.

## Groups
1. Account interactions/comments and login/crash acceptance fixes.
2. P1 detail/workbench behavior, live write admission and right-rail fallback.
3. Comment drawer/rich content/profile follow.
4. Like/coin synchronization and real coin capacity.
5. Independent original image viewer/save/share.
6. GIF/APNG/animated WebP lifecycle.
7. Nested comment preview/vote and interrupted-page recovery.
8. Compact composer/input preview/favorite icons/back tooltip and current acceptance.

## Verification
Before: clean branch/no merge commits, backup ref. After: identical full Git tree
and unchanged other worktree refs; eight commits above profile base. Historical
hash references in tasks/journals/artifacts remain as historical evidence; external
mapping resolves them to squashed commits. Final build is separate from user
hardware acceptance and does not imply a fresh installed APK was tested.
