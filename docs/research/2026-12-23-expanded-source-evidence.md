# Expanded source evidence — 2026-12-23

Owner supplied a continuation of the original FMHY video list and requested investigation of its 4K entries. Source feasibility remains the sole priority; application/player implementation is deferred.

## Scope and counting

The supplied Markdown contains 23 explicitly 4K-labeled aggregator rows and 6 explicitly 4K-labeled dedicated-server rows, plus Basement and Aether already represented by the original P-Stream group. Thus 29 new rows, 35 named site options (excluding numbered mirrors/beta), 43 listed media-site addresses when numbered mirrors and beta are counted. Combined baseline is 67 row groups (38 + 29), not 67 independent backends. Willow is labeled 1080p with a separate 4K guide; track separately as conditional, not as a confirmed 4K entry. Multi-server rows do not explicitly specify 4K in the supplied excerpt. No 1080p-only or 720p-only entries admitted.

## Public documentation and homepage discovery

All 29 rows received targeted public documentation search queries; readable public results or retrieval attempts are recorded below. Numbered mirrors and named alternatives are grouped for counting, not assumed to share implementation. No playback, media URL extraction, account creation, protected endpoint access or APK execution took place. An inaccessible web retrieval is not a site outage.

| ID | Group (supplied label) | Observation | Disposition |
| --- | --- | --- | --- |
| 39 | RIVO | Terms describe metadata via TMDB and links to third parties; no supported media contract established. | META |
| 40 | watched | Readable catalog. | CATALOG |
| 41 | Reeflix | Robots restriction on public search retrieval; no bypass. | RESTRICTED_RETRIEVAL |
| 42 | Lightflix / Afterdusk | Lightflix terms describe embedded players and restrict automated scraping; Afterdusk homepage inaccessible. | RESTRICTED |
| 43 | NUUH | Homepage inaccessible. | UNREACHABLE |
| 44 | Bingr / SnugTV | Bingr help distinguishes own browser player and embedded partner player; terms restrict API reverse engineering. SnugTV homepage inaccessible. | RESTRICTED |
| 45 | ThugTV / iMovies | ThugTV catalog and third-party provider disclaimer; iMovies inaccessible. | CATALOG |
| 46 | Reelby | Homepage inaccessible. | UNREACHABLE |
| 47 | Koddo | Indexed settings describe subtitle UI; no media contract. | CATALOG |
| 48 | SvStream / Nomorflix / DioStream | First two returned no readable lines; DioStream indexed catalog. | LIMITED |
| 49 | Daoban | Homepage inaccessible. | UNREACHABLE |
| 50 | TaroFlix / Cinetaro | TaroFlix publisher catalog and third-party disclaimer; Cinetaro inaccessible. | CATALOG |
| 51 | Shrooms | Homepage inaccessible. | UNREACHABLE |
| 52 | ZXCSTREAM | Indexed catalog. | CATALOG |
| 53 | StreamlyFun | Homepage inaccessible. | UNREACHABLE |
| 54 | CinemaOS | Four listed domains inaccessible in homepage retrieval; indexed publisher download page and linked Android TV/desktop repositories. Android TV repository verified below. | APP_REPO |
| 55 | Stellar | Public publisher API describes iframe integration; terms restrict automated scraping. | EMBED |
| 56 | Kaizoku | Readable catalog. | CATALOG |
| 57 | HiveX | Indexed changelog describes browser media engine selection and subtitle fixes. | CATALOG |
| 58 | Cyneva | Homepage inaccessible. | UNREACHABLE |
| 59 | frameXTV | Public publisher API describes HTML5 iframe and postMessage. | EMBED |
| 60 | Mapple | Homepage inaccessible. | UNREACHABLE |
| 61 | Movi47 | Publisher About page claims its own native player and Android app; no verified source contract. | APP_CLAIM |
| 62 | Cno / Beta / Flicx | Cno and Flicx readable catalogs, beta inaccessible; no media contract. | CATALOG |
| 63 | Bikiniflix | Homepage inaccessible. | UNREACHABLE |
| 64 | NEPU | All three listed homepages inaccessible. | UNREACHABLE |
| 65 | TungTube / Kinora | Both listed homepages inaccessible. | UNREACHABLE |
| 66 | LE MOVIE | Readable catalog. | CATALOG |
| 67 | ShowBox | Publisher FAQ describes app and Chromecast support; terms restrict reverse engineering; no supported third-party media contract verified. | RESTRICTED |

