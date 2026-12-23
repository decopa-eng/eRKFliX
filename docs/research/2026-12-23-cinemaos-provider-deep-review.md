# CinemaOS provider deep review — 2026-12-23

Research only; continuation of the pinned 17-file CinemaOS architecture audit. Source feasibility remains the sole priority. No implementation, code adoption, private provider endpoint reproduction, media requests or access-control bypass.

## Provenance

Upstream cinema-os/CinemaOS-TV-App, commit 8aadcf6f1d1c17c4391d569e0458a56d6dd62776, tree 227af6a515fb9a8671061c43b0f8021da7669641. Recursive Git tree read: 2434 entries, not truncated. Seventeen additional distinct files read, for 34 distinct files across the two targeted passes, not an exhaustive audit. No build or runtime execution.

Paths below are relative to app/src/main/java/com/nuvio/tv/ unless otherwise indicated.

| File | Git blob | Evidence |
| --- | --- | --- |
| core/streams/PlaybackAvailability.kt | 1a5a4e0b1b6988ca2b4d8b8238753a737b38ef12 | eligibility based on enabled resources, types, embedded entries, built-in feature policy and personal media servers; not a live media probe |
| data/mapper/StreamMapper.kt | 6bd84882a5ab89fe81b8abbf91e1b8fa454035d7 | typed mapping, external links, subtitle data and source-described quality |
| data/mediaserver/ServerStreams.kt | 465adf29bcd6a95cd8102b94ab086c9b60b43e43 | enabled server connections, candidate mapping and source attribution |
| data/remote/dto/AddonManifestDto.kt | 896cd3a2790e0577c4fac5d4f622fcb70322d75f | manifest identity, resources, types and ID-prefix declarations |
| data/repository/AddonRepositoryImpl.kt | 12427d962c1876a0c5b503db4a935e48a16b12f3 | cached manifest loading and refresh, enabled state and ordering |
| data/mediaserver/jellyfin/JellyfinProvider.kt | ba5dd4222520b8e6c87f478940e1049afe3389ee | personal Jellyfin library provider specialization |
| data/mediaserver/emby/EmbyProvider.kt | 434d4019726494adc0b984819fedf7ed5e2b3a74 | personal Emby library provider specialization |
| data/mediaserver/plex/PlexProvider.kt | 2724fd188909ae9c51ecb243ab6d4a9511787116 | personal Plex candidate and playback-session handling, direct play and alternative delivery |
| data/mediaserver/mediabrowser/MediaBrowserProvider.kt | d09c2ef1d6fd9d19446e450e47cd262b7790ec34 | shared personal-server playback preparation, separate direct play/direct stream/transcode dispositions |
| app/src/full/java/com/nuvio/tv/core/build/AppFeaturePolicy.kt (repo-relative) | fe00a649064b81b6f33deb264e890e68419ec715 | pluginsEnabled true |
| app/src/playstore/java/com/nuvio/tv/core/build/AppFeaturePolicy.kt (repo-relative) | 2014e035138dd6d3a4d47e3ea87c7717c80a4be6 | pluginsEnabled false |

Test paths relative to app/src/test/java/com/nuvio/tv/:

| File | Git blob | Annotated tests | Scope |
| --- | --- | ---: | --- |
| core/streams/PlaybackAvailabilityTest.kt | 9f421b78704d4ba88cc017a49634b46230ecc10e | 7 | matching enabled/type/prefix eligibility; metadata-only exclusions |
| data/repository/StreamRepositoryPluginIsolationTest.kt | 9d1c520d8452d50d36a4ce703e0f5771aef0c092 | 9 | mocked provider isolation, attribution and search continuation |
| data/repository/StreamSearchSessionCacheTest.kt | 9fc5eae0512837172aa00b4d4660d8dabe7e6d1e | 4 | search-mode isolation and cached result selection |
| data/mediaserver/ServerPlaybackTest.kt | db34c54a35789a51bf2511e852d9dd10e6b8c45b | 12 | fake personal server, direct-play preference, fallback and lifecycle |
| data/mediaserver/FakeServerProvider.kt | d41b9c06df0f58bd0a23fc66d335f376c2f5b1df | 0 | fake provider fixture |
| data/mediaserver/mediabrowser/MediaBrowserPlaybackTest.kt | e927199fdfff94ce5461fcb130aa9f2bebf6bf80 | 9 | asserted direct play, direct stream and transcode outcomes |

41 annotated tests identified in these five test files; zero executed. Test names and assertions are not evidence of current passing tests or live service availability.

## Material conclusions

1. The generic HTTP addon layer is real and has typed manifests and stream responses. Public Stremio protocol and stream-object documentation independently define direct URLs versus external browser URLs: https://stremio.github.io/stremio-addon-sdk/protocol.html and https://stremio.github.io/stremio-addon-sdk/api/responses/stream.html . This supports a generic architecture for eligible media, not proof of a supported independent CinemaOS commercial media API.
2. PlaybackAvailability.canStream is an eligibility predicate, not a network or decoder test. The built-in feature-policy branch can be true for supported content types without confirming a media response. Cached metadata or an enabled compatible addon can also satisfy eligibility. Therefore catalog presence, UI availability and source-description quality cannot establish live native 4K. Preserve distinct evidence for catalog, supported contract, live valid media response, rendered first frame, selected/rendered UHD and stability.
3. The full distribution enables plugins; playstore disables them. The prior audit established full-only CloudStream dependency, WebView references and dynamic loading. These two flags do not constitute a complete zero-WebView audit of either flavor or establish which sources are currently usable.
4. Personal-server code contains separate direct-play, direct-stream and transcode paths. The code may be useful for independently authorized personal libraries, not as a replacement for the original film-catalog requirement. Original-track preservation and actual receiver output are untested.
5. Do not copy the full fork, dynamic provider execution or undocumented resolver mechanisms to eRKFliX. No specific private endpoints, credentials, third-party extraction implementation or evasion mechanisms reproduced. Further source admission requires supported interfaces and eligible media plus actual playback evidence.

## Status

CinemaOS group 54: NATIVE_CODE_CONFIRMED / MULTI_SOURCE_ARCHITECTURE / FULL_VARIANT_WEBVIEW_REFERENCE_PRESENT; additionally eligibility-not-live and flavor-dependent plugin behavior confirmed. Generic addon contract documented separately; no actual independent CinemaOS media response, native 2160p, Atmos/HDR or Turkish audio verified. No Android tests. Combined source admission remains 0/67 (0/38 + 0/29). Research blocked on supported direct source evidence, no application coding.
