# Parallel open-source research — 2026-12-23

Owner directive: investigate public open-source projects in parallel with the selected FMHY source list; retain useful components for later evaluation. Research before application implementation remains mandatory. No code copied, no dependencies adopted, no APK installed, no provider adapter implemented.

## Direct repository metadata

GitHub REST repository responses retrieved during this pass. Dates are UTC push timestamps (not release dates or evidence of quality). SPDX values are repository-level metadata, not a complete dependency license audit.

| Repository | Archived | Default branch | Reported SPDX | Last push UTC |
| --- | --- | --- | --- | --- |
| androidx/media | false | release | Apache-2.0 | 2026-12-23T17:51:15Z |
| moneytoo/Player | false | master | Unlicense | 2026-12-22T17:21:11Z |
| videolan/vlc-android | false | master | GPL-2.0 | 2026-12-18T08:42:26Z |
| nova-video-player/aos-AVP | false | nova | Apache-2.0 | 2026-12-20T14:38:45Z |
| nova-video-player/aos-avos | false | v6.6 | Apache-2.0 | 2026-12-18T19:32:39Z |
| mpv-android/mpv-android | false | master | MIT | 2026-12-06T21:53:14Z |
| jellyfin/jellyfin-androidtv | false | master | GPL-2.0 | 2026-12-23T00:29:17Z |
| jellyfin/jellyfin-android | false | master | GPL-2.0 | 2026-12-23T00:29:16Z |
| jellyfin/jellyfin-sdk-kotlin | false | master | LGPL-3.0 | 2026-12-22T10:56:11Z |
| xbmc/xbmc | false | master | GPL-2.0 | 2026-12-23T15:32:00Z |
| Chocobozzz/PeerTube | false | develop | AGPL-3.0 | 2026-12-22T12:35:44Z |
| sschueller/peertube-android | true | develop | AGPL-3.0 | 2024-08-01T23:53:07Z |

## Just Player: direct code inspection

Repository: https://github.com/moneytoo/Player

Inspected these files on master, recording immutable Git blob identifiers:

- README.md: a0f54beb6121b6d598cf740c3ed3e8cd5bcb74ef. Describes FFmpeg audio extension, supported-device HDR10+/Dolby Vision, tunneling and external subtitles.
- app/src/main/AndroidManifest.xml: 135086899b6a807e48636fca9bd49eb2ec046470. LEANBACK_LAUNCHER and VIEW/video intent filters establish TV launcher and media intent integration.
- app/src/main/java/com/brouken/player/PlayerActivity.java: 4c446aa7cdf7eeb2c772e832d9ee3db776a7779f. Observed ExoPlayer.Builder, DefaultRenderersFactory, preferred audio languages, preferred text language, tunneling option, setSubtitleConfigurations and player.setMediaItem.

This confirms implementation patterns, not whole-application absence of WebView, target-device compatibility, passthrough/Atmos preservation or actual 2160p performance. No code was copied or compiled. Prefer official Media3 dependencies; evaluate the smallest relevant patterns later. Tunneling is optional and device-dependent. FFmpeg audio decoding is not proof of object-audio passthrough. App-level Unlicense does not override Media3/FFmpeg or other dependency terms.

## Reuse assessment

| Project | Useful component | Proposed decision (not adoption) |
| --- | --- | --- |
| AndroidX Media3 | Native HLS/DASH/progressive playback, track selection and telemetry | Primary engine candidate |
| Just Player | Phone/TV player implementation, external subtitles, language preferences and optional tunneling | First implementation reference after gate |
| Jellyfin Android TV | Remote navigation, direct play/device capability negotiation | Reference, not whole-app fork |
| Jellyfin Kotlin SDK | Documented typed client API | Optional personal-server source |
| Jellyfin Android phone | Integrates official web client according to README | Do not use as full-app architecture under zero-WebView requirement |
| VLC Android / libVLC | HDR and HD audio passthrough fallback | Compare only if Media3 fails measured requirements |
| Nova AVP / AVOS | Media library, MediaCodec/FFmpeg integration, route-specific audio handling | Reference; avoid adding entire second engine prematurely |
| Kodi | Audio output negotiation, passthrough, fallback and TV design | Reference, full fork too heavy |
| mpv-android | Native renderer and network playback | Conditional alternative; upstream says app is not an importable AAR |
| PeerTube | Documented media REST API | Separate direct-source candidate for eligible open/user-owned videos |
| Thorium | Old PeerTube Android client | Archived; not a primary implementation baseline |

