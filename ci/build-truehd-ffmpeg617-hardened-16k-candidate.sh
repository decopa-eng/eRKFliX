#!/usr/bin/env bash
# Rebuild only the exact audited 16KiB x86_64 candidate. Fail closed on any byte difference.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
test "$(git -C project rev-parse HEAD)" = b71b00799f672b4e72a285d4a47a9164fc9d81d2
root="$PWD"
# Reuse the exact successful four-ABI recipe, including its clean sequence,
# work directory, decoder flags, toolchain and linker options.
test "$(git -C harness rev-parse HEAD)" = 7d0201da37d8f12d24ce1a439ed0011a39974090
test "$(git -C harness hash-object ci/audit-truehd-ffmpeg617-hardened-abis.sh)" = "$(git -C harness rev-parse HEAD:ci/audit-truehd-ffmpeg617-hardened-abis.sh)"
bash -n harness/ci/audit-truehd-ffmpeg617-hardened-abis.sh
bash harness/ci/audit-truehd-ffmpeg617-hardened-abis.sh
work="$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
lib="$work/candidate/x86_64.so"
test -s "$lib"
# Publish the actual digest before enforcing equality so failures are diagnosable.
sha256sum "$lib" | tee evidence/rebuilt-native.sha256
python3 - <<'PY'
import json
from pathlib import Path
report=json.loads(Path("evidence/abi-audit.json").read_text())
expected={
    "armeabi-v7a":"68846c4cbbb1c33b73a54a96e675b35fbc61c15d573750e06b59549c7ea7a4ab",
    "arm64-v8a":"d7d3bb1f13c302e65641f1452268ce4bf2d767d25f35cbf9accc4bab2607905c",
    "x86":"854d6aa3ad000fe23e087743611f2f76d5daaf340f4b02034bbcd91d75d7518c",
    "x86_64":"835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771",
}
actual={r["abi"]:r["candidate_sha256"] for r in report["rows"]}
print("Previous audited hashes:",json.dumps(expected,sort_keys=True))
print("Rebuilt audited hashes:",json.dumps(actual,sort_keys=True))
assert len(report["rows"])==4 and actual==expected,"Native byte reproduction gate failed"
assert report["ffmpeg"]=="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
assert report["hardened_patch_sha256"]=="1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1"
assert report["hardened_source_sha256"]=="a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8"
assert report["stock_aar_sha256"]=="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"
print("PASS exact four audited native hashes reproduced")
PY
test "$(sha256sum "$lib" | cut -d' ' -f1)" = 835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771
python3 - "$work" "$lib" "$root" <<'PY'
import hashlib,json,re,sys,zipfile
from pathlib import Path
work,lib,root=map(Path,sys.argv[1:])
def sha(data): return hashlib.sha256(data).hexdigest()
stock=work/'stock.aar'
assert sha(stock.read_bytes())=='dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181'
name='jni/x86_64/libffmpegJNI.so'
output=work/'candidate.aar'
with zipfile.ZipFile(stock) as original, zipfile.ZipFile(output,'w') as candidate:
    assert len(original.namelist())==len(set(original.namelist()))
    assert name in original.namelist() and 'classes.jar' in original.namelist()
    previous=original.read(name)
    for entry in original.infolist():
        candidate.writestr(entry,lib.read_bytes() if entry.filename==name else original.read(entry))
with zipfile.ZipFile(stock) as original, zipfile.ZipFile(output) as candidate:
    assert original.namelist()==candidate.namelist()
    assert [n for n in original.namelist() if original.read(n)!=candidate.read(n)]==[name]
    assert candidate.read(name)==lib.read_bytes()
report=dict(media='7cc1056f840ce226598d3b990d4a6f7cd17e2831',
            ffmpeg='64f08760e20e4b48b5278f1cc1f8829f3c198f5c',
            publisher='af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396',
            stock_aar_sha256=sha(stock.read_bytes()),candidate_aar_sha256=sha(output.read_bytes()),
            stock_native_sha256=sha(previous),candidate_native_sha256=sha(lib.read_bytes()),
            changed_entries=[name],audited_native_sha256='835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771',scope='test-only exact audited x86_64 native bytes, no production release or signature claim')
(root/'evidence/native-binding.json').write_text(json.dumps(report,indent=2)+'\n')
# Edit only the disposable test checkout. Never substitute a production dependency.
gradle=root/'project/upstream/ephyra/player/local/build.gradle.kts'
s=gradle.read_text()
anchor='    androidTestImplementation(libs.media3.ffmpeg.decoder)'
assert s.count(anchor)==1
s=s.replace(anchor,'    androidTestImplementation(files("'+str(output)+'"))')
s+='\n// Diagnostic only: retain exact candidate ELF bytes for APK hash binding.\nandroid { packaging { jniLibs { keepDebugSymbols += "**/libffmpegJNI.so" } } }\n'
gradle.write_text(s)
print('PASS only test AAR x86_64 JNI entry replaced; original Java classes retained')
PY
git -C project diff --check
test "$(git -C project diff --name-only)" = upstream/ephyra/player/local/build.gradle.kts
python3 - <<'PY'
from pathlib import Path
p=Path("project/upstream/ephyra/player/local/src/androidTest/java/dev/jdtech/jellyfin/player/local/engine/LocalAudioCodecMatrixInstrumentedTest.kt")
s=p.read_text()
assert s.count("ffmpegLavc60.3.100-truehd")==1
p.write_text(s.replace("ffmpegLavc60.3.100-truehd","ffmpegLavc60.31.102-truehd"))
PY
git -C project diff --check
git -C project diff --name-only | LC_ALL=C sort > evidence/disposable-delta.txt
printf '%s\n' upstream/ephyra/player/local/build.gradle.kts upstream/ephyra/player/local/src/androidTest/java/dev/jdtech/jellyfin/player/local/engine/LocalAudioCodecMatrixInstrumentedTest.kt | LC_ALL=C sort | diff -u - evidence/disposable-delta.txt

test_path=upstream/ephyra/player/local/src/androidTest/java/dev/jdtech/jellyfin/player/local/engine/FfmpegJniBoundaryInstrumentedTest.kt
test ! -e "project/$test_path"
test "$(git -C experiment hash-object ci/fixtures/FfmpegJniBoundaryInstrumentedTest.kt)" = 0dc30b8f48519822ad843ed144368de309b8dfaa
cp experiment/ci/fixtures/FfmpegJniBoundaryInstrumentedTest.kt "project/$test_path"
cmp experiment/ci/fixtures/FfmpegJniBoundaryInstrumentedTest.kt "project/$test_path"
git -C project ls-files --others --exclude-standard | grep -Fx "$test_path"
