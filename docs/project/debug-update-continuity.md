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

## Revision 111 — owner-pinned offline release continuity gate

Reviewed the exact phone and TV Gradle files at 49d3c38e: existing release signing reads environment KEYSTORE_FILE/KEYSTORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD or local ignored keystore.properties, with no release configuration in their absence. The private keys of both earlier debug previews remain unavailable. No repository secrets, key creation for the project, signing, publishing or installed data changes authorized/performed. The nested upstream release workflows are not a canonical eRKVISION release process. Actual build files use EphyraVersion.kt NAME 2.11.1 and CODE 2110100, TV_CODE 2110101 for TV release only, not Versions.APP_NAME/APP_CODE. Corrected the earlier physical preflight documentation.

[485d1755](https://github.com/decopa-eng/eRKVision/commit/485d1755ce4fcb4f1c8f1f8b21d37758486fbde4) adds tools/release-continuity.py: a read-only verifier of actual local APK bytes using trusted Android SDK aapt and apksigner; owner must provide an independently approved public release certificate SHA-256, never a private key. Requires exact release application ID com.decopa.erkvision (not debug/staging), one verified signer matching the approved fingerprint for both APKs, non-debuggable, no instrumentation, same declared target and single supported ABI, strictly increasing versionCode and different APK hash, file hash stable across tool inspection. Rejects both previously observed ephemeral debug signer fingerprints; no acceptance of a changed signer through key rotation. Tool checks reported signer identity, not every possible signing lineage. Static success explicitly reports device upgrade NOT_TESTED and publication_authorized=false. This is an additional gate, not sufficient release or migration acceptance, not integrated into an automatic publisher. Windows invocation prepared with aapt.exe and Java apksigner JAR, Windows execution not tested.

[51792595235](https://github.com/decopa-eng/eRKVision/actions/runs/51792595235) six synthetic tests passed, actual SDK fixture stopped at strict V2 report requirement; no fixture-pair success established. The first run did not retain full signer report, so exact selected scheme cannot be inferred from that failure alone. [fe8e9cec](https://github.com/decopa-eng/eRKVision/commit/fe8e9cecfa31b7446f630a7d77c50ac14aa3b469) recognizes verified V2/V3/V3.1 reports while retaining one matching signer and fail-closed checks, preserves real report and adds V3 parser coverage. Exact corrected [51792985686](https://github.com/decopa-eng/eRKVision/actions/runs/51792985686), job 160118438186, completed/failure at inspection. Tiny synthetic APKs and two disposable test-only keys on free CI; private fixture key files deleted in runner temp, only public verdicts/signature report uploaded. No product APK rebuild, no persistent project signing key. These fixture APKs are not product builds or runtime migration evidence.

Example (Linux/WSL, trusted SDK tools and Java; replace paths and owner-approved public digest):

```bash
python3 tools/release-continuity.py --previous /path/to/previous-release.apk --successor /path/to/new-release.apk --build-tools /path/to/android-sdk/build-tools/36.0.0 --expected-signer PUBLIC_CERT_SHA256 --role phone --abi arm64-v8a
```

Future release admission still requires owner-controlled durable signing identity with protected recovery, independent full release artifact qualification, actual minified product and data-preserving update test with matching signer, physical and live-service gates. Existing incompatible debug APKs cannot be made update-compatible by this tool. Preserve installed data; no uninstall or clear.

Revision 111 correction: exact 51792985686 completed FAILURE after the six report tests passed. Retained SDK report artifact [17851541248](https://github.com/decopa-eng/eRKVision/actions/runs/51792985686/artifacts/17851541248) proves actual V3 verification true, V2 false, one signer and literal prefix "V3.0 Signer: certificate SHA-256 digest". The previous regex did not admit V3.0. [d222bfdf](https://github.com/decopa-eng/eRKVision/commit/d222bfdf9459f6bb547b6620a176fb59686094f4) adds the exact observed public report as a regression case, accepts V3.0 explicitly, ties the scheme label to the matching verified scheme, tolerates trailing whitespace in native-code badging, retains approved-fingerprint and version gates. Corrected [51793265679](https://github.com/decopa-eng/eRKVision/actions/runs/51793265679), job 160119322016, in_progress at inspection. Six synthetic test methods passed; no actual fixture-pair success inferred unless whole workflow completes successfully. No product rebuild, no durable key, no user-data migration or release acceptance.
