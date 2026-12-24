# User-initiated household pairing and duplex synchronization

## Accepted domain and app behavior

The authenticated, nonce-bound one-connection duplex protocol allows at most one durable queued update in each direction per connection. Initiator sends first, responder sends second; each direction retains its existing durable ciphertext/ACK semantics, exact retry, ordered sequence and replay checks. Empty queue state is authenticated. Session secrets and envelope keys remain inside the application storage adapter and are cleared after the operation. No always-on listener, discovery, scheduled background work, persistent endpoint/IP, automatic re-pairing or automatic sync.

The application adapter HouseholdMigratingStore owns the ephemeral key, encrypted store and duplex protocol. The foreground pairing controller exposes “Sync now” and “Accept one sync connection”. Each pairing dialog is an explicit bounded operation. The previous single-direction and bounded batch actions remain available.

## Enrollment and QR

The phone-only live QR camera scanner is integrated with the shared household pairing dialog. Camera permission and Camera2 remain in the phone module; TV displays the invitation QR and has no camera permission. Decoder returns a candidate invitation string only; the user must review/confirm it before pairing. Manual code entry remains available when camera access is denied, unavailable or cancelled. Lifecycle stop/pause closes the camera. QR feature's earlier exact candidate c09b6cf4d3fdf8e259701422c631005c7fd063ab had a successful build/QR decoder gate; merged candidate must still pass the current unified phone/TV build.

## Test evidence

- Duplex protocol candidate 7fe85045d763ad61a643d3fa374479b2695b6ce5, run 51579313924: SUCCESS, four real authenticated bidirectional TCP exchange cases, alongside prior encryption, ordering, retry and enrollment cases.
- Application integration candidate 501b6601e57e36a309528aa87169f8cf482cb450, run 51585678075: SUCCESS, five duplex integration cases including the migrated application store test; test report confirms all five passed.
- Latest QR/duplex architecture candidate 6c59ae92efb492cc994fbb037ab5620076cbc93f, run 51586248532: domain contract SUCCESS; run 51586248496: Android 35 instrumentation/Keystore/enrollment job SUCCESS.
- Unified hardware-diagnostic and home-cinema panel candidate 4b4b1c6456f9bf17d68d6eeb23c5d7f8bec7610d, preview concurrency fix 9720612a4997e7cf7ab435f807048bac24b34cfa: latest exact phone/TV integrated preview run 51587596204 is in progress at inspection; domain run 51587596285 and real Keystore run 51587596240 are also in progress. No success inferred for in-progress workflows.
- Historical false starts remain in Actions history; they are not silently reclassified as passes. One failed test was corrected by flushing enrollment seed outboxes across separate duplex sessions; the five-case passing evidence is from run 51585678075.

## Physical acceptance still required

No hosted runner can prove the actual two-device Wi-Fi exchange, camera scan of a physical screen, local-file permissions on the owner's phone, projector image, receiver input format or HDMI link negotiation. No deployment/product acceptance is claimed until those tests are executed on the real devices. The phone-as-TV-remote work package (F-087) and independent online catalog remain deferred by owner instruction.


## F-043 automatic synchronization status

The current application milestone is user-initiated foreground synchronization: either side chooses Sync now / Accept one sync connection. One controller Sync now invocation drains up to 32 authenticated duplex rounds (one durable item each direction per TCP connection) until both queues are empty or the bounded deadline is reached. The Android Keystore-backed instrumentation test also exercises two independent peer progress updates and their bidirectional merge, not only a low-level transport fixture. This is not yet hands-off automatic synchronization: there is no mDNS/NSD endpoint discovery, persistent peer endpoint lifecycle, automatic sync trigger on local mutations/app foreground, or unattended background scheduler/listener. F-043 therefore remains partial. These are not F-087 phone-remote features; remote-control commands remain deferred.

The current code uses an explicit private IPv4 endpoint and a foreground listener; this avoids exposing a public listener or adding broad network discovery before a dedicated authorization and lifecycle design is reviewed. Physical phone + TV same-LAN acceptance is still required.
