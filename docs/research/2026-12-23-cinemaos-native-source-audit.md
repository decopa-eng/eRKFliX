# CinemaOS Android TV — pinned source architecture audit

Date: 2026-12-23. Research only; source admission is the sole priority. No application implementation, code transfer, APK installation, live media request or access-control bypass.

## Provenance and scope

Repository https://github.com/cinema-os/CinemaOS-TV-App, branch cinemaos, pinned commit 8aadcf6f1d1c17c4391d569e0458a56d6dd62776, tree 227af6a515fb9a8671061c43b0f8021da7669641. GitHub API recursive tree contains 2434 entries, not truncated. This is an entry count, not a source-file count. Prior metadata check reports GPL-3.0 and non-archived repository. README identifies NuvioTV as upstream and Kotlin, Compose, TV Material 3 and Media3. The publisher's app page states that content comes from third-party providers: https://cinemaos.me/apps . Open-source client licensing does not establish media rights or permission to use independent service interfaces.

Seventeen distinct source/build/manifest/test files were retrieved at the pinned commit and inspected for targeted structural and implementation evidence. This is not a complete repository audit, dependency review, runtime trace or test execution.

## Verified code evidence

Paths in the following table are relative to app/src/main/java/com/nuvio/tv/ unless otherwise noted.

| Path | Git blob SHA | Observed evidence |
| --- | --- | --- |
| domain/model/Stream.kt | 8eaf8d61e6e6b6df08511950846cc79bd0aadffd | typed stream, external-link distinction, quality and subtitles |
| data/remote/dto/StreamResponseDto.kt | 0575225fee140efe507d7255bd665f5c3f3dec94 | typed JSON stream response |
| domain/repository/StreamRepository.kt | 38d35962a623950fded2bc27b6b545f90c5c2d6e | multi-source repository interface and cached results |
| data/repository/StreamRepositoryImpl.kt | da34aad186a66aab19f987b4101ec85e88f57f19 | aggregation of addons, plugins, native source components and media servers |
| data/remote/api/AddonApi.kt | ea3430a497d6586a6061a9f6fb72c04b00f90ed4 | generic typed HTTP addon interface |
| data/mediaserver/ServerProvider.kt | 8406d854420b2053288bd31eefa6af66314f2b7f | personal-server library, candidate and playback-session abstraction |
| ui/screens/player/PlayerMediaSourceFactory.kt | 7c2c1570ca0267fb69769dca89651f7f6b7e6a80 | native MediaItem, HLS/DASH and default source factories |
| ui/screens/player/PlayerRuntimeControllerInitialization.kt | 4a11840e0e481fe485fc679cfa4564ec82d6d8f0 | ExoPlayer.Builder, track selector, load control and setMediaSource |
| ui/screens/player/PlayerRuntimeControllerMpv.kt | 1a4723899f656213049df30c5581a68be0cdca2e | separate native MPV controller, track and seek management |
| core/player/DeviceVideoCapabilities.kt | 0a145341b5eec2e5cf7ca275e22c33f5e9f1b507 | decoder/profile checks and declared versus estimated playable height |
| ui/screens/player/AudioOutputRouteDetector.kt | cc482df7c74ac83db2b48f34de862a267ca8ea47 | Android routed audio detection, Bluetooth and USB distinctions |
| app/build.gradle.kts (repo-relative) | 2475ce088be65d7ca4bc2a2265006dc9862ddd23 | full/playstore distribution flavors; customized local Media3 engine, MPV dependency and full-only CloudStream library |
| app/src/full/java/com/lagradost/cloudstream3/network/CloudflareKiller.kt (repo-relative) | dbf5a88364efd7fdcb5df4a7c06347005a3efbfd | android.webkit import and three matching WebView-related source lines; no bypass logic reproduced |
| app/src/full/java/com/nuvio/tv/core/plugin/cloudstream/ExternalExtensionLoader.kt (repo-relative) | 1159144e98c64e047e93d9d678dbec5527be7502 | DexClassLoader reference; dynamic code-loading trust risk |
| app/src/main/AndroidManifest.xml (repo-relative) | 123d447cd5c1200bb254d2dc7ddf04fcc882fed4 | network, package-install, microphone and service permissions |
| app/src/full/AndroidManifest.xml (repo-relative) | c8142286692ebe44fe1c8158fa48a9afe6c991c8 | package-update permission declaration |
| app/src/test/java/com/nuvio/tv/ui/screens/player/PlayerMediaSourceFactoryTest.kt (repo-relative) | ced3bb00987bbd92d4328bd626e8d1cfaa0c3d7e | tests for media MIME inference and rendition error handling; NOT RUN |

The tree also lists separate Jellyfin, Emby, Plex and other media-server implementations. These particular implementations were not audited. The above evidence shows independent native player and general provider abstractions, not a verified execution path from a particular CinemaOS service to a rendered frame. Quality ranking based partly on stream descriptions is not measurement of actual resolution.

## Source contract distinction

The generic addon model is consistent with the published Stremio addon stream-object contract: https://stremio.github.io/stremio-addon-sdk/api/responses/stream.html . That contract explicitly distinguishes a direct media link from a browser/external link. This is an independent, documented generic integration option for eligible content. It does not establish that any built-in CinemaOS commercial-film source exposes a supported independent API, that any given link is usable or authorized, or that it is UHD. A user-controlled media server is another separate supported architecture. No specific third-party resolver implementation, credentials, private media endpoint, or protection-evasion mechanism is reproduced or adopted.

## WebView and security disposition

Native playback implementation is established in source. The full distribution contains an android.webkit reference in its source-related compatibility component, and a dynamic code loader. This disqualifies assuming the full application is a zero-WebView template. The presence of a reference does not establish runtime invocation for every source. The playstore flavor and all transitive dependencies have not been audited; do not claim they are WebView-free. Package installation and microphone permissions are review items, not proof of malware. The fork's custom engine and two-player architecture add maintenance and validation costs; wholesale adoption is not recommended for the current minimal personal-use scope.

## Decision

Update expanded group 54 (CinemaOS) from APP_REPO to NATIVE_CODE_CONFIRMED / MULTI_SOURCE_ARCHITECTURE / FULL_VARIANT_WEBVIEW_REFERENCE_PRESENT. No supported independent live CinemaOS media contract, authorized test asset or Android 2160p playback is verified. No 4K/HDR/Atmos/Turkish-audio measurements. No build, unit test or device run occurred. All source-only admission gates remain unchanged: 0/38 original, 0/29 additional, 0/67 combined. CinemaOS is a strong architecture reference, not an admitted provider. The immediate source-specific prerequisite is a documented independent media interface with eligible test media; the general addon protocol is not a substitute for that evidence. No unrelated player implementation or dependency change.
