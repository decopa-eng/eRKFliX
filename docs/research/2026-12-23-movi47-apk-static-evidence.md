# Movi47 TV 1.0.0 — static APK evidence

Date: 2026-12-23. Owner-supplied APK inspected locally without installation or execution. Source feasibility remains the sole priority; no application implementation.

## Input identity and scope

- File: movi47-tv-1.0.0.apk
- Bytes: 15774406
- SHA-256: c61563347d616ed7119a99cba9a0a1505f0ad25087c6ad4f326fbf0425640e09
- ZIP integrity test: no corrupt entry reported.
- Binary Android manifest: application ID site.movi47.tv, versionName 1.0.0, versionCode 1, minSdk 24, targetSdk/compileSdk 35. DEX application namespace site.movi47.app. TV launcher category present.
- Three DEX files, 3317 Media3 class definitions across DEX files, 1109 application-namespace class definitions in classes3.dex.
- No JADX, apktool, apksigner or androguard available. Used local Python ZIP, binary manifest and DEX table parsing; decoded instruction boundaries and invoke references for 5991 application-namespace code-bearing methods, zero decoder boundary errors. This is not a complete decompilation, control/data-flow audit, signature validation or security verdict.

## Direct static findings

- Application PlayerController constructor invokes ExoPlayer.Builder and build.
- PlayerController.start invokes HlsMediaSource.Factory.createMediaSource and ProgressiveMediaSource.Factory.createMediaSource, ExoPlayer.setMediaSource and prepare.
- Application code also uses PlayerView and Media3 track-selection APIs. Kotlin/Compose and OkHttp are present.
- Application-owned source preparation code contains 43 android.webkit invoke sites across four classes. WebView construction, loading and JavaScript calls are actual bytecode instructions, not merely bundled library references.
- Native rendering implementation is statically established. At least one source preparation component uses WebView, so the complete APK is not a zero-WebView reference. Whether some sources operate independently of that component remains undetermined.
- Manifest requests INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, REQUEST_INSTALL_PACKAGES, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED and FOREGROUND_SERVICE. Installation/update capability merits review before installing an unverified APK; permission presence does not establish malicious behavior.

## Decision

Update expanded source group 61 (Movi47) from APP_CLAIM to NATIVE_CODE_CONFIRMED / WEBVIEW_COMPONENT_PRESENT. This is a more specific static evidence class, not source admission. No supported independent direct-media API, actual 2160p stream, 120-second playback, HDR, Atmos, or Android execution verified. No inference that the absence of a visible license check establishes copyright permission, absence of access controls, or absence of DRM on media. No APK redistribution, decompiled code, private endpoints, tokens, cookies or resolver implementation published. No network request, media retrieval, protection bypass or application modification performed.

Original source count: 0/38 admitted. Expanded source count: 0/29 admitted. Combined: 0/67. Research gate remains blocked. For this candidate a supported independent direct media contract and eligible test asset are still necessary before a zero-WebView integration can be admitted.
