# Source admission register

Consolidated on 2026-12-23 from the two research matrices at commit `aabeebc0707fb2b15ed29bfd4374e285cd18b879`. This is a decision index, not new live source testing. The original and expanded matrices preserve the underlying history, URLs and subsequent evidence. One primary category per source group, not per mirror or provider. All 67 groups remain unadmitted; no application implementation authorized by this record.

## Counts

| Primary evidence category | Groups |
| --- | ---: |
| RETRIEVAL_FAILED | 18 |
| CATALOG_ONLY | 14 |
| LIMITED_EVIDENCE | 10 |
| DOCUMENTED_IFRAME | 8 |
| PUBLISHER_RESTRICTION | 4 |
| ACCESS_BARRIER | 4 |
| NATIVE_CODE | 4 |
| APP_CLAIM | 1 |
| METADATA_ONLY | 2 |
| NATIVE_ARCH_CONTINUITY_RISK | 1 |
| RELOCATION | 1 |
| Total | 67 |

Eight documented iframe paths do not meet the zero-WebView requirement. Four groups classified as publisher restrictions require an applicable permission or supported contract. The other 55 groups lack sufficient independent-source evidence; this includes Nexa, whose restriction remains an additional flag, not erased by its primary app-claim category. These are evidence dispositions, not statements that a service or every mirror is nonfunctional.

## Group decisions

| ID | Group | Primary evidence | Disposition | Admission | Evidence summary |
| ---: | --- | --- | --- | --- | --- |
| 1 | Vumeto | METADATA_ONLY | EVIDENCE_PENDING | NO | Home identifies TMDB as metadata/artwork API; no media contract observed. |
| 2 | 7Movies | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Home API menu links to VidRift; published VidRift docs describe iframe. |
| 3 | Catflix | PUBLISHER_RESTRICTION | PERMISSION_OR_SUPPORTED_CONTRACT_REQUIRED | NO | Home explicitly objects to third-party use of its services; no authorized direct interface established. |
| 4 | PopcornMovies | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 5 | BingeBox | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 6 | Atlantic | NATIVE_CODE | EVIDENCE_PENDING | NO | Supplied v1.0.18 APK hash and v2 signer match publisher claims; ExoPlayer/PlayerView invokes, WebView and dynamic code loading present. Plugin and independent media contract unknown. |
| 7 | fprime | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Home requests JavaScript; no direct media contract in returned text. |
| 8 | ShuttleTV | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Third-party link disclaimer; no media API established. |
| 9 | SweetFox | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Only branding returned. |
| 10 | 111flix | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Third-party link disclaimer. |
| 11 | FlyStream | ACCESS_BARRIER | EVIDENCE_PENDING | NO | Anubis challenge returned; not bypassed. |
| 12 | CineLite | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Only URL returned. |
| 13 | Vivarium | ACCESS_BARRIER | EVIDENCE_PENDING | NO | Anubis challenge returned; not bypassed. |
| 14 | Sinya | ACCESS_BARRIER | EVIDENCE_PENDING | NO | Anubis challenge and automated-access restriction returned; not bypassed. |
| 15 | ArrowTV | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog and 4K labels; related Cinezo link. No native playback evidence. |
| 16 | Cinezo | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog, ArrowTV cross-link; no native playback evidence. |
| 17 | Cinejoy | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Only URL returned. |
| 18 | Movy | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Footer API links to Vidy; documented iframe. |
| 19 | Racz | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Footer API links to Vidy; documented iframe. |
| 20 | Way2Movies | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 21 | MoanaTV | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 22 | Cuebox | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Catalog shell requires JavaScript. |
| 23 | Reelix | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog and settings returned; no direct media contract established. |
| 24 | RiveStream | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Four documented integration examples use iframes; independent native contract unknown. |
| 25 | CorsFlix | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog returned; direct media contract not established. |
| 26 | P-Stream Forks | NATIVE_ARCH_CONTINUITY_RISK | EVIDENCE_PENDING | NO | Native target documented; original service shut down, original provider repository blocked; fork availability unknown. |
| 27 | Sleepy | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog returned; direct media contract not established. |
| 28 | MeowTV | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Only URL returned. |
| 29 | FlickyStream | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | Only URL returned. |
| 30 | Nexa | APP_CLAIM | EVIDENCE_PENDING | NO | Publisher native app claim; publisher restriction remains separately recorded. Retain public technical study. |
| 31 | Ghostflix | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 32 | WolfTV | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 33 | Dulo | RELOCATION | EVIDENCE_PENDING | NO | Page announces move to another domain; direct media contract unresolved. |
| 34 | Spacedom | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 35 | BingeBang | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Footer API links to BingeAPI; documented iframe. |
| 36 | Chillflix | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Home API link leads to Player API page documenting iframe and browser messaging. |
| 37 | Toflix | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Web retrieval failed. |
| 38 | Vuflix | CATALOG_ONLY | EVIDENCE_PENDING | NO | Catalog returned; direct media contract not established. |
| 39 | RIVO | METADATA_ONLY | EVIDENCE_PENDING | NO | Terms describe metadata via TMDB and links to third parties; no supported media contract established. |
| 40 | watched | NATIVE_CODE | EVIDENCE_PENDING | NO | Two supplied APKs: Media3/HLS, MediaCodec and AudioTrack confirmed; WebView invocation and static association; no live media. |
| 41 | Reeflix | ACCESS_BARRIER | EVIDENCE_PENDING | NO | Robots restriction on public search retrieval; no bypass. |
| 42 | Lightflix / Afterdusk | PUBLISHER_RESTRICTION | PERMISSION_OR_SUPPORTED_CONTRACT_REQUIRED | NO | Lightflix terms describe embedded players and restrict automated scraping; Afterdusk homepage inaccessible. |
| 43 | NUUH | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 44 | Bingr / SnugTV | PUBLISHER_RESTRICTION | PERMISSION_OR_SUPPORTED_CONTRACT_REQUIRED | NO | Bingr help distinguishes own browser player and embedded partner player; terms restrict API reverse engineering. SnugTV homepage inaccessible. |
| 45 | ThugTV / iMovies | CATALOG_ONLY | EVIDENCE_PENDING | NO | ThugTV catalog and third-party provider disclaimer; iMovies inaccessible. |
| 46 | Reelby | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 47 | Koddo | CATALOG_ONLY | EVIDENCE_PENDING | NO | Indexed settings describe subtitle UI; no media contract. |
| 48 | SvStream / Nomorflix / DioStream | LIMITED_EVIDENCE | EVIDENCE_PENDING | NO | First two returned no readable lines; DioStream indexed catalog. |
| 49 | Daoban | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 50 | TaroFlix / Cinetaro | CATALOG_ONLY | EVIDENCE_PENDING | NO | TaroFlix publisher catalog and third-party disclaimer; Cinetaro inaccessible. |
| 51 | Shrooms | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 52 | ZXCSTREAM | CATALOG_ONLY | EVIDENCE_PENDING | NO | Indexed catalog. |
| 53 | StreamlyFun | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 54 | CinemaOS | NATIVE_CODE | EVIDENCE_PENDING | NO | Pinned TV source confirms dual native engines, device-aware buffer/HDR/audio policies; custom AARs and full-flavor browser/plugin boundary. No supported independent media contract or UHD run. |
| 55 | Stellar | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Public publisher API describes iframe integration; terms restrict automated scraping. |
| 56 | Kaizoku | CATALOG_ONLY | EVIDENCE_PENDING | NO | Readable catalog. |
| 57 | HiveX | CATALOG_ONLY | EVIDENCE_PENDING | NO | Indexed changelog describes browser media engine selection and subtitle fixes. |
| 58 | Cyneva | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 59 | frameXTV | DOCUMENTED_IFRAME | DOCUMENTED_PATH_INCOMPATIBLE | NO | Public publisher API describes HTML5 iframe and postMessage. |
| 60 | Mapple | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 61 | Movi47 | NATIVE_CODE | EVIDENCE_PENDING | NO | Supplied TV APK: native player and app-owned WebView calls; phone build uninspected. |
| 62 | Cno / Beta / Flicx | CATALOG_ONLY | EVIDENCE_PENDING | NO | Cno and Flicx readable catalogs, beta inaccessible; no media contract. |
| 63 | Bikiniflix | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Homepage inaccessible. |
| 64 | NEPU | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | All three listed homepages inaccessible. |
| 65 | TungTube / Kinora | RETRIEVAL_FAILED | EVIDENCE_PENDING | NO | Both listed homepages inaccessible. |
| 66 | LE MOVIE | CATALOG_ONLY | EVIDENCE_PENDING | NO | Readable catalog. |
| 67 | ShowBox | PUBLISHER_RESTRICTION | PERMISSION_OR_SUPPORTED_CONTRACT_REQUIRED | NO | Publisher FAQ describes app and Chromecast support; terms restrict reverse engineering; no supported third-party media contract verified. |

