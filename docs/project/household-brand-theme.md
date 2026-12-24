# eRKVISION premium theme — application-wide rollout

## Approved visual identity

- Obsidian base: `#0B0B0D`
- Platinum text/secondary: `#E6E4E0`
- Champagne gold interaction accent: `#D8BB83`
- Secondary surface: `#16171A`
- Muted platinum: `#B6B5B3`
- Focus outline: `#8C8983`
- Typography: Outfit for display, headlines, titles, body and labels.

## Integrated surfaces

The global phone and TV Material themes now use the eRKVISION palette instead of the upstream cyan/violet scheme. Phone defaults to the AMOLED dark palette; dynamic wallpaper colors are not allowed to override the brand. TV uses the same scheme with its distance-readable type scale. Existing focus/glow tokens are champagne gold.

The phone Home header replaces the upstream Ephyra mark with the approved orbital emblem. Android TV navigation rail uses the same emblem when collapsed and displays the complete eRKVISION / BEYOND THE SCREEN wordmark when expanded. The active adaptive launcher foreground, obisidian/champagne adaptive background, Android 12+ splash and TV launcher banner use the approved original artwork or byte-verified derivatives. Original artwork masters are preserved byte-for-byte.

The local household hub and local playback preview already used the shared dark brand palette and logo header; they now visually match the rest of the application. Shared Material colors propagate through catalog rows, movie/show pages, settings, navigation controls, dialogs, player-adjacent controls and setup screens without altering their behavior.

## Validation

The core palette test now checks application-wide text, gold accent, surface-variant and outline contrast targets. CI verifies both phone and TV APKs, unit suites, Android 35 subtitle instrumentation, TV navigation tests and branded package identity. CI is not a substitute for physical OLED/TV review.

## Remaining visual acceptance

- Physical phone OLED screenshot review at compact and large font scales.
- Android TV 1080p focus/hover/disabled/selected-state review from normal viewing distance.
- Contrast review over poster artwork and player scrims.
- Dialog, navigation rail, QR and local playback screenshots.
- Confirm no clipped text at Turkish locale and large accessibility fonts.

This rollout applies a consistent premium brand system to the existing app structure. It does not claim that upstream navigation, content architecture or every component layout has been replaced with a new bespoke design.


## Executable build acceptance

Premium theme commit `a1f76f36b2a6046870bfd928fe44cea2dd848fd8` passed the complete integrated preview (run `51637695992`). Phone and TV branded debug APKs, all configured JVM tests, TV D-pad checks, Android 35 subtitle engine instrumentation, application identity and model asset hashes were verified. Artifact `17790760574` has SHA-256 `314c6f4c40569a41955ff1df6948b9106539379d00fba2eb1089df73927eb91d`; expires 27 December 2026 18:01 UTC. This is a debug preview, not a signed production release.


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