## CinemaOS repository corroboration

Direct GitHub REST retrieval of cinema-os/CinemaOS-TV-App: archived=false; branch cinemaos; SPDX GPL-3.0; pushed_at 2026-12-23T17:36:51Z. README read at commit 8aadcf6f1d1c17c4391d569e0458a56d6dd62776, blob 1f958561577c353e157027c0c56b3be8f3cc0ef6. README explicitly identifies Kotlin, Jetpack Compose, TV Material 3, Media3, upstream NuvioTV and website account synchronization. It is documentary evidence of the client architecture only. Source implementation, external media contract, media rights and actual device playback are not verified. Similar-name unrelated CinemaOS products are excluded.

## Public evidence references

- https://rivo.st/terms
- https://bingr.st/help and https://bingr.st/legal/terms
- https://lightflix.app/zh-CN/terms
- https://stellar.rip/en/api and https://stellar.rip/nl/terms
- https://framextv.app/api
- https://www.movi47.site/about
- https://hivex.stream/discover
- https://www.showbox.media/terms_of_use and https://www.showbox.media/faq_list
- https://github.com/cinema-os/CinemaOS-TV-App/blob/8aadcf6f1d1c17c4391d569e0458a56d6dd62776/README.md
- https://github.com/fmhy/FMHY/wiki/Streaming

## Decision

0/29 newly added groups demonstrated native 2160p; combined original and expanded baseline 0/67. No verified supported direct media contract with eligible test content for these new candidates. No candidate is admitted. No Android playback, HDR, Atmos or Turkish audio validation. Original 38 dispositions preserved; no implementation. This is a public evidence pass, not an exhaustive mirror/security/source-code audit. Source-only research remains blocked on new supported direct-media evidence.

## Subsequent evidence: Movi47

Group 61 now has direct static evidence of native Media3 playback code and an application-owned WebView component. See [APK static evidence](2026-12-23-movi47-apk-static-evidence.md). APP_CLAIM is superseded by NATIVE_CODE_CONFIRMED / WEBVIEW_COMPONENT_PRESENT for this group; admission remains unverified. Other groups and baseline counts are unchanged.

## Subsequent evidence: CinemaOS

Group 54 APP_REPO is superseded by NATIVE_CODE_CONFIRMED / MULTI_SOURCE_ARCHITECTURE / FULL_VARIANT_WEBVIEW_REFERENCE_PRESENT. See [pinned source audit](2026-12-23-cinemaos-native-source-audit.md). Generic addon protocol documented; no independent CinemaOS live source contract or native UHD playback demonstrated. Combined admission remains 0/67.

## Subsequent evidence: CinemaOS provider layer

[Provider deep review](2026-12-23-cinemaos-provider-deep-review.md) establishes that playback eligibility can be true without a live media response, and plugin support differs between full and playstore variants. 17 additional files inspected; 41 upstream test annotations not executed. No group admission or playback evidence changed.

## Subsequent evidence: Nuvio upstream comparison

[Nuvio upstream and public addon contract](2026-12-23-nuvio-upstream-source-contract.md) confirms identical generic addon and server interfaces, divergent source implementations and an independent public example manifest. No verified CinemaOS media access or group admission change.

## Subsequent evidence: cross-platform source contract review

[Cross-platform review](2026-12-23-cross-platform-source-contract-review.md) confirms comparable NuvioMobile source abstractions and CinemaOS Desktop's documented libmpv playback. No new live source evidence or admission.

## Subsequent evidence: watched distribution

[Publisher recheck](2026-12-23-expanded-publisher-recheck.md) confirms group 40 publishes TV and phone apps. CATALOG is superseded by APP_DISTRIBUTION_CONFIRMED / ENGINE_UNKNOWN. No APK inspection, live media response or admission.

## Subsequent evidence: watched APK acquisition attempt

2026-12-23: Publisher downloads page was successfully retrieved and again confirms a TV APK and a separate phone APK. The TV APK link could not be retrieved by the web tool. Local curl against the publisher downloads page returned exit 6 (DNS resolution failure), HTTP 000, zero bytes. The direct file download tool also failed. No APK bytes were acquired and no manifest, DEX, signature, engine, or source path inspection occurred. This is an acquisition-environment failure, not evidence that the publisher's binary or service is unavailable to other clients. Group 40 remains APP_DISTRIBUTION_CONFIRMED / ENGINE_UNKNOWN; combined admission remains 0/67. The concrete next input is the owner-supplied unmodified TV APK, if available. No new report proliferation or application implementation.

