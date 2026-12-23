# Atlantic v1.0.18 static APK review

2026-12-23. Owner-supplied atlantic-v1.0.18.apk, read-only local inspection. No installation, execution, plugin retrieval, media requests, or private resolver analysis.

## Identity and integrity

- Size: 22840745 bytes; ZIP entries: 1175; ZIP CRC test passed.
- SHA-256: 0fe409725c26e5932f8587947c08989454b436b9ef90bab556ad590c4f42356f (matches previously recorded publisher claim).
- APK Signature Scheme v2: local Python cryptography verification of RSA PKCS#1 SHA-256 signature (0x0103) over signed data, signer public key/certificate equality, and recomputed Android chunked content digest: PASS.
- Certificate SHA-256: 284cb87f31d7c73ff61599792ebe3c3a87941ed5beb821f6b64ff24d7999eb17 (matches previously recorded publisher claim). Subject CN=Atlantic,O=Atlantic,C=US.
- Package st.atlantic.app; versionName v1.0.18; versionCode 22; minSdk 24; target/compileSdk 36. Application com.zstream.android.ZStreamApp. Both standard and Leanback launcher categories; touchscreen and Leanback features optional.
- Not an official apksigner verification, independent publisher identity proof, malware clearance or Android installer acceptance test.

## Native code and declared-target graph

| Metric | Count |
| --- | ---: |
| DEX files | 3 |
| Class definitions | 22242 |
| Unique code-bearing method identities | 96753 |
| Decoded invoke sites | 512901 |
| Unique caller-target pairs | 322074 |
| Internal edges | 186804 |
| Instruction boundary errors | 0 |
| ExoPlayer exact-owner invokes | 7 |
| PlayerView exact-owner invokes | 94 |
| PlayerView.setPlayer invokes (included above) | 4 |
| MediaCodec invokes | 46 |
| AudioTrack invokes | 46 |
| MediaDrm invokes | 5 |
| MediaCrypto invokes | 5 |
| WebView exact-owner invokes | 76 |
| Selected WebView constructor/loadUrl/evaluateJavascript/addJavascriptInterface invokes | 20 |
| DexClassLoader exact-owner invokes | 4 |
| InMemoryDexClassLoader exact-owner invokes | 0 |
| PackageInstaller exact-owner invokes | 1 |
| ClassLoader.loadClass exact-owner invokes | 25 |

Method counts include dependencies. Same declared-target graph method as earlier three-APK review. ExoPlayer, HlsMediaSource.Factory, DashMediaSource.Factory and PlayerView class definitions retained. Exact-owner HLS/DASH factory and unobfuscated ExoPlayer.Builder invoke anchors returned zero; renamed and indirect targets were not resolved. All selected anchor callers are outside the retained com.zstream.android namespace; obfuscation prevents reliable app/library ownership attribution. The positive player and decoder calls establish native components, not an end-to-end playback path. Zero selected WebView/decoder or WebView/audio common ancestors does not prove independence (unresolved virtual/interface dispatch, reflection, callbacks, JNI and dynamic loading). No runtime HLS/DASH/DRM claim.

12 ELF libraries across arm64-v8a, armeabi-v7a, x86 and x86_64: androidx.graphics.path, datastore_shared_counter, spake2, with valid ELF magic. No named bundled mpv, VLC or FFmpeg library found. No nested APK/JAR/ZIP entry. A JavaScript and HTML asset present; not executed or analyzed for source resolution. Exact Media3 version not established.

## Security boundary

Manifest declares REQUEST_INSTALL_PACKAGES, READ_PHONE_STATE, legacy external storage read/write, INTERNET, network/Wi-Fi state, WAKE_LOCK, notification, biometric/fingerprint, foreground media/data-sync services, boot, advertising and messaging permissions. allowBackup=false; usesCleartextTraffic=true and a networkSecurityConfig reference also present; actual network policy not audited. Native player and download services declared non-exported. These declarations are not proof of malicious behavior or permissions actually granted. Dynamic loader and installer invokes corroborate that the binary contains these capabilities, not that the source plugin necessarily uses them. Plugin format, authenticity, update trust, isolation and runtime dependency remain unknown. No plugin present as a nested APK/JAR/ZIP; no external plugin was obtained.

## Disposition

Group 6 primary evidence upgraded from APP_CLAIM to NATIVE_CODE. This is component-level static evidence with actual ExoPlayer and PlayerView invocation sites. WebView and dynamic loading present. Supported independent media contract, WebView-free source acquisition, actual 2160p playback, HDR and premium output remain unverified. No source admission, no app coding. Combined admission 0/67. Windows mpv claim remains separate. Do not claim full obfuscation reversal.

## Follow-up: compiled resource and manifest security policy

Resolved manifest networkSecurityConfig resource ID 0x7f140005 through the compiled resources.arsc table to res/8G.xml, and its additional certificate resource 0x7f100001 to res/Ya.pem. Binary XML parsing confirms base-config cleartextTrafficPermitted=true and system, user and bundled certificate trust anchors. One domain-config also permits cleartext; no domain names or private interfaces recorded here. The bundled PEM contains one CA certificate, self-issued ISRG Root X1, SHA-256 96bcec06264976f37460779acf28c5a7cfe8a3c0aae11a8ffcee05c0bddf08c6; consistent with Let's Encrypt published CA information. No runtime traffic, actual trust-manager behavior, TLS interception or certificate pinning bypass tested. Cleartext and user CA trust are broader than modern Android default configuration; not proof that actual traffic is insecure or that certificate checking is disabled.

Manifest inventory: 7 activities, 14 services, 11 receivers, 3 providers (35 total), 6 explicitly exported and 29 explicitly non-exported. Five of six exported components declare permission requirements; remaining exported component is launcher MainActivity. PlaybackNotificationService and DownloadService are not exported. Non-exported FileProvider allows URI grants and declares scoped paths in packaged XML; no URI grant behavior or path traversal tests performed. 21 uses-permission declarations. No vulnerability verdict from declarations alone.

Version metadata read directly from APK META-INF: Compose runtime 1.11.3, Activity 1.12.2, Core 1.16.0, Navigation Compose 2.9.0, Room runtime 2.7.1, WorkManager 2.10.1, WebKit 1.6.1, Credentials 1.5.0-rc01. Metadata is package evidence, not verified upstream dependency lock or CVE audit. Exact Media3 version still unknown.

References: https://developer.android.com/privacy-and-security/security-config ; https://letsencrypt.org/documents/isrg-cp-cps-v6.3/ .

Disposition unchanged: NATIVE_CODE / EVIDENCE_PENDING; 0/67 source admissions. No external plugin artifact, supported independent media contract, actual playback or application implementation. This follow-up resolves the prior network configuration uncertainty at resource level only. Recommend retaining stricter TLS defaults and avoiding unnecessary exported components and dynamic code loading in eRKFliX, if application implementation is later authorized.
