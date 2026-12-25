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
test "$(git -C harness rev-parse HEAD)" = b5e843c5498ca0adde27689eb98186632e639cfa
test "$(git -C harness hash-object ci/audit-truehd-native-abis.sh)" = "$(git -C harness rev-parse HEAD:ci/audit-truehd-native-abis.sh)"
bash -n harness/ci/audit-truehd-native-abis.sh
bash harness/ci/audit-truehd-native-abis.sh
work="$RUNNER_TEMP/truehd-native-abi-audit"
lib="$work/candidate/x86_64.so"
test -s "$lib"
# Publish the actual digest before enforcing equality so failures are diagnosable.
sha256sum "$lib" | tee evidence/rebuilt-native.sha256
python3 - <<'PY'
import json
from pathlib import Path
report=json.loads(Path("evidence/abi-audit.json").read_text())
expected={
    "armeabi-v7a":"f78e69caf634cc379989f50961823ea8f27d5bc99dc06b99b97913c473673df2",
    "arm64-v8a":"21d4e84597e770c66a8d7c2e1deadde7b16177ec2b697cb0e2cd0d468ad1af00",
    "x86":"1c0c7b7b17b59ec28c57a0e1b90d9938efe8644e88dea7dda5c913a9de780bd1",
    "x86_64":"e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8",
}
actual={r["abi"]:r["candidate_sha256"] for r in report["rows"]}
print("Previous audited hashes:",json.dumps(expected,sort_keys=True))
print("Rebuilt audited hashes:",json.dumps(actual,sort_keys=True))
assert len(report["rows"])==4 and actual==expected,"Native byte reproduction gate failed"
assert report["stock_aar_sha256"]=="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"
print("PASS exact four audited native hashes reproduced")
PY
test "$(sha256sum "$lib" | cut -d' ' -f1)" = e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8
url='https://repo.maven.apache.org/maven2/org/jellyfin/media3/media3-ffmpeg-decoder/1.9.0%2B1/media3-ffmpeg-decoder-1.9.0%2B1.aar'
curl --fail --silent --show-error --retry 3 --proto '=https' "$url.sha1" -o "$work/stock.sha1"
python3 - "$work" "$lib" "$root" <<'PY'
import hashlib,json,re,sys,zipfile
from pathlib import Path
work,lib,root=map(Path,sys.argv[1:])
def sha(data): return hashlib.sha256(data).hexdigest()
stock=work/'stock.aar'
published=(work/'stock.sha1').read_text().strip()
assert re.fullmatch(r'[a-fA-F0-9]{40}',published)
assert hashlib.sha1(stock.read_bytes()).hexdigest()==published.lower()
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
            ffmpeg='37c90f55d8b6c3948c79449b04755527b4ae1351',
            publisher='af9ee4e26b2045e3ea6f2ebf4a18ac8ebfeae396',
            stock_aar_sha256=sha(stock.read_bytes()),candidate_aar_sha256=sha(output.read_bytes()),
            stock_native_sha256=sha(previous),candidate_native_sha256=sha(lib.read_bytes()),
            changed_entries=[name],audited_native_sha256='e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8',scope='test-only exact audited x86_64 native bytes, no production release or signature claim')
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
