# User-initiated household pairing and duplex synchronization

## Verified integrated milestone

The current fully verified executable candidate is `bc99c40a1905a2d4c1ec1ea8d45c2ecf958d9167`. It includes a deterministic canonical-UUID peer role helper and exposes the derived role through `HouseholdPairingControls.automaticRole()` from the active encrypted pairing identity. The helper and accessor only provide a stable initiator/acceptor decision; they do not start discovery or unattended sync. Current branch head `bfb8c7116abca6861977f2a1dfa82cd413f64a2e` adds documentation only on top of that tested code; comparison confirms no executable source changed.

Authenticated, nonce-bound duplex exchanges carry at most one durable update in each direction per TCP connection. A user starts Sync now on the initiator and Accept one sync connection on the responder. The application controller drains up to 32 authenticated duplex rounds and stops on authenticated empty/empty or bounded timeout. Encrypted durable outbox, ordered sequence, replay checks, exact retry and authenticated ACKs remain authoritative. Android Keystore protects pairing secrets; session keys are cleared after operations.

Phone-only live invitation QR scanning is integrated into the shared pairing UI. The phone owns camera permission/Camera2. TV renders invitation QR and does not request camera access. Manual invitation entry remains available; the decoded candidate must be reviewed/confirmed before pairing; camera lifecycle ends on pause/stop.

A content-free local change generation signal now advances only after successful profile-store writes, and publishes after releasing the store mutex. It is a future foreground coordinator hook, not automatic synchronization itself. Its successful JVM acceptance is included in the final domain CI.

## Exact CI evidence for the current executable candidate

- Domain contract run `51621289559`, SHA `bc99c40a1905a2d4c1ec1ea8d45c2ecf958d9167`: **SUCCESS**, including seven authenticated duplex/application cases and deterministic automatic-role election.
- Android 35 actual pairing controller / Keystore run `51621289526`, same SHA: **SUCCESS**. The controller API exposes the role derived from the active pair.
- Android 35 actual pairing controller / Keystore run `51604172299`, same SHA: **SUCCESS**.
- Full integrated phone/TV preview run `51621289589`, same SHA: **SUCCESS**. Phone and TV branded debug APKs assembled; all configured JVM suites and TV D-pad tests passed; Android 35 emulator completed `actualReusableEngineProducesSeparateTrackWithHostParity` with instrumentation status 0; package ID/app label and pinned model hashes were verified; APKs and SHA256 manifest uploaded. Phone and TV branded debug APKs assembled; all configured JVM suites passed; TV D-pad tests passed; local subtitle engine Android 35 instrumentation passed; package ID and app label verified; model hashes pinned; APKs and manifest uploaded.
- Artifact `17782499276`, name `erkvision-duplex-integrated-preview`, size 582,923,382 bytes, SHA-256 `f1f7c2c8f3c74fc38289560522d095400e58ce339848e0b75736dffb87332291`, expires 27 December 2026 16:20 UTC.
- [Successful full preview workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51621289589) · [APK artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51621289589/artifacts/17782499276).
- Documentation-only current branch head `bfb8c7116abca6861977f2a1dfa82cd413f64a2e`: domain run `51605310751` and Android controller run `51605310776` both **SUCCESS**.

Earlier successful previews include `d72342bb60ca` (run `51595177334`) and `bb92f28925` (run `51602221965`). Failed historical runs remain in Actions history and are not counted as passing.

## Premium eRKVISION theme — executable CI acceptance

The latest premium theme executable revision is `a1f76f36b2a6046870bfd928fe44cea2dd848fd8`. Full integrated preview run `51637695992`: SUCCESS. Phone and TV branded debug APKs assembled; all configured JVM suites and TV D-pad tests passed; Android 35 actual subtitle engine instrumentation passed with status 0; package identity/app label and model hashes verified. Artifact `17790760574` (`erkvision-duplex-integrated-preview`, 582,929,819 bytes), SHA-256 `314c6f4c40569a41955ff1df6948b9106539379d00fba2eb1089df73927eb91d`, expires 27 December 2026 18:01 UTC. [Workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51637695992) · [APK artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51637695992/artifacts/17790760574).

Physical OLED and Android TV visual review, font scaling/clipping and actual device focus/contrast acceptance remain outstanding. The CI result proves build/test acceptance, not physical visual sign-off.

