# Cross-platform source contract review — 2026-12-23

Research only. Follow the owner's source-first requirement. No application development, private resolver reproduction, protected access or media acquisition.

## NuvioMobile

Repository NuvioMedia/NuvioMobile; branch cmp-rewrite; GPL-3.0, archived=false according to repository API. Pinned commit 333093ab112a1663b9f27f40d461ab78e023ff0e, tree b78f1d8e8d4d434035fdb0389c787395d3270627, 3036 recursive tree entries, not truncated. Four distinct files retrieved directly. Paths below relative to composeApp/src/commonMain/kotlin/com/nuvio/app/.

| File | Git blob | Evidence |
| --- | --- | --- |
| features/addons/AddonRepository.kt | 3a0dce764c61afa0980af583cda3043129a7ce82 | manifest state, enabled addons, refresh, local and profile synchronization |
| features/servers/ServerProvider.kt | 5f74aff4ca6cf267a5fe882a4bfb73b928e0e0af | server library, candidate and playback-session interface |
| features/streams/PlaybackAvailability.kt | d08afd4c4776b15d5d883028f5171d11f53fc964 | compatible enabled addon/plugin eligibility; offline download eligibility separately |
| core/build/AppFeaturePolicy.kt | ef9c6bf41090abc5dca9ef19a1deb94b2a5b09b0 | feature-policy declaration |

The common-source code supports a similar provider abstraction to the TV client, but does not prove identical source implementations or live availability. Eligibility remains distinct from actual playback. The source tree includes documentation for the public Stremio protocol. No whole-repository WebView audit, build or device run.

## CinemaOS Desktop

Repository cinema-os/CinemaOS-Desktop; branch cinemaos; GPL-3.0, archived=false. Pinned commit a52a3f446fa61dd1c8594e1be1a02d921ba236f8. README blob e813d7795044556da6177e870380a11a3efeddd9 retrieved directly. Publisher describes Windows/macOS client, built-in sources, direct playback through embedded libmpv and no local relay server. This is documentary evidence, not a code-path or runtime proof. Desktop provider implementation not inspected in this pass.

## Publisher contract discovery

Targeted public searches for an official independent CinemaOS media SDK/API returned client repositories, app/download pages, and unrelated similarly named products. The publisher app page https://cinemaos.me/apps states that content is from third-party providers. No publicly documented independent CinemaOS direct media contract with an eligible test asset was established. Generic Stremio protocol support and personal-server APIs remain separate evidence. The same-name HTPC launcher at cinemaos.app is excluded from the comparison.

References:
- https://github.com/NuvioMedia/NuvioMobile/tree/333093ab112a1663b9f27f40d461ab78e023ff0e
- https://github.com/NuvioMedia/NuvioMobile/blob/cmp-rewrite/Docs/Stremio%20addons%20refer/protocol.md
- https://github.com/cinema-os/CinemaOS-Desktop/blob/a52a3f446fa61dd1c8594e1be1a02d921ba236f8/README.md
- https://cinemaos.me/apps

## Disposition

No new original provider admitted. CinemaOS group 54 remains native-code-confirmed (Android TV), multi-source architecture, full-variant WebView reference present; desktop README and phone upstream abstraction corroborate architecture only. No actual media response, resolution, Android first frame, 120-second playback or immersive-audio evidence obtained. 0/67 unchanged. Further platform comparison is not the source admission bottleneck. Do not repeat it absent a new supported media contract or eligible source-specific test asset. No code, build, dependency, APK or CI changes.
