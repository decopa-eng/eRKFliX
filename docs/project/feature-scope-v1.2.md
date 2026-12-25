# eRKVISION — owner-approved feature scope v1.2

Date: 2026-12-23. Decision: VID-SCOPE-001. Status: approved functional scope; implementation and acceptance pending. This is the historical approval record carried forward into the canonical v1.2 register; the controlling amendment A02 below takes precedence over earlier statements. Owner amendment VID-SCOPE-001-A01 (2026-12-23): mandatory original encoded-audio passthrough to an AVR on compatible hardware; Jellyfin is the only personal media server in current delivery scope. Plex and Emby are deferred, not rejected permanently. Supersedes v1.0 where inconsistent. Owner explicitly accepted the 86-item baseline and selected eight additions: automatic phone/TV synchronization, phone as TV remote, voice search, Jellyfin/Plex/Emby, AI recommendations, automatic Turkish subtitle translation, automatic subtitle synchronization and PiP.

## Controlling owner amendment VID-SCOPE-001-A02 — 2026-12-24

Owner instruction: “Telefonun TV kumandası olması / Bağımsız çevrimiçi katalog / bu ikisi şimdilik kalsın sonra gerekirse yaparız”.

Two work packages are deferred, not deleted, rejected permanently, or accepted as implemented:

| Work package | Current delivery decision |
| --- | --- |
| F-087 — phone as TV remote | Deferred entirely. No new remote-control discovery, controller pairing, navigation/volume commands or associated acceptance work. |
| Independent online catalog and providers | Defer independent online catalog aggregation, CinemaOS online catalog parity, third-party provider discovery/admission and independent-provider integration. The independent-provider portions of F-027–F-032 and F-045–F-054 are nonblocking; shared authorized Jellyfin/local metadata, search, track selection, quality, capability and failure-handling behavior remains in scope where applicable. |

Do not resume these packages without an owner request. Preserve prior evidence, original feature IDs, source-admission criteria and all lawful-access/native-playback constraints. The original 0/67 independent-source admission is historical research status, not a release blocker for the current Jellyfin/local delivery. This amendment does not authorize any additional online source or imply catalog parity. No single reduced count of active numbered features is asserted because the catalog package spans shared and independent-only acceptance clauses.

Keep F-025 ordinary Android TV D-pad navigation, F-043 automatic phone/TV synchronization (not remote control), F-088 Jellyfin, local playback/catalog, F-040/F-089 personalized recommendations for authorized libraries, F-074 automatic subtitle synchronization, F-090 Turkish subtitle translation, and mandatory F-017 AVR bitstream passthrough in current scope. No independent-catalog dependency should block these functions. Existing approvals and evidence requirements for all other features remain unchanged. Reuse current application/runner work rather than redesigning or removing working code.

The original 91 IDs and priority assignments below are preserved for traceability. Current acceptance must apply this amendment before interpreting their historical wording. No implementation or test success is established by this scope decision.

## Owner amendment VID-SCOPE-001-A03 — 2026-12-25

Owner approved direct TMDB metadata integration for local films and series, independent of Jellyfin. Add title/year/type matching with user confirmation, posters/backdrops, Turkish metadata, credits, TMDB ratings, seasons/episodes, similar-title recommendations and local caching. Preserve local file identity, playback authority and profile isolation. Use official read-only API with user-provisioned credentials, explicit network consent, secure device-local storage, required TMDB approved logo and attribution, and no secret in the public repository or APK. Network failure must not block local playback. This is metadata enrichment, not independent online catalog aggregation, streaming-source discovery or source admission; A02 deferrals remain unchanged. F-087 stays deferred; F-027–032/F-040/F-089 applicable metadata clauses extend to local media. This is scope approval, not completed implementation or license acceptance on behalf of the user.

## Scope accounting and priorities

