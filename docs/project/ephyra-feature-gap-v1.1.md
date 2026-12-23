# eRKVISION — Ephyra feature-gap assessment v1.1

2026-12-23. Scope: feature-scope-v1.1.md (91 IDs). Primary base per VID-ADR-001: Ephyra pinned at ac1cf95ec391a6ebad946643bb712ac12f896b89, tree 46f634ac57814830e3aca82051ae2c19cf842586 (4032 entries, not truncated). Targeted source and documentation reads, plus previous pinned evidence. No build, runtime tests, whole-tree audit or source import. All 91 requirements have a planning disposition, zero accepted runtime requirements. Classifications are not completion percentages or proof of absence.

C = relevant code/port directly observed, still needs full acceptance; D = upstream documentation feature claim, not independent runtime proof; A = existing partial foundation but adaptation/verification needed; N = planned new eRKVISION work, equivalent not established; U = unresolved/insufficient evidence; O = optional baseline item. Scope priority remains M/H/O as approved. Evidence labels refer to index below; Scope means owner-approved feature register rather than upstream evidence.

Counts: A=39, U=16, C=14, D=10, N=9, O=3; total 91.

| ID | Priority | Requirement | Disposition | Evidence | Gap / acceptance |
| --- | --- | --- | --- | --- | --- |
| F-001 | M | Native 3840 × 2160 UHD playback | A | DeviceProfiles; ExoEngine | Native path exists; require exact rendered UHD on capable phone/TV. |
| F-002 | M | 720p, 1080p, 1440p, 2160p selection | A | ResolvePlayback; features.yaml | Bitrate/version selection exists; map actual representations to resolution. |
| F-003 | M | HDR10, HDR10+, Dolby Vision and HLG | A | DeviceProfiles; README | DV and HDR-related support; validate each required HDR format and actual output. |
| F-004 | M | H.264, HEVC, AV1 and VP9 | A | DeviceProfiles; MPVPlayer | Decoder-dependent support; verify four video codec families. |
| F-005 | M | 10-bit video | U | DeviceProfiles | No measured 10-bit output or complete profile matrix. |
| F-006 | M | Hardware video decoding | C | ExoEngine; MPVPlayer | Platform codec and mpv hwdec configuration present; hardware use not measured. |
| F-007 | H | Automatic frame-rate matching | D | README; ExoEngine | TV refresh switching described; renderer hooks present. |
| F-008 | H | Automatic display resolution matching | U | README | Refresh matching is not proof of display resolution switching. |
| F-009 | H | Dolby Vision profile conversion | D | README; ExoEngine | DV conversion claimed; review exact profile and native implementation. |
| F-010 | H | Aspect ratio, zoom and black-bar controls | C | MpvEngine | Zoom mode hook present; full aspect/black-bar controls pending audit. |
| F-011 | H | Live video quality diagnostics | A | README | Device-profile export exists by documentation; live quality HUD needed. |
| F-012 | M | Dolby Digital and Dolby Digital Plus | A | DeviceProfiles; ExoEngine | AC3/EAC3 negotiation and platform audio path; verify receiver. |
| F-013 | M | Dolby Digital Plus Atmos | A | ExoEngine; AudioDecoderFallback | EAC3/Atmos target and PCM fallback; AVR confirmation required. |
| F-014 | M | Dolby TrueHD and TrueHD Atmos | U | DeviceProfiles | TrueHD listed in capability negotiation; no AVR output proof. |
| F-015 | M | DTS, DTS-HD MA and DTS:X | U | DeviceProfiles | DTS listed; DTS-HD MA and DTS:X original output not established. |
| F-016 | M | FLAC, LPCM, AAC and Opus | A | DeviceProfiles | Audio codec lists; verify actual channel/format paths. |
| F-017 | M | Original encoded audio bitstream passthrough to AVR via compatible HDMI / ARC / eARC path | A | ExoEngine; MPVPlayer | No explicit audio-spdif in inspected MPVPlayer; enforce strict AVR bitstream policy. |
| F-018 | H | Automatic audio route detection | U | EngineDefaults | Audio attributes do not establish route capability detection. |
| F-019 | H | Audio/video synchronization | U | PlayerEngine | No measured A/V sync or correction controls confirmed. |
| F-020 | H | Night mode and dialogue enhancement | N | Scope | Plan optional processing separate from original bitstream. |
| F-021 | H | Multichannel audio and stereo downmix | A | ExoEngine | FFmpeg PCM fallback present; channel mapping and downmix quality unverified. |
| F-022 | H | Actual audio output indicator | N | Scope | Add explicit source/selected/output distinction and receiver evidence. |
| F-023 | M | Cinematic dark theme | A | README; features.yaml | Existing theme; replace visual identity with approved brand. |
| F-024 | M | Turkish user-facing interface | A | README | 38 translations claimed; Turkish coverage and new strings not audited. |
| F-025 | M | Complete Android TV remote navigation | D | README; TV manifest | Dedicated TV app and launcher; complete D-pad acceptance pending. |
| F-026 | M | Phone touch interface | D | README; phone manifest | Dedicated phone UI; acceptance pending. |
| F-027 | M | Movie and series categories | C | ItemCatalog | Movie/show/season/episode methods; catalog completeness unproven. |
| F-028 | M | Advanced search and filtering | A | features.yaml | Library filtering documented; verify advanced search and filters. |
| F-029 | H | Popular and new releases | A | MediaRepositoryImpl | Server-specific lists; add supported metadata discovery where needed. |
| F-030 | H | Cast, directors, genre, year and rating | A | ItemCatalog; README | Person and item metadata paths; full display audit pending. |
| F-031 | H | Trailer playback | U | README | No authorized native trailer path confirmed. |
| F-032 | H | IMDb and TMDB ratings | A | features.yaml | IMDb-related rating display documented; TMDB data interface not verified. |
| F-033 | H | Turkish voice search [explicitly selected] | N | Scope | Turkish voice input with consent and text fallback; no verified equivalent. |
| F-034 | H | Launch screen and theme personalization | A | features.yaml | Existing theme options; new launch artwork and profile settings. |
| F-035 | M | At least four independent profiles | A | ProfileLock; MediaRepositoryImpl | Server-user identities exist; independent local four-profile behavior needs adaptation. |
| F-036 | M | Profile names and avatars | D | features.yaml | Profile faces documented; creation/rename behavior unverified. |
| F-037 | M | Independent viewing history | A | UserDataReport; MediaRepositoryImpl | Server-scoped user state; independent household history across sources needed. |
| F-038 | M | Independent favorites | A | features.yaml; UserDataReport | Favorites and server reports; local cross-source isolation needed. |
| F-039 | M | Resume playback | C | ResolvePlayback; UserDataReport | Playback resolution and reporting exist; persistence acceptance pending. |
| F-040 | H | Personalized content recommendations | N | Scope | Plan profile-specific recommendation ranking. |
| F-041 | H | Optional profile PIN | C | ProfileLock | PIN and pattern operations exist; verify storage and lock semantics. |
| F-042 | O | Child profile and age filter | O | Scope | Optional; no child-filter completeness claim. |
| F-043 | H | Automatic phone/TV synchronization [explicitly selected] | A | UserDataReport | Existing server-based sync differs from required paired-device profile sync. |
| F-044 | H | Profile export and restore | U | Scope | No verified local profile export/restore path. |
| F-045 | M | Multiple media sources | A | ItemCatalog; PlaybackMedia | Ports useful; current primary server dependency; separate authorized source adapters. |
| F-046 | M | Independent source modules | C | ItemCatalog; PlaybackMedia; modules.md | Typed ports and adapter separation exist; extend without coupling. |
| F-047 | M | Source availability checks | A | MediaRepositoryImpl | Server reachability and stored fallback exist; separate source admission. |
| F-048 | M | Source ordering by quality | A | ResolvePlayback | Bitrate and source selection exist; verified quality ranking needed. |
| F-049 | H | Compatible alternative after source failure | A | ResolvePlayback | Source choice exists; independent admitted source failover needed. |
| F-050 | H | Prefer Turkish dubbed tracks | A | EngineDefaults; ResolvePlayback | Language preferences; explicit Turkish-dub preference needs validation. |
| F-051 | M | Original-language option | C | ResolvePlayback | Original audio language preference path exists. |
| F-052 | M | Resolution, HDR, codec and audio filters | A | DeviceProfiles; features.yaml | Capabilities and version picker; combined actual-format filtering needed. |
| F-053 | H | Source performance and reliability rating | N | Scope | Implement evidence-based reliability scoring. |
| F-054 | H | Manage unavailable sources | A | MediaRepositoryImpl; features.yaml | Unreachable server and retry UI; source-specific management needed. |
| F-055 | O | User-owned local media library | O | Scope | Optional independent local-library mode; downloads are not proof. |
| F-056 | M | Media3/ExoPlayer primary engine | C | ExoEngine | ExoPlayer builder directly inspected. |
| F-057 | H | libmpv alternative native engine | C | MpvEngine; MPVPlayer | libmpv engine construction directly inspected. |
| F-058 | H | Automatic engine switching | U | PlayerEngine; AudioDecoderFallback | Decoder fallback is not automatic alternate-engine handoff. |
| F-059 | M | Device-specific dynamic RAM management | A | MPVPlayer | Fixed 64/32 MiB demux buffers; adaptive memory policy needed. |
| F-060 | M | High-bitrate UHD buffering | A | MPVPlayer; ExoEngine | Buffer-related components exist; UHD performance not measured. |
| F-061 | H | Disk cache | U | Scope | Offline storage does not prove bounded playback disk cache. |
| F-062 | H | Automatic error recovery | C | AudioDecoderFallback; ExoEngine | Decoder recovery path exists; whole-session recovery audit pending. |
| F-063 | M | HLS, DASH, MP4, MKV and WebM | A | MediaSourceFactory; version catalog | Default media factory and HLS dependency; full five-format matrix unverified. |
| F-064 | H | Playback speed | U | PlayerEngine | Speed controls not specifically verified in this pass. |
| F-065 | M | Automatic next episode | D | features.yaml | Next episode and next season documented. |
| F-066 | H | Skip opening and ending credits | D | features.yaml | Intro/credit/recap skip documented. |
| F-067 | H | Still-watching prompt | D | features.yaml | Still-watching prompt documented. |
| F-068 | H | Episode and chapter navigation | D | features.yaml; PlaybackMedia | Chapter/trickplay and episode navigation documented; port exists. |
| F-069 | M | Automatic Turkish subtitle selection | A | EngineDefaults | Subtitle language preference exists; verify Turkish selection. |
| F-070 | M | SRT, ASS, SSA, VTT, PGS and TTML | A | MediaSourceFactory; features.yaml | Image subtitle and native parser paths; verify all six formats. |
| F-071 | M | Embedded and external subtitles | C | MediaSourceFactory; MpvEngine | External subtitle merge and mpv addition hooks. |
| F-072 | M | Subtitle size, color, outline and position | D | features.yaml | Subtitle styling documented. |
| F-073 | M | Manual subtitle delay | C | ExoEngine; MpvEngine | Manual subtitle delay hooks in both engines. |
| F-074 | H | Automatic subtitle synchronization [explicitly selected] | N | Scope | Documented subtitle sync/manual delay does not prove automatic speech alignment. |
| F-075 | O | Dual-language subtitles | O | Scope | Optional; dual language unverified. |
| F-076 | M | Turkish characters and encoding repair | U | Scope | Turkish encoding repair not verified. |
| F-077 | H | Offline playback of authorized content | A | README; PlaybackMedia | Phone downloads documented and local selection path; TV downloads explicitly absent. |
| F-078 | H | Download queue and storage management | A | README; modules.md | Phone download queue exists by documentation; TV gap and integrity tests. |
| F-079 | H | Local data backup | U | Scope | Local backup and restore not verified. |
| F-080 | M | Ad-free application | U | README | Ad-free claim not established by dependency/runtime audit. |
| F-081 | M | No mandatory cloud account | A | README; modules.md | Jellyfin sign-in required upstream; local no-server startup must be added. |
| F-082 | M | No WebView, iframe or hidden browser | U | Scope | Native engines present; whole-tree and dependency WebView exclusion unverified. |
| F-083 | M | Remove unnecessary permissions | A | phone manifest; TV manifest | Permission inventory needs merged-manifest review and least-privilege changes. |
| F-084 | M | Secure sensitive-data storage | U | ProfileLock | Lock functionality not proof of credential encryption or secret management. |
| F-085 | H | Local performance and error diagnostics | A | README; AudioDecoderFallback | Device profile export and errors exist; add measured playback diagnostics. |
| F-086 | H | Secure application updates | A | README | Upstream signed-release/reproducible-build claim; eRKVISION update channel not implemented. |
| F-087 | H | Phone as TV remote [explicitly selected] | N | README; Scope | Cast remote is not authenticated LAN remote; implement without Cast requirement. |
| F-088 | H | Jellyfin [owner amendment: only personal server for current scope] | C | DeviceProfiles; modules.md | Jellyfin adapter and device negotiation confirmed; real server acceptance pending. |
| F-089 | H | AI personalized recommendations [explicitly selected] | N | Scope | AI profile ranking not established; add local-first model or algorithm. |
| F-090 | H | Automatic Turkish subtitle translation [explicitly selected] | N | Scope | Automatic Turkish subtitle translation not established; add reversible permitted-text translation. |
| F-091 | H | Picture-in-picture (PiP) [explicitly selected] | C | phone manifest; PipAutoEnter | Phone PiP declaration and logic; TV device support and lifecycle acceptance pending. |

