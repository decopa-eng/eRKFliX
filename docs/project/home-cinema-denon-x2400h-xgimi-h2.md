# Home-cinema capability profile — Denon AVR-X2400H / XGIMI H2

Owner-specific reference profile. It is diagnostic guidance only: no remote control, HDMI switching, wake, power, volume, input selection, network permissions, automatic format negotiation, or forced display mode.

## Verified manufacturer / reference facts

- Denon identifies the AVR-X2400H as a 7.2-channel AVR and lists Dolby TrueHD / Atmos and DTS-HD Master Audio / DTS:X support. Official product archive: https://www.denon.com/en-us/product/archive-av-receivers/avr-x2400h/AVRX2400H.html
- Denon lists 4K/60 Hz pass-through and 4K scaling up to 4K 30/25/24 Hz; it lists ARC support but Enhanced ARC (eARC) as No. The HDMI return path must not be described as a lossless TrueHD/DTS-HD eARC path. The official user manual details the Standard/Enhanced format matrix: https://manuals.denon.com/AVRx2400h/NA/EN/DRDZSYzvebvotm.php
- Denon manual says Network Control can be Off In Standby or Always On; Always On increases standby power. This project does not enable or alter it. Manual: https://manuals.denon.com/AVRX2400H/EU/EN/HJWMSYmehwmguq.php
- XGIMI's H2 support page explicitly documents HDR10 decoding and says an external speaker can connect by HDMI ARC, SPDIF, Bluetooth or 3.5 mm. HDR decoding does not prove HDR output negotiation or an actual HDR picture. Official support: https://global.xgimi.com/pages/h2-support
- ProjectorCentral identifies H2 native resolution as 1920×1080 and discontinued status. XGIMI support documents HDMI ARC output and HDR10 decoding; these do not prove lossless ARC audio or HDR output negotiation. This is a third-party reference, not a live HDMI measurement: https://www.projectorcentral.com/xgimi-h2.htm

## Playback recommendations

Preferred external-source topology: external Android TV player → Denon AVR-X2400H HDMI input → Denon main HDMI monitor output → XGIMI H2 HDMI input. The receiver receives the original audio bitstream before the projector's return-audio constraints enter the path. The AVR supports 4K/60 pass-through, but the H2 remains a native 1920 × 1080 display. Start at 1080p SDR. Evaluate 23.976/24/50/60 Hz cadence separately if the source and sink both report the mode; then evaluate UHD-to-Full-HD downscaling and HDR10 separately. Do not force 4K, Dolby Vision, HLG or HDR10 merely because a source or model advertises it. The AVR manual says Standard is the default 4K/60 4:2:0 8-bit mode; Enhanced is for higher-bandwidth 4K formats only if source, AVR, display and cable all match. Because H2 is native Full HD, start with 1080p output and leave the AVR at Standard unless a verified 4K display replaces it. Denon warns that Enhanced can cause no picture with an incompatible source or cable; return to Standard if the image fails.

For an external player connected to the receiver, Denon documents HDMI Audio Out = AVR for receiver-speaker playback. The TV mode routes audio to the display and outputs 2-channel audio from HDMI OUT; HDMI Control can give priority to the TV audio setting. See https://manuals.denon.com/AVRX2400H/EU/EN/GFNFSYkabkahie.php. The eRKVision audio diagnostic reports Android's selected track, enumerated HDMI/ARC/eARC output devices, advertised encodings, and Android API 33+ direct-playback capability query. These are not proof of the active audio wire format. Confirm the Denon's actual input signal on its own Information screen. Preserve the source bitstream; do not infer Atmos from generic E-AC-3, nor DTS:X from generic DTS-HD.

The video diagnostic reports selected source track, Media3-reported size, Android View display mode and Android-reported HDR capabilities. It does not measure the projector panel, HDMI timing, HDR luminance, colour volume, or actual sink identity.

## Device compatibility

Existing TV app minSdk is 28; phone app minSdk is 29. Some public H2 literature reports Android 6 / API 23 for original GMUI, but current installed firmware/API on this unit is unknown. Do not lower app minSdk globally. The safe route is an external Android TV source via HDMI unless the H2's actual OS/SDK/ABI is independently confirmed compatible.

## Not done / acceptance gate

No hardware read of the Denon input format, firmware, HDMI EDID, H2 actual Android API, HDMI display mode, HDR rendering or frame cadence is claimed. Physical two-device acceptance remains. This profile does not resume deferred phone-as-TV-remote or online catalog work.