- 86 original numbered items retained as F-001 through F-086.
- Three selected additions overlap F-033, F-043 and F-074; those are explicitly confirmed delivery requirements.
- Five distinct additions F-087 through F-091. F-088 now covers Jellyfin only (Plex and Emby deferred by owner); F-089 augments rather than replaces ordinary recommendations F-040.
- Total 91 unique numbered requirements/optional baseline items: 45 mandatory (M), 43 high-priority (H), 3 optional (O). All eight explicitly selected items were committed in the original approval; F-087 is now deferred under A02; assigned H priority means planned delivery, not permission to omit. Original priority retained except F-033 elevated from optional to H. Newly selected items assigned H as planning default, not owner-specified ordering.
- Unselected extras do not add new committed requirements. Baseline optional F-042, F-055, F-075 stay optional and non-blocking. Baseline high-priority authorized offline downloads F-077/F-078 remain approved even though the duplicate extra was not selected. No new IPTV, NAS/SMB/DLNA integration, Trakt/Simkl, Chromecast or expanded parental-control requirement. Do not infer approval of those integrations. This interpretation resolves duplicate/overlapping baseline and extra choices without deleting the approved baseline.

## Governing boundaries

VID-POL-001 remains private household use, at least four independent profiles, Android phones and Android TV, Turkish UI, native playback, no ads, no mandatory cloud account, no commercial/public multi-tenant service or Google Play distribution. User-selected automatic synchronization and remote control authorize household device-to-device functionality, not a public backend or remote Internet access. Default proposal is authenticated LAN pairing with local storage and device-local hardware settings; remote access/cloud architecture requires a separate scope decision. No paid AI service or model vendor selected; prefer local inference, explicit user consent for any external processing, and avoid unnecessary dependencies. No private source extraction or bypass of access controls. Personal use alone is not proof of content rights. Source admission register remains 0/67 verified original candidate native UHD providers; four groups have static native-code evidence only. Feature approval does not itself lift the source-first implementation gate or admit any provider.

## Canonical feature register

Priority: M mandatory; H high priority; O optional. Acceptance notes are proposed testable interpretations, not executed tests or hardware guarantees.

### Video and display

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-001 | M | Native 3840 × 2160 UHD playback | Selected format and rendered dimensions independently verified on supported devices. |
| F-002 | M | 720p, 1080p, 1440p, 2160p selection | Select available actual representations; no fabricated upscale quality. |
| F-003 | M | HDR10, HDR10+, Dolby Vision and HLG | Validate each supported stream and device output; label fallback. |
| F-004 | M | H.264, HEVC, AV1 and VP9 | Decode authorized test vectors on capable hardware. |
| F-005 | M | 10-bit video | Confirm bit depth and decoder path. |
| F-006 | M | Hardware video decoding | Record actual hardware decoder; distinguish software fallback. |
| F-007 | H | Automatic frame-rate matching | Match supported refresh modes; restore original mode. |
| F-008 | H | Automatic display resolution matching | Switch supported modes without changing source quality claims. |
| F-009 | H | Dolby Vision profile conversion | Validate conversion and label loss of original profile/enhancement data. |
| F-010 | H | Aspect ratio, zoom and black-bar controls | Preserve default aspect; user controls are reversible. |
| F-011 | H | Live video quality diagnostics | Report actual format, decoder, size and display mode. |

### Premium audio

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-012 | M | Dolby Digital and Dolby Digital Plus | Validate AC-3 and E-AC-3 decode/output. |
| F-013 | M | Dolby Digital Plus Atmos | Confirm JOC track and compatible receiver output. |
| F-014 | M | Dolby TrueHD and TrueHD Atmos | Verify original track and compatible output separately. |
| F-015 | M | DTS, DTS-HD MA and DTS:X | Verify each format and distinguish core/downmix fallback. |
| F-016 | M | FLAC, LPCM, AAC and Opus | Validate representative multichannel and stereo tracks. |
| F-017 | M | Original encoded audio bitstream passthrough to AVR via compatible HDMI / ARC / eARC path | Native passthrough of AC-3, E-AC-3, DD+ Atmos, TrueHD, TrueHD Atmos, DTS, DTS-HD MA and DTS:X where the complete device/HDMI/AVR path supports each format. Require AVR-confirmed input format; decoding to PCM, DTS core fallback, downmix, transcoding and silence are not original-bitstream acceptance. Ordinary ARC is not assumed to carry lossless HD formats. |
| F-018 | H | Automatic audio route detection | Detect route changes and supported output capabilities. |
| F-019 | H | Audio/video synchronization | Measure and allow correction of timing offset. |
| F-020 | H | Night mode and dialogue enhancement | Optional reversible processing; do not label processed audio original bitstream. |
| F-021 | H | Multichannel audio and stereo downmix | Preserve original when possible; clearly label fallback. |
| F-022 | H | Actual audio output indicator | Differentiate source track, selected track, configured passthrough, actual observed output, PCM, downmix and transcode. Do not claim AVR confirmation from a codec label or app setting alone. |

