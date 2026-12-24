# User-initiated household pairing and duplex synchronization

## Verified integrated milestone

The last fully previewed executable candidate is `1fdbbcece8844c1ee36e07ae0743c15b0621265b`. The newer unaccepted candidate `a49d00c30a2e118bc66c6468386a1b95f7d51ffb` adds deterministic peer role election and awaits fresh domain, Android controller and full preview results. Current branch head `bfb8c7116abca6861977f2a1dfa82cd413f64a2e` adds documentation only on top of that tested code; comparison confirms no executable source changed.

Authenticated, nonce-bound duplex exchanges carry at most one durable update in each direction per TCP connection. A user starts Sync now on the initiator and Accept one sync connection on the responder. The application controller drains up to 32 authenticated duplex rounds and stops on authenticated empty/empty or bounded timeout. Encrypted durable outbox, ordered sequence, replay checks, exact retry and authenticated ACKs remain authoritative. Android Keystore protects pairing secrets; session keys are cleared after operations.

Phone-only live invitation QR scanning is integrated into the shared pairing UI. The phone owns camera permission/Camera2. TV renders invitation QR and does not request camera access. Manual invitation entry remains available; the decoded candidate must be reviewed/confirmed before pairing; camera lifecycle ends on pause/stop.

A content-free local change generation signal now advances only after successful profile-store writes, and publishes after releasing the store mutex. It is a future foreground coordinator hook, not automatic synchronization itself. Its successful JVM acceptance is included in the final domain CI.

## Exact CI evidence for the current executable candidate

- Domain contract run `51604172403`, SHA `1fdbbcece8844c1ee36e07ae0743c15b0621265b`: **SUCCESS**.
- Android 35 actual pairing controller / Keystore run `51604172299`, same SHA: **SUCCESS**.
- Full integrated phone/TV preview run `51604172388`, same SHA: **SUCCESS**. Phone and TV branded debug APKs assembled; all configured JVM suites passed; TV D-pad tests passed; local subtitle engine Android 35 instrumentation passed; package ID and app label verified; model hashes pinned; APKs and manifest uploaded.
- Artifact `17776487909`, name `erkvision-duplex-integrated-preview`, size 582,897,093 bytes, SHA-256 `4f54337420560c378e4be9acca2ec912e53bdc4d8218733a3814f5b32be218de`, expires 27 December 2026 14:44 UTC.
- [Successful full preview workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51604172388) · [APK artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51604172388/artifacts/17776487909).
- Documentation-only current branch head `bfb8c7116abca6861977f2a1dfa82cd413f64a2e`: domain run `51605310751` and Android controller run `51605310776` both **SUCCESS**.

Earlier successful previews include `d72342bb60ca` (run `51595177334`) and `bb92f28925` (run `51602221965`). Failed historical runs remain in Actions history and are not counted as passing.

## Denon AVR-X2400H / XGIMI H2 diagnostic profile

A separate Turkish/English profile is integrated in the playback diagnostics. It documents the Denon 7.2-channel capabilities, listed TrueHD/Atmos and DTS-HD/DTS:X formats, 4K/60 pass-through, ARC (not eARC), HDMI Audio Out AVR vs TV behavior, and Standard vs Enhanced 4K Signal Format. It distinguishes the H2 native Full HD 1920×1080 resolution from the AVR's 4K pass-through, and states that HDR10 decoding is not proof of HDMI HDR output or measured HDR rendering. The UI reads no receiver/projector controls and changes no power, volume, input, HDMI or network settings. Start with 1080p SDR and verify actual Denon input format on its Information screen. Actual HDMI/HDR acceptance requires the physical devices.

## F-043 remaining work — not falsely marked complete

F-043 is still **partial**. The verified feature is user-initiated foreground duplex synchronization with bounded authenticated sessions. The process-local content-free write-generation signal is in place. Missing: NSD/mDNS service discovery, dynamic ephemeral endpoint lifecycle, explicit API 37 ACCESS_LOCAL_NETWORK opt-in on both phone and TV for advertisement/listening, service-picker and previously-approved-service refresh, role helper wired into the real coordinator, foreground mutation/resume trigger coordinator, and lifecycle teardown/revocation under real network changes. The design and security test plan are in `docs/project/household-automatic-sync-foreground-discovery.md`. Automatic sync remains disabled/not implemented; no always-on listener, public network service, cloud relay or WAN traversal has been introduced.

Physical phone-TV same-LAN synchronization, QR scan from a physical screen, real local media permission behavior, Denon input-format readout, HDMI mode and XGIMI projected HDR image remain physical acceptance gates. Hosted runners cannot prove them.

F-087 phone-as-TV-remote and the independent online catalog remain explicitly deferred under owner instruction. Do not reactivate those work packages.
