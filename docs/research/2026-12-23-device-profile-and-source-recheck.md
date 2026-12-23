# Parallel research IV — device profile and source contract recheck

Date: 2026-12-23. Research only. Preserve VID-POL-001, zero WebView, real UHD, premium audio, and research-before-application-coding. No application code or dependency changes.

## Original source recheck

- RiveStream: current indexed public documentation at https://www.rivestream.app/embed/docs and https://watch.rivestream.app/embed/docs still describes embed and stream/download capabilities. An additional indexed domain was found, but no direct media response or independently authorized native contract was demonstrated. The public README of the related Rive web project describes server-side caching and web integration. Do not infer current service equivalence or a supported native contract from this. Keep DOC_PARTIAL.
- Nexa: a recent community announcement repeats claims of native desktop, Android and TV applications. No new first-party SDK, verified native media contract or device playback evidence. Exclude unrelated similarly named IPTV apps. Keep APP_CLAIM.

No change to the 38-entry evidence matrix. No extraction, media request, protected access or APK execution attempted.

## Pinned device profile inspection

Repository jellyfin/jellyfin-androidtv, master commit 234aa12866580dc664420371b4d24b825fc98e72.
Path app/src/main/java/org/jellyfin/androidtv/util/profile/deviceProfile.kt, blob b556c6339c006e2a63a6d3c91083a84a736941d8.

Direct source inspection confirms:
- Separate HEVC and HEVC Main 10 checks.
- Separate AV1 HDR10/HDR10+, HEVC Dolby Vision (including enhancement-layer check), HDR10 and HDR10+ checks.
- HDR range exclusions and explicit user overrides.
- Audio codec preferences with AUTO checking passthrough availability OR decoder availability, as well as ENABLE/DISABLE modes.
- Separate AC-3, E-AC-3, TrueHD and DTS preference evaluation.
- Direct-play profiles and separate ASS/SSA and PGS subtitle controls.

The AUTO logic is useful for determining playable inputs, but it cannot establish actual receiver bitstream output: decoding to PCM and passthrough are different paths. A preference override is not a hardware capability measurement. Do not copy code or enable unsupported combinations by default. The future minimal eRKFliX capability model should separate source codec/profile, device decoder, display support, routed audio capability, selected track, and actual output. Do not introduce server transcoding as a requirement.

Findroid tree was inspected at commit 8bb21834948056e09228d1309c7463be1e73d3b5 (recursive tree not truncated). Local player module includes playlist management, MPV player/device workarounds and a player view model. README describes direct play without transcoding and device-dependent codecs. No full implementation audit or code adoption in this pass.

## New regression evidence

GitHub REST issue metadata for androidx/media #3441:
- Title: HLS: SDR variant selected over PQ variant with the same BANDWIDTH
- Created: 2026-10-04T03:04:07Z
- Updated: 2026-10-11T23:16:58Z
- State: open at retrieval; closed_at null.

Public issue discussion describes device-specific HLS selection cases in which HDR/Dolby Vision capable equipment selects an SDR variant, including a Jellyfin audio-transcode scenario on an older Media3 version. This is an upstream report, not a reproduced failure on eRKFliX or proof that Media3 1.11.2 is affected.

Jellyfin Android TV issue #5576 reports an error when selecting PGS subtitles on DV/HDR content; not reproduced here. Official 0.20 release notes describe improved capability detection, optional overrides and ASS/SSA direct subtitle rendering via libass.

Add future physical-device regression tests:
1. HLS master with same-bandwidth SDR and PQ variants, verify actual selected rendition on HDR and SDR devices.
2. Switching audio from incompatible premium track to compatible track should not silently downgrade video HDR where an unchanged compatible video path exists.
3. Test ASS/SSA and PGS selection during Dolby Vision/HDR playback; distinguish unsupported subtitle format from video failure.
4. Report actual receiver format independently of decoder/passthrough support.
5. Re-evaluate after output route changes. Overrides must be explicit, not counted as proven hardware support.

These are proposed tests, not results. No second playback engine or subtitle renderer adopted.

## References

- https://www.rivestream.app/embed/docs
- https://watch.rivestream.app/embed/docs
- https://github.com/jellyfin/jellyfin-androidtv/blob/234aa12866580dc664420371b4d24b825fc98e72/app/src/main/java/org/jellyfin/androidtv/util/profile/deviceProfile.kt
- https://github.com/jarnedemeulemeester/findroid/tree/8bb21834948056e09228d1309c7463be1e73d3b5
- https://github.com/androidx/media/issues/3441
- https://github.com/jellyfin/jellyfin-androidtv/issues/5576
- https://jellyfin.org/posts/androidtv-v0.20.0/
- https://developer.android.com/training/tv/playback/audio-capabilities

## Gate status

Original candidate native UHD: 0/38. Actual candidate Android, HDR and Atmos tests: zero. No live direct media API response or playback obtained in this pass. Prior environment limitations were not independently retested here. Source feasibility remains OPEN/BLOCKED. Research code and application coding remain separate; no app implementation. New device-profile findings reduce future premium playback implementation risk, but do not advance original source admission. Repeating identical public-document searches without new evidence is not a meaningful next step.