## Architecture decisions to validate

Ephyra version catalog: Kotlin 2.5.0, Compose 1.13.1, Media3 1.11.1, Room3 3.0.3, libmpv 1.5.1, FFmpeg decoder 1.9.0+1. These are declared versions, not resolved dependencies or verified availability. CinemaOS custom Media3 1.8.0 AARs must not be copied wholesale into this version. Preserve existing engine boundaries and adapt needed policies. Existing Ephyra catalog and playback ports are promising, but upstream README requires Jellyfin 12+ and MediaRepositoryImpl operates through the current MediaServer and stores. Need server-independent local startup/profile/catalog abstractions and supported authorized source adapters. Jellyfin remains the sole personal-server integration, not the only catalog source objective. CinemaOS-equivalent catalog coverage is an unverified goal, not permission or evidence of independent media access.

AVR: ExoEngine prioritizes platform decoding over FFmpeg and comments identify HDMI E-AC-3/Atmos passthrough; FFmpeg decodes to PCM. MPVPlayer sets ao/hwdec and 64/32 MiB demux bounds; no explicit audio-spdif in that inspected file. Device profile codec declarations do not prove receiver output. Strict original encoded bitstream must preserve track and object metadata, with no silent PCM or core fallback counted as success. Record AVR input on supported physical setups. UserDataReport describes transactional pending marks for downloaded rows; other items are report-only in inspected path, so do not claim comprehensive offline household sync. TV app explicitly lacks downloads and Cast per README; neither Cast nor public remote infrastructure is a substitute for selected local phone remote.

