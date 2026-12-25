# F-043 — Foreground automatic household synchronization discovery design

Date: 24 December 2026
Status: implementation design / acceptance gate; not implemented
Scope authority: VID-SCOPE-001, F-043 explicitly selected automatic phone/TV synchronization. User-authorized boundary: private household LAN only, authenticated device pairing, local state, no public server or cloud. F-087 phone-as-TV-remote and online catalog are separate deferred work packages.

## Current verified baseline

The app already has an authenticated, nonce-bound duplex transport and a user-initiated foreground controller. A single Sync now action drains up to 32 authenticated duplex TCP rounds, with one durable update at most each way per connection. Empty/empty is authenticated; encrypted durable outbox, ordered sequence, replay rejection and authenticated acknowledgement remain authoritative. Android Keystore protects the pairing key. Explicit accept runs a bounded foreground listener. Phone live QR is integrated; TV renders invitation QR and does not request camera access.

The latest fully verified code revision is d72342bb60ca. Domain contract run 51595177370: SUCCESS. Android 35 Keystore/controller run 51595177531: SUCCESS. Full phone/TV preview run 51595177334: SUCCESS; artifact 17773342346. The branch head may contain later diagnostic UI and documentation revisions; use exact CI evidence before promoting those revisions.

Current limitations: explicit private IPv4 endpoint and manual initiator/responder actions. No NSD/mDNS service discovery, dynamic advertised port, mutation event flow, foreground automatic coordinator or unattended scheduling.

## Android 17 / API 37 permission constraints

The repository currently compiles against API 37, targets API 37, and declares ACCESS_LOCAL_NETWORK in both phone and TV manifests. The phone app has an existing runtime local-network permission helper for server connectivity; TV currently reports blocked state but has no permission request UI. Automatic sync must have a separate explicit opt-in prompt on both apps, rather than silently reusing server connectivity permission prompts.

Android documentation states that local network protection is enforced from Android 17 / API 37 for apps targeting API 37+. Raw local sockets and NsdManager access are within the permission scope. The NSD system picker (DiscoveryRequest.FLAG_SHOW_PICKER) lets the user select one discovered peer. That selected service can then be resolved or monitored with resolveService/registerServiceInfoCallback. The app obtains both the current host address and the Android Network associated with that service. The TCP socket must be created on that same selected Network (for example, through its socketFactory) so the scoped service grant is applied; do not take the selected IP and connect through the process default network. registerServiceInfoCallback supplies updated endpoint information after network changes, and checkPermissionForService verifies the selected-service grant. FLAG_USER_APPROVED_ONLY can re-discover previously selected services without showing the picker again. Never persist discovered IP addresses. The picker is a narrow selected-service grant; it does not publish this app's own service or authorize arbitrary inbound listener sockets. Bidirectional service advertisement/listening therefore needs separate explicit foreground opt-in and ACCESS_LOCAL_NETWORK runtime permission on each device, unless API 37 instrumentation proves a narrower supported grant.

References:
- Android local network permission: https://developer.android.com/privacy-and-security/local-network-permission
- Android NsdManager: https://developer.android.com/reference/android/net/nsd/NsdManager
- Android NSD picker flags: https://developer.android.com/reference/android/net/nsd/DiscoveryRequest
- Android NsdManager selected-service Network behavior: https://developer.android.com/reference/android/net/nsd/NsdManager

## Proposed user-visible behavior

1. Automatic sync is opt-in per installation and disabled by default. The user explicitly enables it on both devices after they are paired.
2. First activation shows a system peer/service picker or the Android local-network permission request only where required. The app clearly names the permission purpose and allows cancellation. Denial means manual sync remains available; no repeated prompts.
3. Discovery and advertising are active only while the app is foreground/resumed and automatic sync is enabled. Stop discovery, unregister the service, close listener sockets and clear transient endpoints on pause/stop, revocation, permission loss, network change or user disable.
4. A mutation event from the local profile store is debounced and queued; it never causes a sync while the app is backgrounded. On resume, one bounded reconciliation may run if the peer is already authorized and present.
5. Only the previously paired peer can exchange data. NSD service name/TXT records contain no profile IDs, pairing secret, credentials, content identifiers, display names or permanent device identity. Discovery is not authentication. The existing mutual nonce/HMAC handshake is mandatory before any data frame or queue status is trusted.
6. Use an ephemeral listener port and the selected LAN network only. Do not persist discovered IP addresses. Do not bind to all interfaces by default. Restrict candidate addresses to the selected private LAN and explicitly reject public, loopback and unrelated VPN routes.
7. When both peers discover each other simultaneously, choose one initiator deterministically from the paired device IDs (lexicographically smaller canonical UUID initiates; the other accepts). The pure role-election helper now enforces canonical UUIDs, rejects self-pairing, and has a seven-case duplex/application test-suite assertion; this is not yet connected to an NSD coordinator. This prevents both sides opening client sessions with incompatible client/server transcript roles. A bounded connection timeout, retry backoff and one-session mutex prevent storms or duplicate writers.
8. Sync remains limited to explicitly mapped profile/media progress, favorites and approved presentation preferences. Hardware settings, source credentials, server tokens, local URIs, storage grants and private filesystem paths never sync.
9. No WorkManager/boot receiver, background listener, public listener, WAN traversal, UPnP port mapping or cloud relay is introduced by F-043.

