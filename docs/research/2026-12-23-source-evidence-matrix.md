# Source evidence matrix — 2026-12-23

Owner decision: **research before application implementation**. Record all material findings, evidence limitations and failures in this canonical repository. Do not begin application coding, catalog UI or provider adapters before the source feasibility decision. Existing diagnostic tools are research-only. VID-POL-001 and premium audio requirements remain unchanged.

## Scope and method

The original owner-selected 38 advertised-4K entries (37 named sites and one P-Stream group) were checked again using public homepage/document retrieval, not a browser execution environment. Flixer and Hexa remain excluded (1080p). Numbered mirrors and children of the fork group are not separately counted. This is not every 4K entry on the current FMHY page; subsequent entries are outside this fixed baseline. No media requests, extraction, access-control bypass, APK inspection or Android playback occurred in this pass. Retrieval failures are tool-specific, not proof of site downtime.

Inventory reference: https://fmhy.net/video (streaming aggregator section, entries Vumeto through Vuflix).

## Per-entry observations

| # | Source | Checked URL | Evidence class | Observation | Native 2160p |
|---:|---|---|---|---|---|
| 1 | Vumeto | https://vumeto.live | META | Home identifies TMDB as metadata/artwork API; no media contract observed. | NOT VERIFIED |
| 2 | 7Movies | https://7movies.mn | EMBED | Home API menu links to VidRift; published VidRift docs describe iframe. | NOT VERIFIED |
| 3 | Catflix | https://catflix.mov | RESTRICTED | Home explicitly objects to third-party use of its services; no authorized direct interface established. | NOT VERIFIED |
| 4 | PopcornMovies | https://popcornmovies.st | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 5 | BingeBox | https://bingebox.st | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 6 | Atlantic | https://atlantic.st | LIMITED | Only URL returned. | NOT VERIFIED |
| 7 | fprime | https://fprime.at | LIMITED | Home requests JavaScript; no direct media contract in returned text. | NOT VERIFIED |
| 8 | ShuttleTV | https://shuttletv.pk | LIMITED | Third-party link disclaimer; no media API established. | NOT VERIFIED |
| 9 | SweetFox | https://sweetfox.st | LIMITED | Only branding returned. | NOT VERIFIED |
| 10 | 111flix | https://111flix.net | LIMITED | Third-party link disclaimer. | NOT VERIFIED |
| 11 | FlyStream | https://flystream.net | CHALLENGE | Anubis challenge returned; not bypassed. | NOT VERIFIED |
| 12 | CineLite | https://cinelite.st | LIMITED | Only URL returned. | NOT VERIFIED |
| 13 | Vivarium | https://vivarium.st | CHALLENGE | Anubis challenge returned; not bypassed. | NOT VERIFIED |
| 14 | Sinya | https://sinya.st | CHALLENGE | Anubis challenge and automated-access restriction returned; not bypassed. | NOT VERIFIED |
| 15 | ArrowTV | https://arrowtv.net | CATALOG | Catalog and 4K labels; related Cinezo link. No native playback evidence. | NOT VERIFIED |
| 16 | Cinezo | https://www.cinezo.st | CATALOG | Catalog, ArrowTV cross-link; no native playback evidence. | NOT VERIFIED |
| 17 | Cinejoy | https://cinejoy.pk | LIMITED | Only URL returned. | NOT VERIFIED |
| 18 | Movy | https://movy.sc | EMBED | Footer API links to Vidy; documented iframe. | NOT VERIFIED |
| 19 | Racz | https://www.racz.to | EMBED | Footer API links to Vidy; documented iframe. | NOT VERIFIED |
| 20 | Way2Movies | https://way2movies.vip | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 21 | MoanaTV | https://moanatv.live | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 22 | Cuebox | https://cuebox.tv | LIMITED | Catalog shell requires JavaScript. | NOT VERIFIED |
| 23 | Reelix | https://reelix.ac | CATALOG | Catalog and settings returned; no direct media contract established. | NOT VERIFIED |
| 24 | RiveStream | https://www.rivestream.app | DOC_PARTIAL | Home and full docs inaccessible; indexed docs mention embed and stream/download API. Direct native contract unresolved. | NOT VERIFIED |
| 25 | CorsFlix | https://watch.corsflix.net | CATALOG | Catalog returned; direct media contract not established. | NOT VERIFIED |
| 26 | P-Stream Forks | https://thingfoil.github.io/providers/essentials/targets/ | NATIVE_ARCH | Library documents native playback target. Basement and Aether homepages returned JavaScript shells. No actual candidate playback. | NOT VERIFIED |
| 27 | Sleepy | https://sleepy.lat | CATALOG | Catalog returned; direct media contract not established. | NOT VERIFIED |
| 28 | MeowTV | https://meowtv.ru | LIMITED | Only URL returned. | NOT VERIFIED |
| 29 | FlickyStream | https://flickystream.mov | LIMITED | Only URL returned. | NOT VERIFIED |
| 30 | Nexa | https://nexa.mov | APP_CLAIM | Home advertises Android and Android TV apps. /apps returned a nonstandard encoded-text response; app implementation not inspected. | NOT VERIFIED |
| 31 | Ghostflix | https://ghostflix.st | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 32 | WolfTV | https://wolftv.st | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 33 | Dulo | https://dulo.mov | MOVED | Page announces move to another domain; direct media contract unresolved. | NOT VERIFIED |
| 34 | Spacedom | https://spacedom.live | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 35 | BingeBang | https://bingebang.sx | EMBED | Footer API links to BingeAPI; documented iframe. | NOT VERIFIED |
| 36 | Chillflix | https://chillflix.lol | EMBED | Home API link leads to Player API page documenting iframe and browser messaging. | NOT VERIFIED |
| 37 | Toflix | https://toflix.co | UNREACHABLE | Web retrieval failed. | NOT VERIFIED |
| 38 | Vuflix | https://vuflix.co | CATALOG | Catalog returned; direct media contract not established. | NOT VERIFIED |

