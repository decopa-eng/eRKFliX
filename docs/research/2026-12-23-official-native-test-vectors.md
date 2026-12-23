# Official native test vectors and execution readiness — 2026-12-23

Research only; VID-POL-001, zero WebView, premium audio and research-before-application-coding remain unchanged. The original 38 source candidates are tracked separately.

## New concrete reference inputs

Direct GitHub file reads:

| Publisher/repository | File / ref | Git blob SHA | Verified documentary finding |
| --- | --- | --- | --- |
| androidx/media | demos/main/src/main/assets/media.exolist.json at 1.11.2 | 1913a74cdb4e955b380c806ed0df6bd742e109bc | Official demo inventory contains a clear H.264 4K sample in its 60fps DASH group. |
| Axinom/public-test-vectors | TestVectors-v7-v8.md, default branch at retrieval | 3eda4a60796f05f7e604f66b2df2073fc3b2cebc | v7-Clear documented as unencrypted; H.264 and H.265 Main 10 variants up to 2160p, three HE-AACv2 stereo tracks, WebVTT and IMSC text. |
| videojs/http-streaming | scripts/sources.json, main | 0fcd7ac8f9008140918cd5575a4ceb96334f7340 | Independently lists Axinom's clear single- and multi-period DASH HEVC 4K examples; inventory only. |

Public test URLs (no keys or tokens required for these clear variants):

- Google: https://storage.googleapis.com/exoplayer-test-media-1/60fps/bbb-clear-2160/manifest.mpd
- Axinom: https://media.axprod.net/TestVectors/v7-Clear/Manifest.mpd
- Axinom multi-period: https://media.axprod.net/TestVectors/v7-Clear/Manifest_MultiPeriod.mpd

The Google sample is the first proposed full-UHD/HFR reference. Axinom tests adaptive AVC/HEVC selection and language/text changes. HEVC Main 10 is not itself evidence of HDR; the Axinom documented stereo audio is not Atmos. Use the separate official Apple advanced HDR/Atmos fixture only after its actual manifest and output have been verified. No commercial source integration or access-control bypass is involved in these references.

## Actual environment check

Executed shell checks: java, ffmpeg, ffprobe and curl are on PATH. adb, gradle and sdkmanager are not on PATH. ANDROID_HOME and ANDROID_SDK_ROOT produced no values; /dev/kvm and the four queried conventional SDK paths were absent. This is a check of this execution environment, not the owner's Windows PC or an exhaustive filesystem search.

Local curl HEAD attempts to storage.googleapis.com (Shaka Angel One sample manifest) and raw.githubusercontent.com (Media3 README) both failed with exit code 6, hostname resolution failure. Web retrieval of the Google 4K and Axinom clear manifests returned inaccessible-page errors. Neither manifest nor media bytes were obtained. The Apple advanced fixture landing page was retrievable but contained no usable media details in the returned text. No Android runtime test, binary decoding, live direct media API response or candidate playback occurred.

## Next evidence-producing action

Use the official Media3 demo at a pinned version on an available Android phone and TV. Start with the Google clear sample, then Axinom's clear multitrack example. The official Android demo documentation describes loading sample JSON and launching direct media URI playback without application implementation. Record first frame, exact selected/rendered resolution, decoder, 120-second interval where asset duration permits, audio/text selection, and display/receiver confirmation where applicable. Capture logs locally and redact secrets. Do not count the reference runs as evidence for the original sites.

An Android SDK/ADB environment with network access and a suitable device is still missing here. No cross-project runner permission or availability is assumed. Do not repeatedly rerun DNS checks or add generic research code without changed inputs.

## Disposition

Original source admission: 0/38. Native Android runs: 0. HDR/Atmos output confirmation: 0. The original-source implementation decision remains NO-GO on available evidence; research is blocked, not passed. No application code, dependencies, CI or APK introduced. This update narrows reference test selection and rechecks environment limitations; it does not resolve the source-contract gate.

References:
- https://github.com/androidx/media/blob/1.11.2/demos/main/src/main/assets/media.exolist.json
- https://github.com/Axinom/public-test-vectors/blob/main/TestVectors-v7-v8.md
- https://github.com/videojs/http-streaming/blob/main/scripts/sources.json
- https://developer.android.com/media/media3/exoplayer/demo-application
- https://developer.apple.com/streaming/examples/advanced-stream-dv-atmos.html
