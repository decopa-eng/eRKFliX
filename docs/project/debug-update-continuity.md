# Debug signing continuity and update safety — revision 109

Date: 2026-12-25. Both current preview artifacts are valid debug builds, not release-signed products. They are not mutually update-compatible.

| Item | Prior preview | Successor preview |
| --- | --- | --- |
| Source | dcc5af3d2b069e1cd3938d39f0c17163d676b927 | 49d3c38e30b25dd83a9a74590f0f065f6a48bdb9 |
| Artifact | [17845479710](https://github.com/decopa-eng/eRKVision/actions/runs/51778275738/artifacts/17845479710) | [17849719604](https://github.com/decopa-eng/eRKVision/actions/runs/51787810999/artifacts/17849719604) |
| Common verified debug certificate SHA-256 | b059eab4a29fc26576b53137570b69979ea1819bf6a08312184c1c1bb2bc62ac | afdc828cceca361e6b243197bb76f9e8f91630551561b8931182a18c23b666e8 |
| Audit | [51780625875](https://github.com/decopa-eng/eRKVision/actions/runs/51780625875) SUCCESS | [51789756027](https://github.com/decopa-eng/eRKVision/actions/runs/51789756027) SUCCESS |

Disposition: BLOCKED_DIFFERENT_DEBUG_CERTIFICATE. Keep both exact artifacts unchanged. Never interpret signature integrity as upgrade compatibility. No private signing key is available or requested by this work. Public certificate fingerprints cannot reconstruct private keys.

Existing local household backup is limited: plaintext metadata for PIN-free profiles and local-document records only; restores into empty household, strips reopen authority and excludes account credentials, actual media, raw URI values and OS grants. Protected profiles cannot be exported through this path. It is not an all-data migration solution. Do not uninstall an installed preview or clear its data to bypass signature incompatibility.

## Actual rejection qualification

[51790860880](https://github.com/decopa-eng/eRKVision/actions/runs/51790860880), state in_progress at inspection. Pinned original archive digests, exact phone APK hashes, two actual signatures, clean API35 x86_64 emulator, two synthetic profiles; require the normal replacement request to fail with INSTALL_FAILED_UPDATE_INCOMPATIBLE and old APK digest plus household snapshot unchanged before and after restart. This is a negative safety test, not a successful migration. No user device or data contacted.

## Prospective stable signing (design decision pending)

Future installable updates need one durable owner-controlled signing identity, with protected private key storage, recovery and explicit release authorization; no private key in source, public artifacts, ordinary workflow logs or chat. An authorized signing path must verify package identity, monotonic versionCode, signer identity, and real non-destructive upgrade with representative data, including protected profiles, app-private records and device-local grants. A new signing identity cannot itself restore compatibility with these two previously signed debug previews. Existing private data remains in the installed application until a separately qualified migration or matching-signature update is available. No key generation, transfer, permission change or product signing performed. No claim that all data can be migrated across signers.

## Revision 110 — actual negative update test accepted

Exact [51790860880](https://github.com/decopa-eng/eRKVision/actions/runs/51790860880), job 160111648611 SUCCESS: both original archive digests, exact x86_64 phone APK hashes and distinct signatures verified. Real API35 disposable emulator rejected normal adb install -r with INSTALL_FAILED_UPDATE_INCOMPATIBLE (existing package signatures do not match); installed old APK hash and two synthetic profile records remained unchanged immediately and after force-stop/restart. No uninstall, app-data clear or actual user data accessed. This establishes safe rejection for this exact pair on the tested environment, not successful migration. Durable signing identity and representative migration remain open. Dual-preview physical preflight updated in 98a4c803; see physical-preview-preflight.md. No private key operation or new APK build.
