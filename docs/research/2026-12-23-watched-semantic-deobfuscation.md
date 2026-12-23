# Watched semantic deobfuscation and signature verification

Date: 2026-12-23. Read-only static research of the two owner-supplied APKs. No installation, network access, binary modification, private source extraction, or application implementation.

## Method and results

Parsed DEX code items and instruction boundaries. Indexed invocation targets by declaring type and method name. Classified roles using stable Android framework calls (MediaCodec, AudioTrack, SurfaceView, WebView) and retained HLS factory references. Cross-build class matching compares sorted tuples of Android media/view/os target types, method names and call-site counts, within each role. Retained only signatures with at least two distinct targets and a unique match in both APKs within that role. This is partial semantic deobfuscation, not restoration of original R8 mappings, full control-flow recovery or source equivalence.

| Role | TV | Mobile | Distinct Android call-target tuples |
| --- | --- | --- | ---: |
| Decoder component | A0/I | C2/e | 6 |
| Decoder helper | E1/f | G1/e | 4 |
| Decoder configuration | E1/e | G1/d | 19 |
| Audio playback control | z1/J | B1/T | 25 |
| Audio component | z1/D | B1/K | 4 |
| Audio component | z1/C | B1/J | 24 |
| Audio buffering component | A3/K | B1/C | 6 |
| Video surface | x1/A | z1/y | 11 |

Role labels are analyst-assigned, not recovered original names. Exact signature matches are not proof of identical code.

| Metric | TV | Mobile |
| --- | ---: | ---: |
| Code-bearing methods | 28756 | 28214 |
| Instruction boundary errors | 0 | 0 |
| MediaCodec invoke sites | 50 | 50 |
| AudioTrack invoke sites | 45 | 43 |
| SurfaceView invoke sites | 5 | 3 |
| WebView invoke sites | 27 | 41 |
| HLS factory invoke sites (all referenced methods) | 1 | 4 |

HLS constructor counts remain 1 and 2 respectively; the mobile total of four also includes other factory methods. The two builds have five classes each matching the selected decoder anchors and five each matching selected audio sink anchors. The selected browser anchors identify five TV and seven phone classes; there is no direct class overlap between the selected browser and decoder/audio/surface/HLS anchor sets. This does NOT prove independence of the overall call graph or of source acquisition. Both binaries contain one direct WebView subclass. TV contains one direct WebViewClient subclass; mobile two.

## APK Signature Scheme v2

Local Python cryptography verification of v2 signing blocks: validated signer public-key equality with certificate key, RSA PKCS#1 signature over signed data, and recomputed Android chunked APK content digest across ZIP sections and adjusted EOCD. Both pass.

| APK | Algorithm | Certificate SHA-256 | Signature | Content digest |
| --- | --- | --- | --- | --- |
| TV | RSA PKCS#1 SHA-512 (0x0104) | 81f6bd39cb5ccc6aebbf934db515a320475a97ce23ef4a7bc492338d4dcc7b30 | PASS | PASS |
| Mobile | RSA PKCS#1 SHA-256 (0x0103) | 2139118a9111fe28461b99f6e2be8308f18d3fdabceecd6b95efdf0019a88b64 | PASS | PASS |

Certificate subjects claim Watched TV and Watched Android Release respectively. Different signing certificates. This verifies the supplied signed bytes under the embedded keys, not independently trusted publisher identity, malware absence, all Android installer acceptance rules or official apksigner verification. No APK files published.

## Disposition

Group 40 now has stronger static evidence of native media components and cross-build role matches; original symbol restoration and source preparation data flow remain unresolved. No independently supported direct media contract, live source response, 2160p native playback or premium output verified. No private resolver implementation, credentials, cookies or endpoints recorded. Combined original and expanded source admission remains 0/67. No new application code.