Next: audit exact device audio route and Media3/mpv passthrough path, dependency provenance and GPL obligations, native independent authorized media contract and scope gates. Controlled import remains blocked by existing source-first decision until applicable gates resolved. Original-source admission 0/67. No new tests run, no app or APK delivered. Brand binary upload remains separately pending.

## Pinned evidence index

- [README](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/README.md)
- [features.yaml](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/docs/features.yaml)
- [modules.md](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/docs/architecture/modules.md)
- [version catalog](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/gradle/libs.versions.toml)
- [ExoEngine](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/exo/ExoEngine.kt)
- [MPVPlayer](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/mpv/MPVPlayer.kt)
- [MpvEngine](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/mpv/MpvEngine.kt)
- [EngineDefaults](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/EngineDefaults.kt)
- [AudioDecoderFallback](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/exo/AudioDecoderFallback.kt)
- [MediaSourceFactory](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/exo/MediaSourceFactory.kt)
- [PlayerEngine](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/player/local/src/main/java/dev/jdtech/jellyfin/player/local/engine/PlayerEngine.kt)
- [DeviceProfiles](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/server/jellyfin/src/main/java/dev/jdtech/jellyfin/server/jellyfin/JellyfinDeviceProfiles.kt)
- [ResolvePlayback](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/playback/service/ResolvePlayback.kt)
- [PlaybackMedia](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/playback/port/PlaybackMedia.kt)
- [ItemCatalog](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/catalog/port/ItemCatalog.kt)
- [MediaRepositoryImpl](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/catalog/service/MediaRepositoryImpl.kt)
- [ProfileLock](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/profiles/service/ProfileLock.kt)
- [UserDataReport](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/application/src/main/kotlin/dev/jdtech/jellyfin/application/userdata/service/UserDataReport.kt)
- [phone manifest](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/phone/src/main/AndroidManifest.xml)
- [TV manifest](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/tv/src/main/AndroidManifest.xml)
- [PipAutoEnter](https://github.com/midasvo/ephyra/blob/ac1cf95ec391a6ebad946643bb712ac12f896b89/app/phone/src/main/java/dev/jdtech/jellyfin/PipAutoEnter.kt)
