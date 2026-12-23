# Watched TV and mobile APK static review

Date: 2026-12-23. Owner-supplied binaries, local read-only analysis, no installation, network media requests, decompilation publication, or application modification. Source feasibility remains the sole priority.

| Property | TV | Mobile |
| --- | --- | --- |
| Filename | watched-v1.0.45-release.apk | watched-android-23.apk |
| Bytes | 4078065 | 5473243 |
| SHA-256 | cab5edd74cfb65a300a6ec722b58ce4688dcbc288e1085247b0dcc65388581ef | 81feb0fbced53ce41d2010710dd463f663ee9389cc8c53fa815a7b9d602e1c84 |
| Package | com.watched.firetv | com.watched.mobile |
| versionName | 1.0.45 | 0.0.22 |
| versionCode | 47 | 23 |
| minSdk | 25 | 26 |
| targetSdk / compileSdk | 35 | 35 |
| ZIP entries | 626 | 155 |
| DEX class definitions | 6519 | 6612 |
| DEX method references | 34623 | 33782 |
| Code-bearing methods scanned | 28756 | 28214 |
| Instruction boundary errors | 0 | 0 |

Both ZIP integrity checks succeeded. Binary Android manifests and DEX tables parsed locally using Python; no JADX, apktool, apksigner or androguard available. One DEX per APK. Strong obfuscation limits application-versus-library attribution. APK signature validity and publisher provenance not verified. Counts include libraries, not just application code.

## Native media and WebView findings

Both DEX files retain definitions for Media3 ExoPlayer, HlsMediaSource.Factory, SubtitleView and TrackSelectionView, alongside many renamed classes. Compose references present. Decoded invocation sites, not runtime counts:

| Call | TV | Mobile |
| --- | ---: | ---: |
| WebView constructor | 2 | 3 |
| WebView.evaluateJavascript | 3 | 5 |
| WebSettings.setJavaScriptEnabled | 1 | 2 |
| WebView.setWebViewClient | 3 | 4 |
| WebView.loadUrl | 1 | 2 |
| WebView.addJavascriptInterface | 0 | 1 |
| HlsMediaSource.Factory constructor | 1 | 2 |

Actual HLS factory construction and WebView invocation instructions corroborate media and browser components, but no complete player initialization or source-preparation control-flow trace has been established. Unlike the earlier Movi47 audit, do not claim application-owned end-to-end native playback or identify whether each call is in an app-specific class. No MPV native library identified among the packaged native binaries; not a comprehensive engine exclusion. Media3 version not determined.

Both manifests declare INTERNET, ACCESS_NETWORK_STATE, REQUEST_INSTALL_PACKAGES, RECORD_AUDIO and WAKE_LOCK. Mobile additionally declares WRITE_EXTERNAL_STORAGE. TV has LEANBACK_LAUNCHER; phone has regular launcher and touchscreen requirement. Both contain AndroidX graphics native libraries for four architectures. Permissions alone do not establish malicious activity.

## Disposition

Group 40 supersedes APP_DISTRIBUTION_CONFIRMED / ENGINE_UNKNOWN with MEDIA3_HLS_COMPONENTS_CONFIRMED / WEBVIEW_INVOCATIONS_PRESENT. Full native rendering path, WebView-free source acquisition, supported independent source contract, actual native 2160p playback and HDR/Atmos remain unverified. No source admission. Combined 0/67.

Owner requests retaining Nexa for technical study despite publisher notice. Keep its technical evidence and publisher authorization status as separate axes; do not erase or misrepresent the published restriction, or infer authorization from personal use. Public documentary compatibility study remains in scope. No bypass, unauthorized access or private resolver disclosure. Nexa remains unadmitted. No application implementation.