## Implementation work packages

- AUTO-01 Permission contract: add a disabled-by-default opt-in switch on phone and TV. Use the API 37 NSD picker and FLAG_USER_APPROVED_ONLY for outbound selection/re-discovery. For this app's own service advertisement and inbound listener, explicitly request ACCESS_LOCAL_NETWORK on both devices when automatic sync is enabled. Test grant, denial, revocation from Settings and app resume; denial must preserve manual invitation/IP sync.
- AUTO-02 NSD adapter: advertise an ephemeral _erkvision-household._tcp service only while foreground opt-in is active; discover/resolve on the selected network. Use SDK extension checks for newer NsdManager callbacks; use legacy resolve path where required. Stop all callbacks on lifecycle exit.
- AUTO-03 Endpoint listener: allocate an ephemeral port bound only to an eligible LAN interface. Advertise the current port; do not retain stale address/port after network changes.
- AUTO-04 Role arbitration: compare the two paired device IDs; one deterministic dialer and one acceptor. Ensure both sides agree on pairing ID, local/peer roles and nonce transcript. Reject simultaneous mismatched role sessions before data exchange.
- AUTO-05 Mutation events: expose bounded profile-store change events from the existing storage adapter. Debounce, coalesce and bound queued triggers; do not poll every second or retain sensitive content in event payloads. On each foreground operation, reconcile pending durable updates.
- AUTO-06 UI and controls: disabled-by-default opt-in toggle, visible peer state, last successful sync, pending count, permission status, manual fallback and immediate disable/revoke.
- AUTO-07 Host tests: fake NsdManager, permission state, network changes and deterministic role election. Test duplicate advertisements, service loss, stale endpoints, mismatched pair, invalid TXT metadata, callback race, cancellation, retry and no background execution.
- AUTO-08 Android 37 instrumentation: service picker, actual registration/discovery, permission denial/revocation, selected peer TCP handshake, one-sided and simultaneous app resume, lifecycle teardown, Wi-Fi change, and key revocation.
- AUTO-09 Physical acceptance: actual phone and Android TV on same private Wi-Fi; test same LAN, guest isolation, hotspot, subnet change, airplane mode, app background/force-stop, screen off, router multicast isolation, peer absent and revoked peer. Confirm no Internet listener or traffic to public hosts.

## Security and acceptance invariants

- Discovery data is untrusted; HMAC identity and pair scope remain the only authorization.
- Do not send any sync metadata, even empty-queue status, before successful mutual authentication.
- At most one in-flight sync session per pair. The existing durable outbox is the only retry source of truth.
- Keep the 32-round and 30-second total operation bounds or tighten them; never silently extend into indefinite sync.
- A local user edit remains committed locally even when peer sync fails. Automatic delivery retry does not roll back local state.
- Revocation closes listener, unregisters NSD, clears ephemeral endpoint/key state and prevents future sessions. The encrypted local archive remains recoverable under the established recovery policy.
- If permission, network, discovery or listener is unavailable, display a precise reason and retain manual code/IP sync. Never turn failure into broader permission or public connectivity.

## Platform evidence refinement — 24 December 2026

The Android 17 / API 37 references clarify that the NSD system picker is scoped to one selected peer. Previously approved peers can be rediscovered with FLAG_USER_APPROVED_ONLY; checkPermissionForService verifies whether the grant remains, and registerServiceInfoCallback supplies updated addresses after network changes. This avoids storing stale IP addresses. The picker does not itself publish this app's own service or authorize arbitrary inbound sockets; explicit ACCESS_LOCAL_NETWORK opt-in remains the supported basis for the advertisement/listener side. On Android 13+ T extension 7, foreground apps receive system-managed multicast reception; do not add a permanent Wi-Fi multicast lock. References: https://developer.android.com/reference/android/net/nsd/DiscoveryRequest, https://developer.android.com/reference/android/net/nsd/NsdManager, https://developer.android.com/privacy-and-security/local-network-permission.