## Reopening criteria

Reopen a group only on materially changed evidence: supported independent media interface with applicable content authorization, a qualifying test asset, and ability to perform native device playback tests. APK or source-code evidence alone does not establish that a provider can deliver media. For any eligible candidate, retain the existing requirements for rendered 3840x2160, native first frame, stability, seeking, tracks and target Android devices; HDR and premium audio output must be measured separately. No bypass of access restrictions or protected media mechanisms. No assumption of service outage from research-environment retrieval failures. No repeated static-count or public-page rechecks without a changed input.

- [Original evidence matrix](2026-12-23-source-evidence-matrix.md)
- [Expanded evidence matrix](2026-12-23-expanded-source-evidence.md)

Validation: 67 sequential unique IDs, 67 unique group labels, 11 mutually exclusive categories summing to 67, zero admissions. No source requests or runtime tests performed in this consolidation. Source gate remains NO-GO on current evidence, not a proof of technical impossibility.

2026-12-23 update: Atlantic row refined from the subsequent desktop-engine and Android-release evidence in the original matrix. Category counts and admission unchanged.

2026-12-23 update: Atlantic distribution trust evidence refined; category counts and admission unchanged.

2026-12-23 update: [Atlantic APK review](2026-12-23-atlantic-apk-static-review.md) upgrades group 6 to NATIVE_CODE; admission unchanged.

2026-12-23 update: [CinemaOS native engine deep review](2026-12-23-cinemaos-native-engine-deep-review.md) adds source-backed playback policies, limitations and test inventory. Category counts and admission unchanged.
