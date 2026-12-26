# TrueHD native candidate — source and distribution admission record

Status: **isolated candidate; production and distribution admission OPEN** (Revision 197, 26 December 2026). This record is a technical compliance inventory, not a legal opinion or vulnerability clearance.

## Exact reviewed provenance

| Component | Exact source | License evidence |
|---|---|---|
| Jellyfin Media3 extension publisher 1.9.0+1 | [af9ee4e2](https://github.com/jellyfin/jellyfin-androidx-media/tree/af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396) | LICENSE blob f288702d2fa16d3cdf0035b15a9fcbc552cd88e7, GPLv3 text |
| Media3 JNI / Java upstream | [7cc1056f](https://github.com/androidx/media/tree/7cc1056f840ce226598d3b990d4a6f7cd17e2831) | LICENSE blob d645695673349e3947e8e5ae42332d0ac3164cd7, Apache-2.0 |
| FFmpeg native libraries | [37c90f55](https://github.com/FFmpeg/FFmpeg/tree/37c90f55d8b6c3948c79449b04755527b4ae1351) | LICENSE.md blob 613070e1b631a919a74c862f2a75a0f249a631ff; COPYING.LGPLv2.1 blob 40924c2a6da76a2b0c639f6fe7ef0b2d095a6adb; COPYING.LGPLv3 blob 65c5ca88a67c30becee01c5a8816d964b03862f9 |
| eRKVision vendored Ephyra application | [1289e78f](https://github.com/decopa-eng/eRKVision/tree/1289e78f1d647418b4d0a310f42eac3fdfc58078/upstream/ephyra) | LICENSE blob f288702d2fa16d3cdf0035b15a9fcbc552cd88e7, GPLv3 text |

Exact stock AAR SHA256 dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181. Candidate patch touches only upstream JNI ffmpeg_jni.cc: input blob 43ecf04edce92d162a74318fa1ce31ff0c5df67b. Native build recipe and evidence: [7e91cc68](https://github.com/decopa-eng/eRKVision/commit/7e91cc680036d36827e8e177d9fdbf0f2a3c5f3f), [four-ABI audit](https://github.com/decopa-eng/eRKVision/actions/runs/51864452023). Actual configure output reports LGPL version 2.1 or later for each of four architectures. This does not determine the license of the entire combined AAR/application. FFmpeg is linked as static archives into JNI; the license requirements cannot be discharged merely by linking to upstream or by listing LGPL in a UI.

## Admission conditions

- Preserve exact upstream revisions, patch and all applicable copyright/license/notice files; reconcile the publisher AAR metadata, actual linked sources, build flags, external dependencies, and application notices. Record actual configured libraries and enabled decoders; no GPL/nonfree FFmpeg flags inferred from configure label alone beyond that specific build.
- Provide complete corresponding source and build materials for the exact distributed combined work as required; review static-link LGPL relink/rebuild requirements and compatibility with Apache-2.0 and GPLv3 terms. Include the actual source/patch/build instructions, license terms and any required relinkable materials or supported compliant alternative. Legal/compliance review remains open, not waived by public repository status.
- Bind actual all-ABI binaries to hashes and source/toolchain evidence, retain binary artifacts only through a qualified package process, check security advisories for the exact pinned FFmpeg/Media3 versions and assess affected compiled code. No current CVE clearance, no upgrade assumption.
- Require actual compatibility-disabled 16KiB runtime and full package alignment, unchanged default output, exact package provenance, native audits, all relevant regression gates and product admission. Physical/other-ABI runtime remains separately scoped.

No candidate AAR or ELF is admitted for distribution by this record. Existing verified isolated 4KiB x86_64 candidate and four static ABI audits are distinct evidence sets. Revision 197 retry uses the exact four-ABI build recipe and strict all-four hash binding before Android runtime.

## Revision 200 — actual 16KiB runtime and initial component-specific security review

Exact [51867207166](https://github.com/decopa-eng/eRKVision/actions/runs/51867207166) passed all-four native hash reproduction, test APK exact audited x86_64 JNI e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8, 16KiB ZIP alignment, actual 16384-byte kernel with compatibility disabled, 16 retained PCM cases and 4 TrueHD initial/seek phases. Independently verified archive 17880441961 SHA256 11520320d8f2c177a57dcd3c830d2ac1111609b268a66f5f9af9e6a363354ee5. This closes isolated x86_64 runtime gate only.

Actual four configure logs are retained in [evidence/truehd-configure-scope.json](evidence/truehd-configure-scope.json), verified by ci/verify-truehd-configure-scope.py and [51869253028](https://github.com/decopa-eng/eRKVision/actions/runs/51869253028) including ten mutation rejection cases. Three libraries avcodec/avutil/swresample; eleven decoders and two parsers. No encoders, muxers, demuxers, protocols, BSFs, filters or hwaccels enabled. Network support no. These are actual configure summaries, not proof of every linked symbol or other components' attack surface.

Initial advisory screen (26 December 2026): official [FFmpeg security](https://ffmpeg.org/security.html), [Debian FFmpeg tracker](https://security-tracker.debian.org/tracker/source-package/ffmpeg), and [official release list](https://ffmpeg.org/download.html) reviewed. Current maintained 6.1 branch release 6.1.7 (02 December 2026) is a potential separate modernization candidate, not assumed ABI/API compatible with this exact 2023-era source. Do not infer safety from a functional test.

| Advisory | Relevant component | Initial scope observation for this JNI build only |
|---|---|---|
| [CVE-2025-1594](https://nvd.nist.gov/vuln/detail/CVE-2025-1594) | AAC encoder | Encoders disabled; affected encoder not configured. AAC decoder remains in scope. |
| [CVE-2026-125225](https://osv.dev/vulnerability/CVE-2026-125225) | AAC ADTS-to-ASC bitstream filter | BSFs disabled; affected filter not configured. |
| [CVE-2026-66039](https://security-tracker.debian.org/tracker/CVE-2026-66039) | MACE6 decoder | Not among eleven enabled decoders. |
| [CVE-2026-154764](https://security-tracker.debian.org/tracker/CVE-2026-154764) | RTP LATM muxer in libavformat | libavformat absent from configured libraries; muxers disabled. |

These are preliminary component exclusions, not final VEX NOT_AFFECTED statuses; exact compiled-object/symbol evidence, shared library code, transitive dependencies and other app FFmpeg implementations (including libmpv) must be assessed separately. The full native decoder matrix used actual FFmpeg for AC3/EAC3/DCA/TrueHD; other matrix rows can be platform/raw, and additional direct FFmpeg decoder coverage is still needed. Shared avcodec/avutil/swresample, eleven enabled decoders, parsers, JNI boundary and Media3 extractors need a complete advisory/patch review, security tests and corresponding source/relink materials before distribution. No security clearance or product adoption.

## Revision 202 — source material staging, not distribution clearance

Actual runtime archive 17880441961 independently reverified. The exact patch inside it (SHA256 e2db546ff9d6e038632e6669a74ead55dd1f6fb0afaf7368a57a6cbf5757f7c2) is retained as ci/truehd-candidate.patch. [6be482ec](https://github.com/decopa-eng/eRKVision/commit/6be482ec8862ee504756acec3d8917c51d1ed876) stages three exact upstream source trees, publisher submodule bindings, all tracked files with Git blob validation, explicit license checks, patch verification, original successful CI build recipe and configure-scope evidence. Reopens archive to verify exact member set, SHA256 and modes. [51870808431](https://github.com/decopa-eng/eRKVision/actions/runs/51870808431) active; source archive not yet accepted. Deliberately preserves upstream original trees plus patch, not an assertion of complete corresponding source for the final application. The recipe fetches pinned inputs and does not establish offline rebuild; actual object/relink materials, license/notice reconciliation for final combined AAR/application, full security review and final package acceptance remain open. No candidate AAR/ELF distribution.

## Revision 203 — exact source material archive passed

Initial staging 51870808431 failed on FFmpeg tests/ref/fate/sub-scc, which pinned .gitattributes declares eol=crlf. Correction 3ea401ea uses canonical Git object bytes, verifies blob identity, recognizes only that exact reversible checkout transformation and records it. [51871326043](https://github.com/decopa-eng/eRKVision/actions/runs/51871326043) SUCCESS: 14524 original tracked blobs across three exact trees, five additional material members, all 14529 reopened and verified; exact patch and license identities retained. Inner archive SHA256 0c97e7434b3f92d2bb85f3d6fc71c1da80175545c3f36b1424eff4519cf44853. [Source material artifact 17881811978](https://github.com/decopa-eng/eRKVision/actions/runs/51871326043/artifacts/17881811978), 468373371 bytes, GitHub outer SHA256 657f7cbe77c23aede37b0a8cead144253cdfd5697f98de14d161da6410cf349f, expires 2027-01-02T00:32:57Z. CI log and artifact metadata verified; not independently downloaded in chat. This is a staged source archive, not final corresponding source of application, not permanent distribution availability, not offline rebuild or relinkable material acceptance. Security/advisory, final notices, source availability, native AAR product integration and physical/runtime gates remain open.

## Revision 204 — archive-derived rebuild and relink feasibility gate

[05e4113f](https://github.com/decopa-eng/eRKVision/commit/05e4113fe7e1527a132b3522df91ac26b620505b) adds separate archive-only source build experiment [51871985366](https://github.com/decopa-eng/eRKVision/actions/runs/51871985366). Checks exact source artifact metadata and both SHA256 values, extracts the verified member set, provisions exact SDK tools/stock AAR, then compiles in network namespace from extracted source with exact patch. Requires previous four native hashes and relink from unchanged JNI object/static archives, same stripped ELF bytes. Explicit FFmpeg abbreviated revision supplied in absence of Git metadata; compatibility remains under test. No final distribution or object archive delivered. Pinned FFmpeg RELEASE is 6.0.2, exact commit committer date 2025-12-03 (not 2023); this corrects the earlier source-era shorthand. CI active; no new success inferred. Security review, durable source/relink availability and product integration remain open.
