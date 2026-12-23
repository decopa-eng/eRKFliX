# NuvioTV upstream comparison and public addon contract evidence

Date: 2026-12-23. Research only; source feasibility remains the sole priority. No application implementation, media extraction, private provider endpoint reproduction, or protection bypass.

## Provenance

NuvioMedia/NuvioTV default branch dev, commit d96970ca74498138ffcda781c07507071b1e6dbb, tree 4a856dd073719069e625077db035159ecf930d58. GitHub metadata reports GPL-3.0 and archived=false. Recursive tree contains 2711 entries, not truncated. Comparison baseline: cinema-os/CinemaOS-TV-App commit 8aadcf6f1d1c17c4391d569e0458a56d6dd62776, audited earlier.

Paths below are relative to app/src/main/java/com/nuvio/tv/.

| File | NuvioTV Git blob | CinemaOS Git blob | Result |
| --- | --- | --- | --- |
| data/remote/api/AddonApi.kt | ea3430a497d6586a6061a9f6fb72c04b00f90ed4 | ea3430a497d6586a6061a9f6fb72c04b00f90ed4 | identical |
| data/mediaserver/ServerProvider.kt | 8406d854420b2053288bd31eefa6af66314f2b7f | 8406d854420b2053288bd31eefa6af66314f2b7f | identical |
| core/streams/PlaybackAvailability.kt | 1e686b2830a01d74ffd0a20cd3d1b62f03cb0693 | 1a5a4e0b1b6988ca2b4d8b8238753a737b38ef12 | differs |
| data/repository/StreamRepositoryImpl.kt | 8386972acb02ce46d69e27c8d394ccc6172d2ed3 | da34aad186a66aab19f987b4101ec85e88f57f19 | differs |
| data/remote/dto/StreamResponseDto.kt | 0e0b2885c19dc844442379fe6712da82f8f95605 | 0575225fee140efe507d7255bd665f5c3f3dec94 | differs |
| domain/model/Stream.kt | 2060f4a4c288c23885783a0d5ed1ad91febff33c | 8eaf8d61e6e6b6df08511950846cc79bd0aadffd | differs |
| data/repository/AddonRepositoryImpl.kt | dcbd2d58b0d206c20cf9c430167be2a8ab0483b8 | 12427d962c1876a0c5b503db4a935e48a16b12f3 | differs |
| data/mediaserver/ServerStreams.kt | 1e7973256879db6c60d208e52e57ba14120cb8fa | 465adf29bcd6a95cd8102b94ab086c9b60b43e43 | differs |
| ui/screens/player/PlayerMediaSourceFactory.kt | 1ecc476be3982c75e4975c2dc9c872acc401a9cf | 7c2c1570ca0267fb69769dca89651f7f6b7e6a80 | differs |

Directly read five NuvioTV files: README (2ad24cdabb6467da5c66ead7f776664855b8ce4e), PlaybackAvailability, StreamRepositoryImpl and both AppFeaturePolicy variants. Full enables plugins, playstore disables them. Upstream eligibility also differs from measured media availability. Remaining comparison entries use tree hashes; no semantic diff or historical ancestry audit is claimed. NuvioMobile is an additional separate phone-client reference, not inspected in depth. Do not infer shared service availability from shared interfaces.

## Actual public contract retrieval

Official documentation: https://stremio.github.io/stremio-addon-sdk/protocol.html and https://stremio.github.io/stremio-addon-sdk/api/responses/stream.html. Distinguishes direct media URLs, external browser URLs and other transport types. For the minimal personal-use design, evaluate direct HTTP(S) media only, with eligible content; no P2P or additional engines adopted.

Official static example repository Stremio/stremio-static-addon-example commit 0372c60873665646f02f51a6538410614344141b.

| File | Blob | Observed evidence |
| --- | --- | --- |
| manifest.json | 2bb818c36a2d3973ed9bf10103de87902d995043 | catalog, meta and stream resources |
| catalog/movie/BigBuckBunnyCatalog.json | 836c85ee95beb88048caca6964333b33a1417c85 | one Big Buck Bunny item |
| stream/movie/BigBuckBunny.json | 59377928bf346c8769c013f86e89515f4ac64dff | one direct URL entry; no external URL |

All three Git files were retrieved and parsed as JSON. The live published manifest at https://stremio.github.io/stremio-static-addon-example/manifest.json was successfully retrieved, with matching addon identity and resources. Attempts to retrieve the hosted catalog and correct stream JSON failed in the web retrieval tool. An initial incorrect IMDb-ID request also failed; the pinned catalog revealed the actual example ID BigBuckBunny, and a corrected request was attempted. No actual media bytes or resolution measured. The example is not evidence of a 4K source.

Separately, the official Public Domain Movies addon manifest was retrieved live from the official addon registry's transport URL. It describes public-domain torrents and advertises catalog/stream resources. This is not an HTTP direct-media candidate for the current scope; no stream requests or torrent execution performed.

## Decision

Generic addon contract evidence has advanced from documentation to a successfully retrieved live manifest and parsed source-controlled direct-media example. Full live catalog/stream response and media playback remain unverified. No application code, dependencies or APK introduced. This is an independent open-content example, not one of the 67 owner-selected groups and not a substitute for the intended catalog. CinemaOS group 54 remains NATIVE_CODE_CONFIRMED / MULTI_SOURCE_ARCHITECTURE / FULL_VARIANT_WEBVIEW_REFERENCE_PRESENT. No independently supported CinemaOS media contract or actual UHD playback verified. Original source admission remains 0/67.
