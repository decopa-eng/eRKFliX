# User-initiated household pairing and duplex synchronization

## Accepted implementation

Authenticated, nonce-bound duplex exchanges carry at most one durable update in each direction per TCP connection. A user presses Sync now on the initiator and Accept one sync connection on the responder. The application controller drains up to 32 authenticated rounds and stops after an authenticated empty/empty round or bounded timeout. Durable encrypted outbox, sequence, replay checks, exact retries and authenticated ACKs remain authoritative. The Android adapter retains session keys and clears them on close.

Phone-only live invitation QR scan is integrated with the shared pairing UI. The phone owns camera permission/Camera2; TV only renders the invitation and does not request camera access. Manual invitation entry stays available. The invitation is reviewed/confirmed before pairing. Camera access ends on lifecycle pause/stop.

## Exact passing evidence

- Domain contract: run 51595177370, commit d72342bb60ca: SUCCESS. Merge, ordered peer acceptance, envelope/TCP, journal restart/revocation, profile store, delivery, TCP, enrollment transcript/role flows, and duplex migrated-adapter cases passed.
- Android 35 controller/Keystore: run 51595177531, commit d72342bb60ca: SUCCESS. Includes hardware-backed Android Keystore, enrollment, migrated adapter, encrypted TCP delivery, revocation and two-peer bidirectional progress convergence.
- Full phone/TV integrated preview: run 51595177334, commit d72342bb60ca: SUCCESS. Both branded debug APKs assembled; required JVM tests and TV D-pad tests passed; Android 35 emulator ran actual reusable subtitle engine instrumentation actualReusableEngineProducesSeparateTrackWithHostParity; package identity/app label and pinned model hashes were verified; APKs and SHA256 manifest uploaded.
- Artifact: 17773342346, erkvision-duplex-integrated-preview, 582,892,699 bytes, SHA-256 55944fcf7301a21802d8af1921fd65cd7edfaa547492b7cd1ae840b63794a282, expiry 27 December 2026 13:55 UTC. Workflow: https://github.com/decopa-eng/eRKVision/actions/runs/51595177334 ; artifact: https://github.com/decopa-eng/eRKVision/actions/runs/51595177334#artifacts.
- Current branch head ec8ac9f658f8214fc53c9c09cb6a7e4ad9b599f2 contains documentation updates on top of verified code commit d72342bb60ca; it does not change executable source. Latest documentation-only workflow runs 51597719615 (domain) and 51597719869 (Android controller) both SUCCESS.

## F-043 remaining work

F-043 remains partial: no NSD/mDNS service discovery, persisted/renewed peer endpoint lifecycle, automatic sync trigger on profile mutation or app resume, or unattended background scheduling. These must be explicit opt-in, foreground/LAN-only, lifecycle bounded and revocable; do not turn them into an always-on public listener. Existing implementation is foreground user-initiated sync. Physical phone-TV same-LAN acceptance is still outstanding.

F-087 phone-as-TV-remote and the independent online catalog remain explicitly deferred under owner instruction. Do not reactivate these work packages.

## Physical acceptance still required

Hosted runners cannot prove the actual two-device Wi-Fi exchange, scanning a physical invitation QR, local document permissions on the owner's phone, Denon AVR input-format readout, HDMI signal negotiation or the XGIMI projected HDR image. No hardware/product acceptance is claimed until those tests are executed on the actual devices.


## Local mutation notification milestone

Commit bb92f28925 added `HouseholdMigratingStore.localChangeGeneration`, a content-free StateFlow that advances after a successful profile-store update. The six-test domain contract run 51602543639 (commit 31c5156b62) passed, including the new committed-write signal test. Commit 1fdbbcece884 moved signal publication after releasing the storage mutex; domain run 51604172403 passed. The Android controller run 51604172299 and full preview run 51604172388 were in progress at the latest inspection. The generation is not yet consumed by an NSD coordinator; F-043 remains partial.

A fully integrated debug artifact for the preceding source commit bb92f28925 is available: workflow run 51602221965, artifact 17776260281, size 582,896,110 bytes, SHA-256 8cc6f7f6fa496b753803c16f3f1a69bd1ab53a077751a0f8e22397029030e5c4, expires 27 December 2026 14:26 UTC. It includes the Denon HDMI Audio Out and 4K Signal Format panel text plus the initial local-change generation implementation. The later 1fdbbcece884 mutex-release refinement still awaits its exact full preview.
