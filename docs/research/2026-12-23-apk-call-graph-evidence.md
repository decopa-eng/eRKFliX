# Three-APK static method-call graph — 2026-12-23

Research-only continuation; source feasibility remains the sole priority. Input identities are recorded in the Movi47 and watched static APK reports. All three supplied APKs were read locally; none was installed, executed, modified, uploaded or used to acquire media.

## Method

Parse each DEX code item with instruction-width and payload handling. Resolve declared invoke target identities as declaring type, method name, ordered parameter types and return type. Merge definitions across DEX files within each APK (not across APKs). Record unique caller-to-declared-target pairs and retain an internal graph edge when the exact target has a code-bearing definition in that APK. Compute reverse reachability from methods containing selected framework invocation anchors.

This is a declared-target graph, not a complete control-flow, points-to, interprocedural data-flow or runtime call graph. Virtual/interface dispatch, inherited implementations, reflection, JNI, callbacks, coroutine scheduling, dynamic loading and infeasible branches are not resolved. No invoke-custom sites observed in these scans. Zero instruction-boundary errors means the instruction stream was traversed, not that every semantic behavior was recovered. Only aggregate results are recorded; no private source-resolution paths, endpoints, credentials, cookies, or extraction instructions.

## Measured aggregate results

| Metric | watched TV 1.0.45 | watched mobile 0.0.22 | Movi47 TV 1.0.0 |
| --- | ---: | ---: | ---: |
| DEX files | 1 | 1 | 3 |
| Code-bearing method identities | 28756 | 28214 | 161192 |
| Instruction boundary errors | 0 | 0 | 0 |
| Decoded invoke sites | 171992 | 167331 | 1090469 |
| Unique caller-target pairs (including external targets) | 112443 | 108441 | 583295 |
| Unique internal graph edges | 62384 | 60831 | 434545 |
| WebView selected anchor call sites | 6 | 11 | 8 |
| HLS factory all referenced method call sites | 1 | 4 | 11 |
| MediaCodec invoke sites | 50 | 50 | 51 |
| AudioTrack invoke sites | 45 | 43 | 46 |
| MediaDrm exact owner invoke sites | 0 | 0 | 25 |
| MediaCrypto exact owner invoke sites | 5 | 5 | 10 |

Aggregate: 5 DEX files, 218162 code-bearing methods, 1429792 decoded invoke sites, 804179 unique caller-target pairs summed across binaries, 557760 internal edges. Counts include library code, not merely app-owned classes. The selected WebView anchor includes constructor, loadUrl, evaluateJavascript and addJavascriptInterface; it is intentionally narrower than the previous report's all-WebView counts.

## Graph reachability

Reverse-reachable method counts include seed methods.

| Metric | watched TV | watched mobile | Movi47 TV |
| --- | ---: | ---: | ---: |
| WebView anchor methods | 5 | 7 | 3 |
| HLS factory anchor methods | 1 | 4 | 9 |
| WebView reverse-reachable methods | 15 | 24 | 10 |
| HLS reverse-reachable methods | 38 | 201 | 49 |
| Decoder reverse-reachable methods | 43 | 43 | 45 |
| Audio reverse-reachable methods | 63 | 69 | 95 |
| Common WebView/HLS reverse-reachable methods | 6 | 14 | 0 |
| Common WebView/decoder reverse-reachable methods | 0 | 0 | 0 |
| Common WebView/audio reverse-reachable methods | 0 | 6 | 0 |
| Methods directly containing both WebView and HLS anchors | 0 | 0 | 0 |
| WebView anchor methods that can reach HLS anchors | 0 | 1 | 0 |
| HLS anchor methods that can reach WebView anchors | 0 | 0 | 0 |

A declared-target path from one WebView anchor method to HLS anchor exists in the watched mobile binary. Both watched binaries have common ancestors of WebView and HLS anchors. This is structural proximity, not evidence of media URL transfer, mandatory browser use, actual runtime ordering, or a working stream. Zero overlap for Movi47 does not establish independence, particularly given unresolved indirect dispatch and prior application-owned WebView findings. The native rendering components are separate from proving supported acquisition.

MediaDrm and MediaCrypto invocation counts establish API usage only. Zero MediaDrm direct invocations in watched cannot establish that its media is DRM-free; Movi47 references do not establish encryption of any specific stream.

## Source admission decision

Watched group 40: static native decoder/audio/HLS evidence strengthened; WebView/HLS static association documented for both builds. Movi47 group 61: all-DEX native and framework call inventory added; prior app-owned player evidence unchanged. No supported independent media interface or eligible live stream was verified. No runtime media request, actual first frame, rendered UHD, playback stability, HDR or Atmos confirmation. Combined 0/67 admitted. No application implementation or new dependencies. Further static count expansion alone cannot close the live source gate. For actual source admission, obtain a documented supported media interface and eligible test asset, and verify native playback on a suitable Android device.
