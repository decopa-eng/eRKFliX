# Hardened FFmpeg 6.1.7 source recovery

Status: isolated engineering candidate; security, license, distribution and product admission OPEN.

The original staged source-material archive is about 469 MB. Its temporary Actions ZIP is not the durable source of truth. The source-recovery gate uses pinned original Git trees, the historical staging recipe and a retained receipt from the successful archive-derived rebuild. This avoids storing a large redundant archive in the application repository, but does **not** guarantee upstream availability or meet final corresponding-source distribution obligations on its own.

## Exact inputs

| Input | Immutable identity |
|---|---|
| Publisher | af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396 |
| Media3 | 7cc1056f840ce226598d3b990d4a6f7cd17e2831 |
| FFmpeg | 64f08760e20e4b48b5278f1cc1f8829f3c198f5c |
| Staging recipe checkout | b7a20edcc89e055c942697222befa316e24737b1 |
| Staging script Git blob | abf025561e06bff4040f36c02c47017903616282 |
| Expected inner tar.gz SHA256 | e0bf963f27d7a4c66bdabca28a44e9e8105d171fc93a983f2ea20e4207f8d82f |
| Expected canonical source blobs / total members | 14681 / 14688 |
| Historical native rebuild recipe checkout | 9578984e5abe9a389735b35c008d3f4c781a9f8f |
| Native rebuild script Git blob | 9706e27750d4724995713c2fc15b84a03a4a3a3c |
| Stock AAR SHA256 | dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181 |

## Recover source on Linux x86-64

Use a disposable Ubuntu 24.04 environment with Git and Python 3, sufficient local storage and network access to the three public upstream Git repositories. From a clean temporary directory:

```bash
set -euo pipefail
git init harness
git -C harness fetch --depth=1 --no-tags https://github.com/decopa-eng/eRKVision.git 8d407d48a7edacee412d45e938c63d5b1173df43
git -C harness checkout --detach FETCH_HEAD
git init history
git -C history fetch --depth=1 --no-tags https://github.com/decopa-eng/eRKVision.git b7a20edcc89e055c942697222befa316e24737b1
git -C history checkout --detach FETCH_HEAD
test "$(git -C history hash-object ci/stage-truehd-ffmpeg617-hardened-source-material.py)" = abf025561e06bff4040f36c02c47017903616282
export RUNNER_TEMP="$(mktemp -d)"
export CI=true RUNNER_OS=Linux
python3 history/ci/stage-truehd-ffmpeg617-hardened-source-material.py
python3 harness/ci/verify-truehd-ffmpeg617-source-recovery.py \
  evidence/truehd-ffmpeg617-hardened-source-material.tar.gz \
  evidence/source-material.json receipt/source-recovery.json
```

The hosted workflow runs the final comparison in an isolated network namespace. The local command above has the same comparison predicates but does not itself disable networking. Retain the output tar.gz and its receipt if needed. A digest mismatch is a hard failure; do not silently change the expected digest or substitute a different source version. Python/zlib/Git behavior can affect deterministic archive reproduction. The original outer Actions ZIP is not the reconstruction target.

## Native material boundary

The source archive contains the original trees, license texts, original TrueHD patch, combined JNI hardening patch and build intent. Apply the combined patch alone to original Media3, or use the original patch followed by the hardener, not both patches consecutively.

The successful historical native rebuild uses NDK 26.1.10909125, CMake 3.22.1, Android API 23 and the exact stock AAR listed above. Its expected native outputs and sixteen input hashes are retained in `ffmpeg617-retained/17890327044.zip` relative to the evidence directory. The original rebuild was path-sensitive: preserve the qualified runner directory and compare all sixteen input hashes and all four stripped output hashes, not only the output. The archive-derived rebuild script expects a prepared `$RUNNER_TEMP/truehd-source-extracted` and stock AAR. Do not treat hash receipts as actual relinkable files.

A portable relink object bundle, final corresponding-source and notice reconciliation, independent availability and production distribution acceptance remain outstanding. No native library or APK is authorized for distribution by this guide.

## Relocated link-only material qualification

The dedicated [workflow](../../.github/workflows/truehd-ffmpeg617-portable-relink.yml) reconstructs the exact inner source archive, provisions the pinned stock comparison input and Android toolchain, and runs the existing audited four-ABI build procedure. The new qualification script then:

1. Checks the actual sixteen JNI object/static archive hashes and four stripped ELF hashes against the historically qualified path.
2. Reads the actual CMake/Ninja link command for each ABI, removes only the shell wrapper, maps the four input paths to local package paths and the NDK root to an explicit placeholder. It does not guess linker flags or invoke a shell for relocated linking.
3. Creates a temporary tar.gz containing the sixteen link inputs and a manifest; verifies its exact 17-member inventory and extracts it into another directory.
4. Renames the original build directory so the original paths are unavailable, and attempts a link-only invocation and stripping from the relocated package with networking isolated. Each stripped output must match the historical SHA256 and all inputs must remain unchanged.
5. Rejects altered input hashes, output hashes, ABI inventory, false admission, compile-source and response-file arguments and a mutated object.

Run through GitHub Actions **Hardened FFmpeg portable relink material qualification** on the trusted main branch. A verifier script change triggers the job; workflow-only changes can be tested via workflow_dispatch without unnecessarily rebuilding on a documentation/retention-policy-only update. Upload scope is restricted to text evidence (JSON, digests, inventory, text and the two known patches), not the temporary binary material or the large source archive. No release asset is created.

This gate is an engineering experiment, not a finished distributable package. The temporary object archive requires the exact external NDK; its manifest is not a substitute for the actual object files. Durable object/source availability and final complete corresponding-source, license and notice reconciliation remain required before distribution. Do not redistribute isolated objects on the basis of a successful link-only test alone. See the execution-plan checkpoint for the actual run result.

## Publisher metadata and NDK runtime provenance

The upstream Maven component `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1` declares GPLv3 in its [published POM](https://central.sonatype.com/artifact/org.jellyfin.media3/media3-ffmpeg-decoder/1.9.0%2B1), while the isolated FFmpeg configuration reports LGPL 2.1 or later. These statements concern different components and do not settle the final combined-work license. The historical build explicitly selects `ANDROID_STL=c++_static`; absence of a dynamic libc++ dependency is not absence of C++ runtime code. See [Android NDK C++ support](https://developer.android.com/ndk/guides/cpp-support) for runtime choices and LLVM licensing context.

The [runtime notice inventory workflow](../../.github/workflows/truehd-ffmpeg617-runtime-notices.yml) downloads the required exact stock AAR and published POM for the pinned version, probes optional Gradle module metadata (records HTTP 404 explicitly; if present, verifies its AAR hashes against the accepted artifact), and checks installed NDK revision and driver/linker/strip hashes against the retained portable link recipe. It invokes the exact driver in dry-run mode (`-###`) in a network namespace with placeholder link input paths. No compiler or linker subprocess is intended to execute. Dry-run arguments and named NDK runtime archives describe driver inputs, not the individual archive members actually extracted by the historical linker. Historical defined-symbol hints are recorded separately; they do not prove full component-level reachability or notice coverage.

Distribution still requires the actual recipient-facing notices and complete corresponding source for the exact distributed work, applicable runtime license/exception texts and a qualified source/object availability mechanism. A POM license declaration, compiler dry-run or notice hash is not legal acceptance. Consult the execution-plan checkpoint for actual CI results and any unresolved checks.