## Denon AVR-X2400H / XGIMI H2 diagnostic profile

A separate Turkish/English profile is integrated in the playback diagnostics. It documents the Denon 7.2-channel capabilities, listed TrueHD/Atmos and DTS-HD/DTS:X formats, 4K/60 pass-through, ARC (not eARC), HDMI Audio Out AVR vs TV behavior, and Standard vs Enhanced 4K Signal Format. It distinguishes the H2 native Full HD 1920×1080 resolution from the AVR's 4K pass-through, and states that HDR10 decoding is not proof of HDMI HDR output or measured HDR rendering. The UI reads no receiver/projector controls and changes no power, volume, input, HDMI or network settings. Start with 1080p SDR and verify actual Denon input format on its Information screen. Actual HDMI/HDR acceptance requires the physical devices.

## Latest full branded preview and actual phone screenshot — 24 December 2026

Integrated preview run `51648622426` on workflow revision `4f8854ae906e38be4db1550aeb73d528382e4357`: SUCCESS. Domain run `51648622467` and Android 35 controller/Keystore run `51648622409`: SUCCESS. Phone and TV APKs, module tests, TV D-pad and actual subtitle/SRT instrumentation passed. Phone APK was launched in Android 35 emulator at 1080×1920 and `phone-launch.png` was captured and validated (130,319 bytes; 213 sampled colors; RGB variance 2,077.5); the screenshot is included in artifact `17794506747`. Archive SHA-256 `f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196`. [Workflow](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426) · [APK and screenshot artifact](https://github.com/decopa-eng/eRKVision/actions/runs/51648622426/artifacts/17794506747).

## F-043 remaining work — not falsely marked complete

F-043 is still **partial**. The verified feature is user-initiated foreground duplex synchronization with bounded authenticated sessions. The process-local content-free write-generation signal is in place. Missing: NSD/mDNS service discovery, dynamic ephemeral endpoint lifecycle, explicit API 37 ACCESS_LOCAL_NETWORK opt-in on both phone and TV for advertisement/listening, service-picker and previously-approved-service refresh, role helper wired into the real coordinator, foreground mutation/resume trigger coordinator, and lifecycle teardown/revocation under real network changes. The design and security test plan are in `docs/project/household-automatic-sync-foreground-discovery.md`. Automatic sync remains disabled/not implemented; no always-on listener, public network service, cloud relay or WAN traversal has been introduced.

Physical phone-TV same-LAN synchronization, QR scan from a physical screen, real local media permission behavior, Denon input-format readout, HDMI mode and XGIMI projected HDR image remain physical acceptance gates. Hosted runners cannot prove them.

F-087 phone-as-TV-remote and the independent online catalog remain explicitly deferred under owner instruction. Do not reactivate those work packages.


## Exact 1080p phone render smoke result

Run `51648622426` on source `4f8854ae906e38be4db1550aeb73d528382e4357`: SUCCESS. The workflow installs and launches the built phone debug APK on Android 35, sets 1080×2400 at 420 dpi, captures `screenshots/phone-launch.png`, and verifies PNG integrity and pixel diversity using the Python standard library. The preview artifact also contains phone/TV debug APKs and checksum manifest. Artifact `17794506747`; size 583,047,678 bytes; SHA-256 `f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196`; expires 27 December 2026 19:12 UTC. This is emulator smoke evidence only; physical display visual acceptance and all-screen review remain outstanding.


## Current final premium build acceptance — 24 December 2026

The latest full phone/TV preview is run 51648622426 on workflow revision 4f8854ae906e38be4db1550aeb73d528382e4357: SUCCESS. Domain 51648622467 and Android 35 Keystore/controller 51648622409: SUCCESS. APKs, player/profile/audio tests, TV D-pad, Android 35 subtitle/SRT instrumentation and a real 1080×1920 phone screenshot all passed. Screenshot: 130,319 bytes, 213 sampled colors, RGB variance 2,077.5. Artifact 17794506747, SHA-256 f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196. Workflow: https://github.com/decopa-eng/eRKVision/actions/runs/51648622426 ; artifact: https://github.com/decopa-eng/eRKVision/actions/runs/51648622426/artifacts/17794506747.
