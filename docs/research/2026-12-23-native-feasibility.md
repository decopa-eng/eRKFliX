# Native playback feasibility — 2026-12-23

This record supplements VID-POL-001 and the initial README research baseline. It does not establish provider access rights or provider playback success.

## Fresh public-documentation checks

| Subject | Finding | Evidence level |
| --- | --- | --- |
| P-Stream provider library | Documentation defines a native player target, including MKV capability. This establishes an architectural option, not successful playback from any specific site. | Documentation |
| RiveStream | Public integration examples remain embed-oriented. A separate Android TV client documents WebView use, which does not meet VID-POL-001. | Documentation |
| Nexa | Current app-page response did not provide independently verifiable playback-engine or native API evidence. Retain the earlier first-party app claim as unverified for eRKFliX. | Inconclusive |
| Media3 | Official release notes identify 1.11.2 as stable, dated 2026-12-21. | Official release record |
| Shaka | Public sample catalog identifies Sintel 4K; proposed DASH reference asset. | Documented test fixture, not retrieved in this run |
| Apple | Official HLS example catalog includes HEVC, HDR and multiple audio formats. | Documented test fixtures, not retrieved in this run |

References checked:
- https://thingfoil.github.io/providers/essentials/targets/
- https://watch.rivestream.app/embed/docs
- https://github.com/emejulucodes/RiveStream-androidTV-App/blob/main/README.md
- https://nexa.mov/apps
- https://developer.android.com/jetpack/androidx/releases/media3
- https://developer.android.com/media/media3/exoplayer/demo-application
- https://developer.android.com/media/media3/exoplayer/dash
- https://github.com/shaka-project/shaka-player-embedded/blob/main/sample_xcode_project/sample_xcode_project/assets.plist
- https://developer.apple.com/streaming/examples/

## Executed local reference test

Environment: FFmpeg 7.1.5-0+deb13u1. Generated synthetic 3840x2160, 24 fps, three-second H.264/AAC media, remuxed into HLS and DASH, probed each video stream and decoded each to the null output.

| Format | Probed dimensions | Decoded video frames | Result |
| --- | --- | --- | --- |
| Progressive MP4 | 3840x2160 | 72 | PASS |
| HLS VOD | 3840x2160 | 72 | PASS |
| MPEG-DASH | 3840x2160 | 72 | PASS |

Reproduction commands (run in a fresh temporary directory with FFmpeg and FFprobe installed):
```sh
set -eu
ffmpeg -hide_banner -loglevel error -f lavfi -i 'testsrc2=size=3840x2160:rate=24' -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 3 -c:v libx264 -threads 4 -preset ultrafast -crf 28 -g 24 -pix_fmt yuv420p -c:a aac -b:a 96k -movflags +faststart sample.mp4
ffmpeg -hide_banner -loglevel error -i sample.mp4 -c copy -hls_time 1 -hls_playlist_type vod sample.m3u8
ffmpeg -hide_banner -loglevel error -i sample.mp4 -c copy -seg_duration 1 -f dash sample.mpd
for f in sample.mp4 sample.m3u8 sample.mpd; do
  ffprobe -v error -select_streams v:0 -show_entries stream=codec_name,width,height,r_frame_rate -of json "$f"
  ffmpeg -hide_banner -loglevel error -threads 4 -i "$f" -map 0:v:0 -f null - -progress pipe:1 -nostats
done
```

These tests demonstrate local format parsing and video decoding, not rendered Android frames, hardware decoding, network throughput, 120-second stability, audio selection or provider compatibility. The three formats carry the same encoded source. No test fixture binaries are committed.

## Blockers and next gate

- A request to the documented Shaka test asset (https://storage.googleapis.com/shaka-demo-assets/sintel-mp4-only/dash.mpd) failed with curl exit 6, DNS resolution failure. This does not indicate the asset is offline.
- adb, gradle and sdkmanager were not found on PATH; /dev/kvm was not found. Android runtime tests were not performed.
- Independently verified FMHY candidate native 2160p playback remains 0; physical Android tests remain 0.
- Next: run official Media3 demo on an available Android device against authorized 4K reference fixtures; record selected format, actual video size, rendered first frame, decoder, buffering and 120 seconds playback. Investigate documented direct media interfaces independently, without bypassing access controls.
- No application implementation, APK, hosted CI or external server is introduced here.