### Interface and discovery

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-023 | M | Cinematic dark theme | Consistent readable phone and TV layouts. |
| F-024 | M | Turkish user-facing interface | All first-party UI text and user messages localized. |
| F-025 | M | Complete Android TV remote navigation | D-pad focus, select, back and playback controls work without touch. |
| F-026 | M | Phone touch interface | Touch layout supports playback and profile navigation. |
| F-027 | M | Movie and series categories | Display available authorized catalog metadata. |
| F-028 | M | Advanced search and filtering | Search and filter available metadata without misleading availability. |
| F-029 | H | Popular and new releases | Use supported metadata and accurate dates. |
| F-030 | H | Cast, directors, genre, year and rating | Show available attributed metadata. |
| F-031 | H | Trailer playback | Use supported authorized native playable trailers only. |
| F-032 | H | IMDb and TMDB ratings | Use permitted data interfaces; show unavailable status when absent. |
| F-033 | H | Turkish voice search [explicitly selected] | Consent-based microphone use; Turkish recognition and text fallback. |
| F-034 | H | Launch screen and theme personalization | Persist chosen profile-level UI settings. |

### Household profiles

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-035 | M | At least four independent profiles | Create and switch four or more; no arbitrary four-profile cap. |
| F-036 | M | Profile names and avatars | Create, edit and select local identities. |
| F-037 | M | Independent viewing history | No cross-profile record leakage. |
| F-038 | M | Independent favorites | Favorites and watchlists isolated by profile. |
| F-039 | M | Resume playback | Persist correct profile, title/episode and position. |
| F-040 | H | Personalized content recommendations | Profile-specific recommendations; separate from AI requirement F-89. |
| F-041 | H | Optional profile PIN | Local protection, recovery and rate limiting; not a claim of OS-level security. |
| F-042 | O | Child profile and age filter | Retained optional idea from baseline; additional parental controls not selected; not a delivery blocker. |
| F-043 | H | Automatic phone/TV synchronization [explicitly selected] | Authenticated LAN pairing; per-profile sync of progress, favorites and preferences; deterministic conflict handling. |
| F-044 | H | Profile export and restore | Versioned local export; verify recovery and isolation. |

### Media sources

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-045 | M | Multiple media sources | Only supported authorized media interfaces; source admission independently measured. |
| F-046 | M | Independent source modules | Typed native contract; no hidden browser, private resolver cloning or unnecessary executable plugin loading. |
| F-047 | M | Source availability checks | Separate metadata/eligibility from real authorized playback evidence. |
| F-048 | M | Source ordering by quality | Rank actual verified formats; distinguish unverified labels. |
| F-049 | H | Compatible alternative after source failure | Use only independently admitted authorized alternatives. |
| F-050 | H | Prefer Turkish dubbed tracks | Use verified language metadata or actual track inspection. |
| F-051 | M | Original-language option | Preserve available original audio track. |
| F-052 | M | Resolution, HDR, codec and audio filters | Use verified format when available, label provisional hints. |
| F-053 | H | Source performance and reliability rating | Use observed outcomes with timestamps and sufficient evidence. |
| F-054 | H | Manage unavailable sources | Record failure status; do not infer global outage from local failure. |
| F-055 | O | User-owned local media library | Baseline optional local-file capability; separate from selected personal-server integration. |

