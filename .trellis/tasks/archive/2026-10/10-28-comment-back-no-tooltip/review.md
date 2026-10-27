# Static review and delivery state
Back caller sets showTooltip=false. Shared button skips both hover registration and
Popup rendering in this mode. Icon, contentDescription, 48dp hit area, focus policy
and close callback unchanged. Both comment/thread back states share this caller in
both hosts. Other callers retain default tooltips. No tests added/run, device access,
account writes, new panels or playback changes. git diff --check passed; Windows
-SkipTests final-HEAD build and APK archive pending, recorded externally on completion.
Manual criterion: hover back arrow in main comments/thread in both hosts: no tooltip;
click still restores parent/detail and scroll. Hardware acceptance pending.