## Current decision

Do not mark F-043 complete until AUTO-01 through AUTO-08 pass and AUTO-09 physical phone/TV acceptance is recorded. The current manual foreground duplex implementation is a valid milestone, not the full selected feature. No change to deferred F-087 or independent online catalog scope.

## Incremental AUTO-05 implementation

The storage event source is now present as `HouseholdMigratingStore.localChangeGeneration: StateFlow<Long>`. It emits a content-free conflated generation after a successful local profile-store write and only after the storage mutex is released. Failed writes do not advance it. The six-case duplex/application test suite includes `migratingStoreSignalsOnlySuccessfulLocalProfileWrites`; domain run 51604172403 on commit 1fdbbcece884: SUCCESS. This is only the change-notification primitive. No NSD service is yet subscribed to it, so there is no automatic discovery or sync trigger at this point.


## Incremental AUTO-04 implementation

`HouseholdAutoSyncRole.forPeers(localDeviceId, peerDeviceId)` implements the canonical-UUID lexicographic initiator/acceptor decision and rejects invalid/self identities. The seven-case `HouseholdDuplexDeliveryTest` exercises symmetric election. Implementation commit: `a49d00c30a2e118bc66c6468386a1b95f7d51ffb`. This is a pure decision primitive only; it does not open sockets, authenticate peers or run automatically. Domain run 51618591617, Android controller run 51618591801 and integrated preview 51618591657 were started for this commit; results are pending.


## Verified 1080p emulator screenshot acceptance — 24 December 2026

Full integrated preview 51648622426 on workflow revision 4f8854ae906e38be4db1550aeb73d528382e4357: SUCCESS; domain 51648622467 and Android 35 Keystore/controller 51648622409: SUCCESS. The actual installed phone APK launched in the Android 35 emulator at 1080×1920. PNG validation passed: 130,319 bytes, 213 sampled colors, RGB variance 2,077.5. Phone and TV debug APKs plus phone-launch.png are included in artifact 17794506747 (archive SHA-256 f38aac38f84a02ae26f6e6e88e27c062097f040ee7879f756a7c1a4311dd2196; expires 27 December 2026 19:12 UTC). This is emulator acceptance, not physical OLED/TV visual sign-off.


## NSD adapter hardening — 25 December 2026

Candidate parent `0ea411341f4540ebfa4f743722cd53995c0c947c` already includes explicit UI-driven DNS-SD advertisement, legacy browse/resolve and API 37 picker selection. Corrected the remaining legacy `UUID.randomUUID()` call, rejected VPN transport, scoped API 33+ legacy browsing to the selected LAN Network, used that Network's socket factory (including older Android fallback to an eligible LAN Network), revalidated port/network before connection, cleaned up failed advertisement/discovery, rejected stale discovery callbacks and prevented late registration callbacks from restoring a stopped advertisement. No protocol changes or relaxed acceptance tests. References: https://developer.android.com/reference/android/net/nsd/NsdManager and https://developer.android.com/reference/android/net/nsd/NsdServiceInfo. Candidate only: actual build, architecture tests, Android instrumentation, API 37 picker/permission and two-device physical LAN acceptance remain required. This is not automatic foreground synchronization: persistent opt-in, bounded scheduler, mutation subscription, dynamic listener port, recovery and physical tests remain open. No deferred feature reopened.


## AUTO-03 dynamic listener and bounded NSD batch — 25 December 2026

The NSD receiver now requests port 0 from the operating system on the selected explicit LAN IPv4, validates the actual assigned port, and announces that same port only after the listener is bound. Manual IP/port operations remain unchanged. The server is owned before dispatcher switching and accepted sockets are closed even when a store operation fails. NSD outbound batches request cancellation after 30 seconds (32-round limit retained); blocking socket operations still have their separate transport timeouts, so this is not a measured hard wall-clock bound. Duplicate manual sync buttons removed. Existing mandatory JVM and Android controller cases now exercise the actual assigned port with an authenticated empty/empty TCP exchange; no test count or threshold reduced. Source review only until exact CI succeeds. This is explicit foreground discovery, not a persistent automatic scheduler or physical mDNS acceptance. No change to deferred packages.


## Foreground automatic synchronization integration — 25 December 2026