### Playback runtime

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-056 | M | Media3/ExoPlayer primary engine | Native first frame and measured playback on target devices. |
| F-057 | H | libmpv alternative native engine | Validate fallback benefit and dependency trust before adopting. |
| F-058 | H | Automatic engine switching | Bounded compatible failover, preserving position and preferences. |
| F-059 | M | Device-specific dynamic RAM management | Measure memory and avoid unbounded buffers. |
| F-060 | M | High-bitrate UHD buffering | Measure sustained playback and resource use on representative devices. |
| F-061 | H | Disk cache | Bound disk use, cleanup and integrity; separate from offline storage. |
| F-062 | H | Automatic error recovery | Bound retries; do not retry policy-denied access as a bypass. |
| F-063 | M | HLS, DASH, MP4, MKV and WebM | Use eligible media test vectors; protected media requires supported lawful path. |
| F-064 | H | Playback speed | Maintain A/V synchronization; label audio fallback. |
| F-065 | M | Automatic next episode | Respect active profile and user preference; use admitted media only. |
| F-066 | H | Skip opening and ending credits | Use reliable markers or user control; no unsupported claims. |
| F-067 | H | Still-watching prompt | Configurable prompt; preserve resume state. |
| F-068 | H | Episode and chapter navigation | Correct position and episode identity. |

### Subtitles

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-069 | M | Automatic Turkish subtitle selection | Select available matching tracks and support manual override. |
| F-070 | M | SRT, ASS, SSA, VTT, PGS and TTML | Validate representative text and bitmap formats. |
| F-071 | M | Embedded and external subtitles | Supported file/track handling with native rendering. |
| F-072 | M | Subtitle size, color, outline and position | Readable TV and phone styling. |
| F-073 | M | Manual subtitle delay | Per-video reversible adjustment. |
| F-074 | H | Automatic subtitle synchronization [explicitly selected] | Estimate delay and drift; confidence threshold, preview and manual rollback. |
| F-075 | O | Dual-language subtitles | Retained optional idea from baseline; not selected for delivery. |
| F-076 | M | Turkish characters and encoding repair | Test dotted/dotless I, cedilla, breve, umlauts and legacy encodings. |

### Offline and security

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-077 | H | Offline playback of authorized content | No silent network fallback; validate complete playable local media. |
| F-078 | H | Download queue and storage management | Only permitted downloads; cancellation, free-space checks and cleanup. |
| F-079 | H | Local data backup | Versioned backup and tested restore. |
| F-080 | M | Ad-free application | No advertising SDK or in-app advertising. |
| F-081 | M | No mandatory cloud account | Local setup and core playback without cloud registration. |
| F-082 | M | No WebView, iframe or hidden browser | Native-only path; build/dependency/runtime audit. |
| F-083 | M | Remove unnecessary permissions | Least privilege; microphone requested only for voice feature. |
| F-084 | M | Secure sensitive-data storage | Protect credentials and pairing secrets; redact diagnostic output. |
| F-085 | H | Local performance and error diagnostics | Real first-frame evidence, dropped frames, buffering and sanitized logs. |
| F-086 | H | Secure application updates | Verify provenance, signer continuity and rollback protection; no arbitrary executable updates. |

### New selected features

| ID | Priority | Feature | Acceptance intent |
| --- | --- | --- | --- |
| F-087 | H | Phone as TV remote [deferred by A02] | Authenticated LAN pairing; navigation, playback, volume where OS permits; revoke paired controllers. |
| F-088 | H | Jellyfin [owner amendment: only personal server for current scope] | Use documented authorized Jellyfin APIs. Prefer direct play; verify original audio preservation in compatible direct-stream/remux paths. Identify transcoded audio explicitly; never count it as passthrough of the original bitstream. Plex and Emby deferred. |
| F-089 | H | AI personalized recommendations [explicitly selected] | Profile-local inputs, explainable ranking, cold-start fallback; no cross-profile sharing or mandatory paid/cloud service. |
| F-090 | H | Automatic Turkish subtitle translation [explicitly selected] | Translate permitted subtitle text; preserve original, cue timings and styling when possible; user review, caching and opt-out. |
| F-091 | H | Picture-in-picture (PiP) [explicitly selected] | Supported Android phone/TV OS and device only; correct lifecycle, resume and audio focus. |