## Evidence class counts

- META: 1
- EMBED: 5
- RESTRICTED: 1
- UNREACHABLE: 8
- LIMITED: 10
- CHALLENGE: 3
- CATALOG: 6
- DOC_PARTIAL: 1
- NATIVE_ARCH: 1
- APP_CLAIM: 1
- MOVED: 1

Total: 38. The five EMBED rows are incompatible with the no-WebView requirement **when using the documented interface**, not proven technically incapable by all possible methods. META is metadata only; NATIVE_ARCH and APP_CLAIM are not direct integration evidence. All other classes are unresolved or blocked. No candidate admitted. No actual audio codec or HDR properties verified for any candidate.

## Corroborating primary documentation retrieved

- https://vidrift.net/docs/ — iframe API; browser player control.
- https://www.vidy.st/ — iframe and browser postMessage interface.
- https://bingeapi.com/docs/ — iframe integration.
- https://www.chillflix.lol/player-api — iframe and browser event interface, with an advertised 4K preference, not a measured 4K stream.
- https://www.rivestream.app/embed/docs — indexed description mentions stream/download APIs, but full retrieval failed in this pass.
- https://thingfoil.github.io/providers/essentials/targets/ — native player target in library documentation, not a test.
- https://nexa.mov/ — first-party app platform claim.
- https://basementx.pro/ and https://aether.st/ — JavaScript shell only.

The 38 rows record observations rather than source-code audits. Public server-side source code and live media contracts were not established for each provider. Do not infer that related sites share identical backends merely from UI similarity.

## Research completion gate

1. For each candidate, establish a documented direct media contract or record a justified exclusion/blocked decision. Do not treat an inaccessible page as a pass or categorical failure.
2. For an eligible source, use media that can legitimately be played in a third-party player and demonstrate Android Media3 native playback, selected and rendered video dimensions, first frame, 120-second stability, seek and available audio/subtitle selection.
3. Verify actual audio tracks (codec, channels, language, bit rate when known), HDR profiles and, for advanced audio, the actual receiver format. Do not infer Atmos from ordinary E-AC-3 or TrueHD.
4. Independently distinguish reference asset playback from candidate playback, and phone vs TV outcomes.
5. Decide whether at least one candidate satisfies the core product goal; if none can be established, record a blocked/no-go outcome rather than beginning implementation on unsupported assumptions.

Current result: **0/38 confirmed native 2160p, 0 candidate Android device tests, 0 verified candidate Atmos/HDR outputs. Research gate OPEN.** Previous FFmpeg reference tests and synthetic log-parser tests do not advance these candidate metrics. No code or APK is added by this commit.

## Subsequent evidence: Nexa publisher notice