## Source contracts independent of the original 38

PeerTube official REST documentation describes video details, HLS playlists and direct video files. This is a documented direct media contract, not merely an iframe interface. It can be evaluated for appropriately licensed or user-owned videos on existing instances without requiring eRKFliX to run its own server. Availability, resolution, HDR/audio metadata, instance restrictions and actual native playback must be tested per asset. It does not establish a substitute commercial movie catalog.

Jellyfin official Kotlin SDK and generated API documentation expose playback information and direct-play capability negotiation for a user-controlled media server. Strong reference for preserving original media tracks when supported. An existing personal server is optional, not a mandatory new backend. This is not a source of a commercial streaming catalog.

Other forge discovery: JTube TV (https://git.jeena.net/jeena/jtube-tv) publicly describes a D-pad-first PeerTube client and Retrofit DTO architecture; documentation-level candidate only, source not audited. BufferedTV (https://code.squarecows.com/ric/peertube-android) describes a single APK for phones and TVs; documentation-level candidate only. F-Droid lists official PeerTube and P2Play mobile clients; app existence is not playback evidence. These are future reference candidates, not dependencies.

## Premium playback risks

Nova FAQ distinguishes Android-reported audio capability from receiver actual support, and warns about forcing unsupported formats. Kodi documentation distinguishes decoded multichannel PCM from bitstream output. Jellyfin Android TV issue reports #5316 and #5557 identify device-specific direct-play capability and E-AC-3 track-switch issues; these are reported regressions, not reproduced here. Add them to the later device regression checklist. Never infer Atmos from base codec or Dolby Vision from file title.

## References

- https://github.com/androidx/media
- https://github.com/moneytoo/Player
- https://github.com/videolan/vlc-android
- https://github.com/nova-video-player/aos-AVP
- https://github.com/nova-video-player/aos-avos
- https://github.com/nova-video-player/aos-AVP/blob/nova/faq/faq.md
- https://github.com/mpv-android/mpv-android
- https://github.com/jellyfin/jellyfin-androidtv
- https://github.com/jellyfin/jellyfin-android
- https://github.com/jellyfin/jellyfin-androidtv/issues/5316
- https://github.com/jellyfin/jellyfin-androidtv/issues/5557
- https://kotlin-sdk.jellyfin.org/
- https://typescript-sdk.jellyfin.org/interfaces/generated-client.MediaInfoApiGetPostedPlaybackInfoRequest.html
- https://kodi.wiki/view/Settings/System/Audio
- https://github.com/Chocobozzz/PeerTube
- https://docs.joinpeertube.org/api-rest-reference/api/models/videodetails.html
- https://docs.joinpeertube.org/api-rest-reference/api/static-video-files.html
- https://git.jeena.net/jeena/jtube-tv
- https://code.squarecows.com/ric/peertube-android
- https://f-droid.org/en/packages/org.framasoft.peertube/
- https://f-droid.org/en/packages/org.libre.agosto.p2play/

## Gate status

Two additional source-platform contracts documented (PeerTube, Jellyfin), separately from the 38 selected sites. Neither was played on Android in this pass. Original FMHY direct native 2160p count remains 0/38; candidate Atmos/HDR and Android device playback remain zero. No stream extraction or access-control bypass tested. No evidence that the open-source players supply the original sites' content. Research gate remains OPEN/BLOCKED. No application coding or dependency installation. Preserve all licensing notices and evaluate transitive terms before any future reuse in the public repository.