## Cross-cutting design and acceptance plan (proposed)

1. Source-first evidence gate: permitted, supported native interface and eligible test media; no browser path. On each target platform collect real rendered first frame, actual selected/rendered dimensions, decoder, 120 seconds of uninterrupted playback, initial first frame target under 10 seconds and dropped frames below 1% under specified network conditions; seek and track tests. Separate source metadata from actual output, and report HDR and receiver-reported audio formats. Existing source register is authoritative; no source availability claim from this document.
2. Core playback: native Media3, capability-aware video/audio/track handling, Turkish UI, D-pad/touch, resource budgets and diagnostics. Introduce libmpv and native conversion only with demonstrated need and provenance evidence; no forced dependence on unaudited CinemaOS binaries.
3. Household state: stable profile IDs, transactional local history, favorites, per-content track preferences, device-local hardware settings, profile isolation, secure export/restore. Test at least four profiles, switching during playback, restart persistence, deletion, and lack of cross-profile data leakage.
4. Local connectivity: mutual device pairing, revocation, replay-resistant authenticated messages, no Internet-exposed listener by default, deterministic sync conflict rules and offline resynchronization. Test reconnection, conflicting updates, revoked controllers and simultaneous profile usage. No commercial cloud account required.
5. Personal libraries: validate Jellyfin authentication and supported playback on an owner's authorized server; distinguish direct play, remux and transcode, with original audio preservation verified separately. Plex and Emby are deferred. Jellyfin is separate from the original 67 candidate groups.
6. Accessibility and intelligent features: Turkish voice search with text fallback; local-first profile-specific recommendation engine; subtitle translation and synchronization with original track preservation, reversible changes and confidence/quality evaluation; PiP on OS/device combinations where supported. No claim of automatic translation accuracy before representative testing.
7. Release readiness: validate exact supported device/codec matrix, offline integrity, update signer, security permissions, profile backup and actual runtime measurements. Label unsupported features by device instead of pretending universal codec, HDR or audio capability. No hosted CI or paid services without separate authorization; use permitted local/free tests.

## Explicitly deferred choices

No technology/model vendor, exact sync wire protocol, storage engine, profile cap, release date, external API budget or universal hardware support guarantee is approved by implication. Child/age filtering and dual-language subtitle ideas remain optional; NAS/SMB/DLNA, live TV/IPTV, Chromecast, Trakt/Simkl and expanded parental controls are not newly authorized. Baseline offline media remains in scope for permitted assets. Changes to this register require owner approval, versioning and an evidence-backed acceptance update.

## AVR passthrough acceptance amendment

- Mandatory pass-through mode must send the original supported encoded track to the AVR without audio decoding, downmixing, lossy re-encoding, or stripping object metadata. PCM for originally PCM content is a separate legitimate output mode, not encoded-bitstream passthrough.
- Validate direct HDMI to compatible AVR and/or TV eARC forwarding where supported, using authorized multitrack reference media, at normal 1x speed with audio processing disabled. Record source/selected track codec, player/audio output path, Android device, TV/AVR models, HDMI topology, and AVR-reported input format. Do not require bitstream capability on hardware that does not expose it; mark unsupported combinations explicitly. A target AVR setup must pass the applicable mandatory tests before claiming premium-audio acceptance.
- Keep original audio tracks when using Jellyfin; check whether the server is direct-playing, remuxing without changing audio, or transcoding audio. Video transcoding alone is not proof of audio transcoding; confirm the actual audio path.
- If passthrough is impossible, disclose the reason and label any user-selected fallback. No silent quality downgrade presented as Atmos/DTS:X success. Night mode, dialogue enhancement and playback speed changes can require PCM; they must not silently alter an active original-bitstream mode.
- No AVR model or exact physical wiring was supplied. Device-specific compatibility, server settings and receiver output are unverified. No new implementation or source admission; 91 IDs retained.

## Status

Requirements documented only. No application code, APK, dependency adoption, source admission, local or physical-device test, network pairing, AI model execution or media request in this change. 0/67 original candidate native 4K providers independently verified.