2026-12-23: https://nexa.mov/apps was retrieved again. The readable body advertises fully native clients for Android/Android TV and desktop platforms, offline viewing and up to 4K. The same page exposes a Base64-encoded Russian-language copyright notice in the retrieved text. Its decoded plain-language meaning explicitly states that the project is not open source and prohibits copying/adapting original components and automated data collection without written permission. The homepage also describes third-party links. No supported independent media SDK or API was established in targeted public searches; unrelated same-name products and third-party circumvention tools are not supported contracts and were excluded. No media request, APK acquisition, bypass or playback performed. Update group 30 from APP_CLAIM to APP_CLAIM / PUBLISHER_RESTRICTION; remove it from priority independent integration absent publisher authorization. This does not establish that Nexa's own application cannot play media. Original 0/38 and combined 0/67 admissions unchanged. Prior evidence rows remain historical observations.

## Subsequent owner direction: Nexa

Retain Nexa in technical public-document compatibility research. Publisher restriction remains recorded separately from technical feasibility; no permission or live media access established. No source admission change.

## Subsequent evidence: RiveStream documentation clarification

2026-12-23: Current search-indexed page content from https://watch.rivestream.app/embed/docs and https://www.rivestream.app/embed/docs exposes four sections: Embed, Torrent, Aggregator and Download. The code examples in all four sections are iframe-based. The direct web open of the alternate docs still returned an inaccessible-page error, so the evidence is the search-indexed publisher document body, not a successful direct origin fetch. No endpoint execution, media request or playback attempted. The earlier DOC_PARTIAL status is superseded for the observed documented interfaces by EMBED_DOCUMENTATION_CONFIRMED / INDEPENDENT_CONTRACT_UNKNOWN. This is not proof that every possible interface is browser-only. The original five and two expanded EMBED groups plus RiveStream give eight groups with observed iframe-oriented integration documentation. No source admission change.

## Subsequent evidence: Atlantic and previously limited candidates

