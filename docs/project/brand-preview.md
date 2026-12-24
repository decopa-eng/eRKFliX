# eRKVISION branded application preview — development/household-duplex-app-integration

The byte-verified upstream app is being branded as **eRKVISION — BEYOND THE SCREEN**. The original approved artwork in `assets/branding` remains unchanged. The application package identity is `com.decopa.erkvision` (debug suffix `.debug`); the displayed app label is eRKVISION Debug. This is a development preview identity, not a registered trademark or domain claim.

The application-wide Compose Material palette is now obsidian black, platinum silver and champagne gold on both phone and TV. Phone defaults to the AMOLED dark scheme; Android wallpaper-derived dynamic colors cannot override the approved palette. Outfit is used across display, headline, title, body and label roles. The phone Home header now uses the approved orbital e emblem. The TV navigation rail shows the emblem while collapsed and the full eRKVISION / BEYOND THE SCREEN wordmark when expanded. Local household hub and local playback continue to use the same palette and branded header.

The approved emblem derivative is wired into the adaptive launcher icon with an obsidian/champagne background. Android 12+ splash uses the same emblem and the approved wordmark banner. Android TV launcher banner is the approved eRKVISION banner asset. Original upstream logo XML files may remain for upstream-specific references, but the active phone header, app launcher, startup splash, TV launcher banner and TV rail use approved eRKVISION assets.

This is a global brand-system rollout over the current application layout, not a claim that every screen structure has been redesigned from scratch. Existing catalog, playback, navigation, server, profile, permissions, and player behavior are preserved. CI must build both APKs and run the existing test and instrumentation suites. Physical OLED and TV visual review, focus-state inspection, font scaling, small-screen clipping and color/accessibility screenshot review remain required before release.


## Final CI acceptance — 24 December 2026

The phone wordmark/header refinement and premium global theme were verified on exact source revision `a1f76f36b2a6046870bfd928fe44cea2dd848fd8` by integrated preview run `51637695992`: SUCCESS. The run assembled both branded phone and TV debug APKs, passed required JVM suites and TV D-pad tests, booted the trusted Android 35 harness, passed `actualReusableEngineProducesSeparateTrackWithHostParity` with instrumentation status 0, verified package identity/app label and pinned model hashes, and uploaded the APKs with SHA-256 manifest. Artifact `17790760574`, `erkvision-duplex-integrated-preview`, 582,929,819 bytes, SHA-256 `314c6f4c40569a41955ff1df6948b9106539379d00fba2eb1089df73927eb91d`; expiry 27 December 2026 18:01 UTC. [Workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51637695992) · [artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51637695992/artifacts/17790760574).


## 1080p Android phone visual smoke acceptance — 24 December 2026

Exact code/workflow revision `4f8854ae906e38be4db1550aeb73d528382e4357` passed integrated preview run `51648622426`: SUCCESS. In addition to the branded phone and TV debug APKs, unit suites, TV D-pad checks and Android 35 reusable subtitle/SRT instrumentation, the workflow installed and launched the phone APK on the Android 35 emulator, set the emulator display to 1080×1920 at 420 dpi, captured `screenshots/phone-launch.png`, validated PNG signature/chunk CRCs/dimensions/pixel diversity using only Python standard library, and uploaded the image with the APKs and SHA256 manifest. This is a rendered emulator screenshot smoke test, not physical OLED/TV visual acceptance or a full screen-by-screen review.

Artifact `17794506747`, `erkvision-duplex-integrated-preview`, 583,047,678 bytes, SHA-256 `f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196`, expires 27 December 2026 19:12 UTC. [Workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426) · [APK and screenshot artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426/artifacts/17794506747).


## Final 1080p phone UI screenshot and integrated preview — 24 December 2026

The full branded phone/TV preview completed successfully on executable theme revision `a1f76f36b2a6046870bfd928fe44cea2dd848fd8`, with CI-only screenshot instrumentation and emulator sizing changes at workflow commit `4f8854ae906e38be4db1550aeb73d528382e4357`.

- Integrated workflow run `51648622426`: **SUCCESS**.
- Domain workflow `51648622467`: **SUCCESS**.
- Android 35 Keystore/controller workflow `51648622409`: **SUCCESS**.
- Phone and TV branded debug APKs assembled; player/profile/audio-policy JVM suites and TV D-pad checks passed.
- Android 35 actual subtitle test `actualReusableEngineProducesSeparateTrackWithHostParity`: instrumentation status `0`.
- The actual phone APK was installed and launched in the Android 35 emulator. `adb screencap` produced `phone-launch.png`: **1080×1920**, 130,319 bytes, 213 sampled colors, sampled RGB variance 2,077.5. PNG signature, chunk CRCs, pixel decode and non-uniform-screen checks passed. The PNG is included with APKs in the preview artifact.
- Package identity `com.decopa.erkvision.debug`, version `2.11.1`, API 37 compile target and app label `eRKVISION Debug` verified for phone and TV.
- Artifact `17794506747`, `erkvision-duplex-integrated-preview`, 583,047,678 bytes, archive SHA-256 `f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196`, expiry 27 December 2026 19:12 UTC.
- [Successful workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426) · [APK + 1080p screenshot artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426/artifacts/17794506747).

This proves emulator rendering and software CI acceptance, not physical OLED color calibration, touch ergonomics, TV viewing-distance/focus acceptance, or physical HDMI/HDR output.
