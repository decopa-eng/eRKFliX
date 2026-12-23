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

## Follow-up: embedded Media3 version marker and media capability anchors

Local read-only DEX rescan of the same supplied v1.0.18 APK, with 96,753 code-bearing methods scanned and zero instruction-boundary errors. Decoded const-string and const-string/jumbo instructions, not merely string table membership. Exact literal ` [AndroidXMedia3/1.6.1] [` appears in two instruction sites in one class in classes.dex. AndroidX release notes date 1.6.1 to 2025-04-14 (https://developer.android.com/jetpack/androidx/releases/media3). This resolves the embedded version marker, not a complete dependency lock, module-by-module version or upstream binary equivalence.

Selected exact MIME literal instruction counts:
- Video: video/avc 18, video/hevc 14, video/dolby-vision 13, video/av01 8, video/x-vnd.on2.vp9 8, video/x-vnd.on2.vp8 4.
- Container identifiers: video/x-matroska 7, video/mp4 12, video/webm 5, video/mp2t 12.
- Audio: audio/ac3 13, audio/eac3 13, audio/eac3-joc 13, audio/ac4 13, audio/true-hd 5, audio/vnd.dts 8, audio/vnd.dts.hd 6, audio/flac 11, audio/opus 13, audio/raw 17, audio/mp4a-latm 16.
- Transport: application/dash+xml 3, application/x-mpegURL 7, application/x-mpegurl 1.
- Subtitle: application/x-subrip 8, text/vtt 12, application/ttml+xml 6, application/pgs 5, text/x-ssa 4.

Exact framework-owner invocation counts: MediaCodecInfo.CodecCapabilities 13, VideoCapabilities 9, AudioCapabilities 2, Display.HdrCapabilities 1, Display.getHdrCapabilities 1, AudioTrack selected direct/offload capability methods 2, AudioManager selected direct playback/device query methods 3, selected MediaFormat accessor/mutator methods 43, selected MediaCodecInfo hardware/software/type capability methods 7, MediaCodecList 8, selected MediaCodec configure/create methods 4, selected AudioTrack timing methods 2, PlayerView.setPlayer 4. Counts include dependency code and do not demonstrate execution or application ownership. MIME identifiers establish recognition/code presence, not decoding, renderer selection, bitstream passthrough, specific HDR formats, TrueHD Atmos, DTS:X, lossless DTS-HD MA or actual UHD output. Android platform/device decoding and display support are separate (https://developer.android.com/media/media3/exoplayer/supported-formats).

No source plugin acquired, no protected source inspection, media requests, runtime/device test, code adoption or application implementation. Group 6 remains NATIVE_CODE / EVIDENCE_PENDING. 4/67 groups with native-code evidence; 0/67 admitted. Remaining material input is the separate plugin artifact for compatibility/security review or a supported independent media contract and eligible test asset for source acceptance.

## Follow-up: dynamic loading security associations

2026-12-23: Repeated the exact declared-target DEX graph traversal on the supplied APK for a new targeted security-anchor inventory. 96,753 defined methods, 512,901 invoke sites, 322,074 unique caller-target pairs, 186,804 internal edges, zero instruction-boundary errors. Counts below cover all bundled code, not necessarily the external source plugin. No private endpoints, resolver paths or acquisition symbols extracted or published.

| Selected anchor group | Invoke sites | Distinct caller methods | Loader common ancestors | Loader caller methods reaching group |
| --- | ---: | ---: | ---: | ---: |
| DexClassLoader constructor | 4 | 4 | — | — |
| PackageInstaller exact owner | 1 | 1 | 23 | 2 |
| File.setReadOnly/setWritable | 6 | 4 | 19 | 2 |
| MessageDigest getInstance/update/digest/isEqual | 89 | 54 | 37 | 3 |
| Signature initVerify/verify/update | 80 | 42 | 10 | 1 |
| PackageManager selected package/signature queries | 26 | 24 | 30 | 2 |
| SigningInfo exact owner | 4 | 2 | 30 | 2 |
| Context selected private directory queries | 31 | 22 | 36 | 3 |
| Method.invoke | 243 | 205 | 27 | 1 |
| Selected WebView anchors | 20 | 15 | 0 | 0 |
| PlayerView.setPlayer | 4 | 3 | 0 | 0 |
| ZipFile selected constructor/read calls | 3 | 1 | 8 | 1 |

Of the four methods containing DexClassLoader construction, three also contain selected private-directory calls, two also contain File.setReadOnly/setWritable calls, one also contains selected ZipFile calls, and none directly contain selected MessageDigest or Signature calls. Graph reachability includes seed methods and counts structural associations, not ordering, argument provenance, feasibility, verification success or enforcement. Zero shared ancestors for selected WebView or PlayerView anchors does not establish their independence; unresolved dispatch, reflection, callbacks and dynamic code remain limitations. Cannot attribute these loader sites to the separate source plugin or conclude secure loading, a vulnerability, or working media access. Android 14+ target requirements: dynamically loaded code must be read-only; integrity verification and avoiding unnecessary dynamic loading recommended. References: https://developer.android.com/about/versions/14/behavior-changes-14 and https://developer.android.com/privacy-and-security/risks/dynamic-code-loading .

No external plugin artifact, runtime verification, media request or application implementation. Group 6 remains NATIVE_CODE / EVIDENCE_PENDING. 4/67 native-code evidence; 0/67 admitted. The next material input remains the unmodified separately distributed plugin if available through supported means, or a supported independent media interface with eligible test content. Do not repeatedly expand static metrics without new decision-relevant evidence.
