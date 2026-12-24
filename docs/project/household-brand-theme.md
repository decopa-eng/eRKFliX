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