Candidate: installation-local default-off setting, explicit per-device switch, receiver permission gate, API 37 approved-only discovery (no automatic picker), role-based foreground coordinator, 32-round/30-second cancellation request, local mutation generation debounce, 15-second idle reconciliation and bounded 5–60 second failure backoff. Root RESUMED lifecycle owns automatic operation; manual pairing suspends automatic operation and shares its mutex. Revocation disables opt-in. Received updates request hub refresh. No background service, persisted peer IP, new dependency or authentication bypass. Existing manual discovery and system picker remain. New mandatory JVM case checks disabled/unpaired paths never touch discovery; positive scheduler, cancellation, permission/network transitions and Android 37 two-device tests remain required. SharedPreferences apply is not a power-loss proof. Physical multicast, timing, recovery and full automatic feature acceptance remain open. Reference: https://developer.android.com/reference/android/net/nsd/DiscoveryRequest#FLAG_USER_APPROVED_ONLY. No deferred scope changes.


Follow-up: the existing mandatory migration/duplex test now additionally uses a fake approved-only discovery port and actual paired TCP peers to exercise a positive coordinator window, including no picker, correct progress transfer, authenticated empty termination and cleanup. The prior dynamic-port candidate's contract run 51702391867 passed; preview 51702391833 failed before app assembly at verified VAD asset download (HTTP 503). Both pinned VAD download and license download now have bounded transient HTTP retries; the original model digest and all build/architecture acceptance gates are unchanged. No positive result for the new coordinator is claimed before CI completes.


## Active-window network invalidation and socket cancellation — 25 December 2026

Candidate adds a foreground-window network callback and bounded local permission metadata recheck, cancels the active window when eligible LAN links/prefixes change or selected-service permission/loss is detected, unregisters callbacks on exit, and retains authenticated durable retry behavior. Outbound discovery is bound to its original Network (legacy included), requires a directly connected private IPv4 prefix, and rejects self, subnet broadcast/network addresses and routed private addresses. TCP duplex socket ownership now spans mutex/dispatcher handoff, and cancellation closes the socket to interrupt blocked I/O. Mandatory JVM cancellation regression and on-link address cases added; no Android 37/physical timing proof inferred. Local permission checks every two seconds during active windows are metadata only, not background polling. Existing manual fallback retained. No scope or test relaxation.


## Explicit re-pair after revocation — 25 December 2026

Candidate supports explicit new enrollment from a revoked (not active) pairing. Seeds a new encrypted archive from the authoritative current local snapshot, never legacy bytes; requires a fresh pairing ID, verifies new archive readback before atomic marker replacement, clears cached old identity before the commit boundary, and destroys any remaining prior wire key. The old encrypted archive and disk key are retained; old outbox and wire key are not migrated. The UI requires an explicit re-pair action and disables automatic sync first. Extended existing mandatory JVM and Android migration tests cover rejected approval, preserved current state, old archive byte equality, old wire-key denial and reopen. Distributed two-device activation is still not atomic; staged archive recovery and physical interruption tests remain open. No claim of final product acceptance or verified recovery from corrupt markers. No relaxed tests or reopened deferred scope.


## Cancellation exception correction — 25 December 2026

Exact 8ad3344 JVM run 51703313433 failed 1 of 47 cases: cancelledDuplexReadClosesSocketWithoutConsumingPendingUpdates, SocketException from blocking socket I/O. Closing the socket interrupts I/O but the resulting IOException must not escape as a non-cancellation child failure when the operation is already cancelled. The correction checks the coroutine's active state inside the I/O catch before propagating genuine active-operation transport failures. The existing two-second cancellation/EOF and queue preservation assertions remain intact, with additional explicit CancellationException assertion. No test threshold reduced. Exact successor CI required.


## Cancellation supervision and exact test discovery — 25 December 2026

Exact c5532f9 contract 51703853592 and predecessor 523b318 contract 51703605301 both failed the stalled-read cancellation case with SocketException; both ran 46 application tests rather than 47. Source review identified that the migrated-store test ended in assertFails (Throwable return), which can prevent JUnit Jupiter discovering a non-void test. Explicit Unit return restores the required case; the ten-case exact gate is unchanged. Replace the cancellation watcher with a separately awaited, supervised I/O worker: the caller closes the socket before joining the worker on cancellation, retains the operation mutex until worker completion, and propagates genuine active-operation failures through await. The test still requires cancellation within two seconds, cancellation exception, closed remote connection (EOF or explicit TCP reset, never timeout), and unchanged outboxes. Failure XML stack traces now printed in CI, preserving evidence. Exact new CI required; no inferred success or physical timing claim.
