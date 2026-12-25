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
