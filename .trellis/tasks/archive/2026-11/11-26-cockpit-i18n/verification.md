# Verification

- The default and English resource tables have matching keys and format arguments. The application has 533 keys and shared Compose has 17.
- The original 22 application and 11 shared Compose translation gaps are closed. The patch adds 401 application resources and four shared Compose resources.
- The Windows debug verification script succeeded after selecting the installed Meta Spatial Editor v16 CLI. The five Gradle test reports contain 588 cases, zero failures, zero errors, and zero skips.
- AAPT2 verified both locales for the requested recommendation and fallback copy, the shared submitting description, and comment reply plurals. Playback quality uses Auto in both locales.
- Device verification remains open. Exercise system-language switches in both immersive and 2D entry points, including TalkBack and text fit.

## Remaining localization

- Search category and facet labels, input keyboard actions, built-in theme names, subtitle menus, image viewer and rich-text controls.
- Some app-owned feedback originating in playback, engagement, profile, and image service layers, plus developer menu labels.
