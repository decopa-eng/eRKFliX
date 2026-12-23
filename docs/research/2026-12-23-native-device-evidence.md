# Native device evidence and premium video — 2026-12-23

VID-POL-001 remains in force. No additional provider is admitted. No app, APK or device test is claimed here.

## Premium video targets

Support 3840x2160, SDR, HDR10, HDR10+, Dolby Vision and HLG when the media, extractor, codec profile, decoder, output route and display are compatible. HEVC Main 10, AV1 and VP9 Profile 2 are targets, not unconditional device guarantees. Prefer a compatible fallback without falsely labeling it HDR. Detect display HDR capabilities and decoder profile support independently. Prefer SurfaceView for HDR playback. Keep source transfer characteristics, input format, rendered video size, display mode and actual HDR output separate. Target refresh-rate matching when the device permits it; do not force unsupported modes.

## Evidence method

Official Media3 1.11.2 release notes checked (2026-12-21). The tagged EventLogger.java source was read through GitHub: videoSize emits width/height, renderedFirstFrame emits the first frame event, videoInputFormat and audioInputFormat describe inputs, decoder initialization and droppedFrames report their respective events, and playerFailed reports playback failure. Track inventory is not proof of rendered resolution.

The new standard-library Python utility tools/native-probe/summarize_media3.py summarizes one isolated EventLogger session. It does not claim log authenticity, a fully rendered 120-second interval, hardware decoding, drop ratio, physical HDR, Atmos, AVR input or provider authorization. Its first-frame event time is relative to logger creation, not measured startup latency. The exact 3840x2160 heuristic expects size before first frame and may miss valid sessions; a positive observation still needs human/device evidence. Mixed sessions with decreasing event time are flagged, but this cannot detect every mixed-session case. Keep raw logs private; the summary omits URIs and only retains selected token fields, but inspect it before sharing. Unknowns remain unknown.

Executed local tests with Python 3.13.5: 8 unittest cases passed on synthetic lines (4K observation, 1080p, format-only, missing frame, error/reset, seek, omitted URL token, empty log). No Android execution. Run from tools/native-probe:

    python -m unittest -v
    python summarize_media3.py path/to/session.log

## Device validation path

Use the official Media3 demo application at a pinned release on a user-controlled Android phone/TV. Play an authorized public developer fixture or personal test media. Capture a fresh single-process, single-playback log with EventLogger and ExoPlayerImpl tags only (no global log clearing necessary). For example, after selecting the target device and identifying the demo process ID:

    adb -s DEVICE_SERIAL logcat --pid=PROCESS_ID -v threadtime EventLogger:V ExoPlayerImpl:V '*:S'

Begin capture before selecting media; end after the playback test. Keep captures local. Verify actual 2160p rendering and playback duration, selected audio and subtitle tracks, seek and frame-drop ratio with the full evidence record; inspect display HDR mode and receiver's actual format separately. Use official demo track selection and no WebView. Do not infer Atmos from E-AC-3 alone or HDR output from HEVC Main 10.

## References

- https://developer.android.com/jetpack/androidx/releases/media3
- https://developer.android.com/media/media3/exoplayer/supported-formats
- https://developer.android.com/media/grow/hdr-playback
- https://developer.android.com/media/media3/exoplayer/demo-application
- https://developer.android.com/media/media3/exoplayer/debug-logging
- https://github.com/androidx/media/blob/1.11.2/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/util/EventLogger.java
- https://developer.apple.com/streaming/examples/advanced-stream-dv-atmos.html (reference fixture page, not played)
- https://developer.apple.com/streaming/hls-authoring-specification-for-apple-devices.html

## Status

Java, Python and FFmpeg are present locally. adb, gradle and sdkmanager were not found on PATH, ANDROID_HOME and ANDROID_SDK_ROOT were unset, and /dev/kvm was not found. Repository runner inventory was previously unavailable through the connector. No Android runtime is currently accessible. Native provider playback remains 0/38; physical device and immersive audio/HDR tests remain 0. No new source extraction or access-control bypass is introduced.