## Subsequent evidence: supplied watched APKs

[Static APK review](2026-12-23-watched-apk-static-review.md): TV and mobile binaries parsed, Media3/HLS components and actual WebView invocation sites confirmed. Group 40 now MEDIA3_HLS_COMPONENTS_CONFIRMED / WEBVIEW_INVOCATIONS_PRESENT, not admitted; no source or playback execution.

## Subsequent evidence: watched semantic deobfuscation

[Semantic role matching and signature verification](2026-12-23-watched-semantic-deobfuscation.md): eight unique cross-build framework-call signatures matched; APK v2 signature and content digest valid for both supplied binaries. Partial role recovery only; no independent media source or admission verified. 0/67 unchanged.

## Subsequent evidence: three-APK static call graph

[Method-call graph evidence](2026-12-23-apk-call-graph-evidence.md): 218162 code-bearing methods and 1429792 invoke sites across watched TV, watched mobile and Movi47 TV. Shared WebView/HLS ancestors in watched; one declared-target association in mobile. Static graph is not runtime data flow or evidence of usable source access. Groups 40 and 61 remain unadmitted; 0/67 unchanged.

## Subsequent evidence: Movi47 phone build distinction

2026-12-23: Publisher https://movi47.site/app was directly retrieved and advertises Android phone v1.2.1, 14.8 MB, Android 7.0+. The older indexed https://movi47.site/download page describes phone v1.0.0, 3.7 MB, explicitly as a WebView-based shell. This is separate from the supplied and inspected 15,774,406-byte TV 1.0.0 APK. Neither phone APK has been acquired or statically analyzed. Do not extrapolate the old phone architecture to v1.2.1 or the TV build. Publisher https://cinemaos.me/apps again states third-party content sourcing, and targeted searches for watched and Movi47 supported independent media API documentation yielded no such contract. No new media or device test, source admission or application code. Combined 0/67 remains unchanged.

## Subsequent evidence: publisher and release consistency

2026-12-23: GitHub REST latest-release query for cinema-os/CinemaOS-TV-App returned v1.1.107, published_at 2026-12-23T17:36:53Z, prerelease=false, four assets. Publisher app page search snapshot (crawled last month) advertises v1.1.50; do not conflate the two observations or infer current publisher page state from stale indexing. CinemaOS-Desktop latest-release endpoint returned HTTP 404, not proof of no releases. Public publisher documentation rechecks for CinemaOS, Movi47 and watched did not establish a supported independent direct media contract. CinemaOS declares third-party content sourcing. Movi47 indexed page (crawled last month) shows v1.2.0, older than the prior v1.2.1 observation, so do not downgrade the recorded version on that basis. No new APK acquisition, execution or source-specific media playback. Group admissions unchanged at 0/67. Release metadata is not source feasibility evidence. No application coding.

## Subsequent evidence: Reeflix public security report

2026-12-23: Targeted documentation search returned third-party domain/reputation reports including https://gridinsoft.com/online-virus-scanner/url/reeflix-st and https://tools.malwaretips.com/url-scan/reeflix.st, reporting recent registration and risk indicators. These do not establish a malware verdict, independent media contract or playback capability. Prior retrieval restriction remains recorded; no bypass, media request or new admission. Combined 0/67 unchanged.

## Subsequent evidence: ten-candidate public-document recheck

2026-12-23: Ten named candidates rechecked for publisher-supported independent media documentation; TaroFlix, Reelby, Bikiniflix, NUUH, Daoban, StreamlyFun, Mapple, Shrooms, NEPU and Kinora. Direct public retrieval of https://taroflix.net/discover returned the publisher catalog and explicit third-party hosting disclaimer, corroborating the previous CATALOG classification. Third-party report https://gridinsoft.com/online-virus-scanner/url/taroflix-net describes React/Next.js; not a first-party implementation audit. https://tools.malwaretips.com/url-scan/reelby.st reports TMDB metadata references, not media access. https://www.scamadviser.com/check-website/bikiniflix.xyz states its content analysis failed; do not use its inconsistent automated reputation scores as a verdict. Direct retrieval attempts for the nine remaining named sites all returned inaccessible-page errors. These observations do not establish actual service outages or independent media contracts. No access bypass, media request, APK analysis or device playback occurred. No source admission changes. Combined 0/67. Further identical rechecks should be avoided absent changed inputs.
