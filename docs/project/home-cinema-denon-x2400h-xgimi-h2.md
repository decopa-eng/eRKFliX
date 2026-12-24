# Household home cinema target — Denon AVR-X2400H / XGIMI H2

Owner request: 2026-12-24. A02 scope preserved. This target is a compatibility/acceptance profile, not a hard-coded Android capability override.

## Source evidence

- Denon EU HDMI manual: https://manuals.denon.com/AVRX2400H/EU/EN/GFNFSYdtphpnek.php — HDMI bitstream formats include AC-3, E-AC-3, TrueHD, Atmos, DTS, DTS-HD MA and DTS:X; HDMI 2160p and multichannel PCM are supported.
- Denon product archive: https://www.denon.com/en-ca/product/archive-av-receivers/avr-x2400h/AVRX2400H.html — ARC yes, eARC no; Dolby Vision and HLG (update). Firmware, cabling and active HDMI path are not verified.
- Denon signal format: https://manuals.denon.com/AVRX2400H/EU/EN/DRDZSYzvebvotm.php — Enhanced mode is conditional on connected devices and cable, not a universal default.
- XGIMI official H2 support: https://eu.xgimi.com/pages/h2-support — HDR10 decoding. Not evidence of actual HDMI HDR mode or native UHD.
- ProjectorCentral: https://www.projectorcentral.com/xgimi-h2.htm — native 1920x1080.
- Secondary retailer: https://www.son-video.com/article/television-videoprojection-videoprojecteurs/xgimi/h2 — original Android 6.0 GMUI and 4K input/downscaling claims. Current installed OS, HDMI input modes and app installation are not measured.

## Decisions

Preferred topology when using an external compatible Android TV player: player -> rear Denon HDMI input -> Denon monitor output -> H2. Do not assume the H2's internal Android OS is compatible with the present APK; check installed SDK/ABI first. ARC is not eARC and is not an accepted path for lossless TrueHD/DTS-HD original-bitstream acceptance. Preserve the existing native player and original audio when supported; no forced encoding, no transcode/downmix presented as original, no simulated Atmos. Do not force 4K/HDR/Dolby Vision or a display refresh rate based on model names. Preserve user choice and measured device capabilities. Native Full HD does not preclude a UHD source or high-quality downscale, but these are not native 4K projection. Test 1080p SDR and UHD-to-1080p separately; HDR10 on/off compared only when actual source, mode and projector evidence exist. No automatic AVR power, volume, input changes or new network permissions.

## Candidate

Branch development/home-cinema-display-diagnostics, based on AVR diagnostic candidate 0134bc6b13fc82294ce8c8ddad5317d572435b7a. Existing local audio selected format, advertised HDMI encoding and API 33+ direct-bitstream query retained (four JVM tests accepted in 51537813171). Added Android-reported view display mode dimensions/refresh and advertised HDR type list to local video diagnostic dialog, with EN/TR labels; listener scoped to open dialog; no playback changes. Two new JVM test definitions (invalid modes and HDR mapping). Source/test head dae665816adb9a606798cfde9879183e9be87801. Candidate not promoted. Display API reports Android's view display, not measured projector pixels, HDMI waveform, actual HDR rendering or sink identity. No APK or hardware acceptance claimed.

## Physical acceptance matrix (not run)

| Test | Required evidence |
| --- | --- |
| AC-3 / E-AC-3 | Original selected track; Android diagnostic; Denon input audio information confirms exact family |
| DD+ Atmos / TrueHD Atmos | Known authorized object-audio samples; Denon actual input format and mode; no PCM/core substitution |
| DTS / DTS-HD MA / DTS:X | Known authorized separate samples; receiver confirms exact family/extension, not an upmixer |
| PCM 5.1/7.1 | Receiver input channels and sample rate; fallback clearly identified |
| 1080p 23.976/24/50/60 | Source, Android mode, Denon input/output info and H2 actual display; cadence and A/V sync observed |
| UHD SDR and HDR10 | Source resolution/transfer, Android mode, Denon HDMI info, H2 native 1080p limit; HDR recognition and visual quality compared to SDR |
| HDMI changes | Stop/restart or reconnect; stale capability diagnostics must not be presented as actual output |

Record device firmware/SDK/ABI, topology, selected formats and actual receiver/display observations separately. Hosted runners can compile and test mapping/UI logic but cannot establish hardware results. Continue active subtitle PCM and synchronization work; deferred F-087 and independent catalog remain deferred.

## Exact build and CI follow-up

Verified development/erkvision `upstream/ephyra/buildSrc/src/main/kotlin/Versions.kt` at 0134bc6: TV/library minSdk 28 (Android 9), phone minSdk 29 (Android 10). An H2 still on the reported factory Android 6.0 (API 23) cannot install the current TV APK. Actual H2 firmware is unknown; no broad minimum-SDK downgrade undertaken. External Android TV player is the preferred compatibility route if its original OS remains installed.

Candidate CI commit cb7b539a112624705c115fff9ee5dd7e23ab081d; standard ubuntu-24.04 read-only run [51540576412](https://github.com/decopa-eng/eRKVision/actions/runs/51540576412) was queued at inspection. Requires five video and four audio test cases, no skipped/failing cases. Existing AVR promotion preview [51539684195](https://github.com/decopa-eng/eRKVision/actions/runs/51539684195) still running at inspection; subtitle PCM branch head e031f8d963fa9290355e3a1b56ae977ac2f5e14a unchanged. No existing run cancelled or test result inferred.

## Accepted candidate evidence

Run [51540828824](https://github.com/decopa-eng/eRKVision/actions/runs/51540828824), exact 440dda303a300a65cf92632c303e2c4bb458ee84, SUCCESS with five video and four audio XML cases. Candidate is eligible for active development, not physical hardware acceptance. Product preview and phone UI checks of Android-reported mode/HDR remain separate. No actual Denon/H2 firmware, signal format, HDR output or receiver-reported bitstream measured.