2026-12-23: The search-indexed publisher Android page (https://atlantic.st/android, crawled last month) advertises APK v1.0.9, 21.7 MB, Android 7.0+, phones and Android TV, offline playback, separate first-launch source plugin and published file/signing-certificate SHA-256 verification values. Direct page open returned zero readable lines; the version is a documented snapshot, not a verified latest version. No APK or plugin acquired, installed, or executed. Player engine and supported independent media contract unknown. Group 6 LIMITED superseded by APP_DISTRIBUTION_CLAIM / SEPARATE_PLUGIN_CLAIM / ENGINE_UNKNOWN. CineLite and FlickyStream third-party Gridinsoft reports describe React/PWA or PWA characteristics (https://gridinsoft.com/online-virus-scanner/url/cinelite-st and https://gridinsoft.com/online-virus-scanner/url/flickystream-mov); no first-party native source contract established. SweetFox third-party security reports raise risk concerns (https://scanner.pcrisk.com/scan-results/sweetfox.st and https://gridinsoft.com/online-virus-scanner/url/sweetfox-st); not an independent malware verdict. Dulo original homepage returned a readable relocation notice, corroborating MOVED, no change to source admission. No live media requests, playback or application code. Combined 0/67 unchanged.

## Subsequent evidence: P-Stream original service continuity

2026-12-23: TorrentFreak's dated 2026-03-06 report quotes the operator announcing the shutdown of the original public P-Stream instance following DMCA-related legal pressure (https://torrentfreak.com/pirate-streaming-portal-p-stream-shuts-down-following-ace-mpa-pressure/). Rechecked GitHub API: p-stream/p-stream archived=true; p-stream/providers HTTP 451 DMCA block created 2026-03-17T22:11:34Z; p-stream/providers-api archived=false; xp-technologies-dev/p-stream archived=true. This corroborates prior repository observations and adds original service continuity evidence. Do not infer that independent Basement/Aether forks are unavailable, that an unarchived API repository is a supported media service, or that the group is technically impossible. Group 26 retains native architecture evidence with original-service shutdown and maintenance-risk flags; no supported independent media contract or native UHD run established. No blocked repository retrieval attempted, no media access, no application implementation. Combined admission remains 0/67.

## Subsequent evidence: Atlantic desktop engine and Android release

2026-12-23: Search-indexed publisher apps page https://atlantic.bz/apps (crawled four days earlier) advertises Android APK v1.0.18, 21.8 MB, Android 7.0+, and Atlas Windows v3.2.0, 24.8 MB, Windows 10+, built on mpv with conditional 4K/HDR. Earlier indexed https://atlantic.st/android documents Android v1.0.9 and first-launch source plugin. Direct retrieval of the .bz apps and Android pages produced no readable lines. These are dated index observations, not binary or independently verified current release claims. Targeted searches did not establish a documented supported independent plugin interface. Windows mpv statement does not establish Android engine or independence from browser-based acquisition. Unrelated Atlantic Player IPTV app excluded. No APK, plugin, media bytes or device execution; group 6 remains APP_CLAIM / EVIDENCE_PENDING. Combined admission remains 0/67.

## Subsequent evidence: Atlantic distribution trust and plugin boundary

2026-12-23: Compared indexed publisher-branded Android documentation for v1.0.9, v1.0.16 and v1.0.18. All three advertise identical signing-certificate SHA-256 `284cb87f31d7c73ff61599792ebe3c3a87941ed5beb821f6b64ff24d7999eb17`, while file SHA-256 values differ:

| Android version | Advertised file SHA-256 |
| --- | --- |
| 1.0.9 | `b9905cb0643d8f386bff5a914d5936b7a32b64802d508f57c1b72f955e1b86e4` |
| 1.0.16 | `b9ed99b5f2adbe7c626e2578e471ac2d6fe3afc9435dc2bc8276390cf8f53537` |
| 1.0.18 | `0fe409725c26e5932f8587947c08989454b436b9ef90bab556ad590c4f42356f` |

Digest syntax and uniqueness checked. These are publisher-declared values, not verified signatures, proof of developer identity or safety. The intermediate indexed page uses a different domain; its operator identity was not independently established. The current v1.0.18 Android page explicitly retains separate first-launch source plugin installation; its type, package identity, independent signature and update trust remain unknown. Account/passkey support, guest browsing, remote-friendly TV layout, offline downloads and in-app updates are publisher claims. Windows Atlas mpv claim remains platform-specific. No documented supported independent plugin contract found. If plugin contains remotely loaded executable code, separate integrity and provenance checks are required; its actual format is not established. Android security reference: https://developer.android.com/privacy-and-security/risks/dynamic-code-loading and signature verification reference: https://developer.android.com/tools/apksigner. Local /mnt/data inventory contained only the three previously supplied APKs (Movi47 and two watched builds); no Atlantic APK. curl direct publisher Android page returned exit 6, HTTP 000, zero bytes (DNS resolution failure). Direct web opens of .st and .bz Android pages returned no readable lines. No binary inspection, installation, private interface extraction, source playback or application code. Group 6 remains APP_CLAIM / EVIDENCE_PENDING. Next meaningful evidence: unmodified publisher APK and, if independently supplied as a public authorized artifact, its plugin, for read-only compatibility and security inspection. 0/67 unchanged.

## Subsequent evidence: Atlantic desktop first-launch setup

2026-12-23: Indexed publisher https://atlantic.bz/apps (crawled four days earlier) names the Windows installer atlas-app.exe and declares SHA-256 `cc94472f72375ee118026da80fb9bfc7a802bf8395c4515ce1830dba11c1c150` for Atlas 3.2.0. It describes first-launch setup of the video player and tools, pre-playback quality/audio selection and Trakt/Simkl sync. This adds a post-install component trust boundary; it does not establish whether files are downloaded, embedded, or how their authenticity is checked. Indexed https://atlantic.bz/android (crawled three days earlier) describes in-app update checks and phone-to-TV account/key transfer, and repeats the recommendation to trust APKs from atlantic.st even though the indexed page is on atlantic.bz. Domain ownership equivalence, actual update verification, account transfer implementation, installer Authenticode, and loaded component integrity remain unverified. Targeted public searches for an attributable Atlas source repository and independently supported Android plugin documentation found none; unrelated Atlas repositories excluded. No binary acquired, no install, no execution, no credentials or media requests. Do not disable platform security warnings based on the publisher's instructions. Group 6 remains APP_CLAIM / EVIDENCE_PENDING; no change to admission register or 0/67. Further identical documentation searches are not useful without a changed artifact or supported contract.

## Subsequent evidence: supplied Atlantic v1.0.18 APK

[Static APK review](2026-12-23-atlantic-apk-static-review.md): published file hash and signer match; v2 signature and content digest valid. 96753 code-bearing methods; 7 ExoPlayer and 94 PlayerView invocation sites; 76 WebView and 4 DexClassLoader invocations. Group 6 NATIVE_CODE, not admitted. No plugin or media execution.
