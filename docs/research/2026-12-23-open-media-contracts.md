# Parallel open-source research II — direct media contracts and client implementation

Date: 2026-12-23. Research only. VID-POL-001, native playback with zero WebView, real 4K, premium audio and research-before-application-coding remain in force. The original 38 FMHY candidates are tracked separately.

## Repository discovery (direct GitHub REST metadata)

| Repository | Archived | Branch | Reported SPDX | Last push UTC |
| --- | --- | --- | --- | --- |
| joao-name/ArchiveStream | false | main | MIT | 2026-12-07T21:53:48Z |
| jarnedemeulemeester/findroid | false | main | GPL-3.0 | 2026-12-22T19:11:13Z |
| raulshma/jellyplay | false | main | GPL-3.0 | 2026-12-21T00:25:30Z |
| Criss-paz/kinopulse-app | false | main | not reported | 2026-12-23T17:47:24Z |
| saddam0509/FamilyTV | false | main | MIT | 2026-11-25T19:32:37Z |

Metadata is not a dependency-license audit or playback evidence. No code copied or executed.

## ArchiveStream implementation evidence

Repository https://github.com/joao-name/ArchiveStream, inspected immutable commit 4d807a2fc61998b279c8d0b9f0a118d6a4f952e8. Recursive tree inspected, followed by three source files. Paths below are relative to app/src/main/java/com/archivestream/tv/.

| File | Blob SHA | Observed behavior |
| --- | --- | --- |
| data/remote/InternetArchiveService.kt | 482e2fb657c9e42345b7594a8af24e2c4c27b74f | Retrofit GET catalog search and item metadata, typed response objects |
| domain/usecase/StreamSelector.kt | e8481dd86384007689c6a0ba1ed9281bbe94fa39 | Filters files, groups variants, selects preferred quality, extracts subtitles and models unsupported formats |
| ui/screens/player/PlayerScreen.kt | e03c8f8a53b6f1e16a6ded972c0f880d08bffbaf | ExoPlayer.Builder, setMediaItem/setMediaItems, MediaItem.SubtitleConfiguration, native PlayerView |

This establishes the presence of the source-to-player architecture's relevant parts, not verified end-to-end execution, a whole-repository WebView audit, 2160p output or Atmos. The selection implementation includes metadata-based ranking and file-name grouping: these heuristics require independent validation and must not be treated as actual rendered quality or proof that arbitrary archive items are openly licensed. Prefer the minimal typed source abstraction, explicit unsupported state and separate runtime telemetry. No provider code adopted.

Other new candidates: Findroid (native Jellyfin client; metadata only in this pass); JellyPlay (README describes Kotlin/Compose, phone/TV and three engines; no code audit); FamilyTV (repository description advertises personal media and public-domain content; no code audit); KinoPulse (README describes web/Capacitor architecture, not an acceptable native app baseline). A browser-based hybrid player was also surfaced but is excluded by the zero-WebView policy. Do not add extra engines or servers without a measured need.

## Direct media contract and open-film research

- Internet Archive: official Metadata Read documentation at https://archive.org/developers/md-read.html successfully retrieved. GET returns item metadata and file records; documented partial reads and error handling exist. ArchiveStream provides separate concrete client code. A targeted retrieval of https://archive.org/metadata/ElephantsDream failed in the web tool; no live API payload or playable URL was established. Internet Archive contains mixed-rights content; only eligible items should be selected.
- Wikimedia Commons / MediaWiki TimedMediaHandler: https://www.mediawiki.org/wiki/Extension:TimedMediaHandler/API documents video metadata and format/quality derivatives, dimensions and timed text. Additional documented media interface; not a movie-catalog replacement. No live response or playback verified.
- PeerTube: https://docs.joinpeertube.org/api-rest-reference/api/models/videodetails.html and https://docs.joinpeertube.org/api-rest-reference/api/models/videostreamingplaylists.html indexed docs describe video variants up to 2160, direct files and HLS. The operation page https://docs.joinpeertube.org/api-rest-reference/api/operations/getvideos.html returned a moved-page notice on opening. This reinforces the documented contract, not a measured live result. Verify per-instance access and actual file resolution.
- Blender Studio Singularity: https://studio.blender.org/projects/singularity/ describes its first 4K HDR open film and Creative Commons Attribution availability of high-quality encodes. https://studio.blender.org/blog/singularity-premiere/ corroborates 4K HDR release. The asset page https://studio.blender.org/projects/singularity/3f2d0257a09490/?asset=8686 was indexed as 4K HDR Stereo but direct retrieval failed. No file download, HDR metadata or audio layout verification occurred. Candidate film for future lawful 4K/HDR validation, not a verified Atmos fixture.
- Blender open-film catalog: https://studio.blender.org/films/ . Candidate content collection independent of commercial film/series availability.

The previously documented Jellyfin and PeerTube platform options remain; Internet Archive and Wikimedia are additional documented interfaces (four total across the two research passes). Blender is a content/test-fixture candidate, not a fifth general media API. No claim that any of these provides the same commercial movie/series selection as the original sites.

## Gate decision

Original FMHY source validation remains 0/38. New open-platform Android playback remains zero. No live media decoding or device playback took place. The new evidence is useful for architecture and selecting future legitimate test assets, not proof of the requested original-source feasibility. Research gate remains OPEN/BLOCKED; application implementation remains deferred. No new dependencies, source adapters, APK, or CI introduced. Record future results only after actual evidence; prioritize direct eligible test media and Android device availability rather than repeated generic codec work.
