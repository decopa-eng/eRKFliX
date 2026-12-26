#!/usr/bin/env bash
# Archive-derived four-ABI native rebuild and relink check. Evidence only.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
root="$PWD"
# Reproduce the exact runtime-qualified hardened path. The alternate path
# reproduces the older static archive hashes but changes final ELF bytes.
# The verifier binds all 16 observed hardened-path inputs, not just the output.
mkdir -p evidence "$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
work="$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
test ! -e "$work/media" && test ! -e "$work/ffmpeg"
# Only use the verified archived source bytes. Toolchain was provisioned before entering this script.
test -f "$RUNNER_TEMP/truehd-source-extracted/source/media/libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc"
mv "$RUNNER_TEMP/truehd-source-extracted/source/media" "$work/media"
mv "$RUNNER_TEMP/truehd-source-extracted/source/ffmpeg" "$work/ffmpeg"
jni="$work/media/libraries/decoder_ffmpeg/src/main/jni"
test "$(git hash-object "$jni/ffmpeg_jni.cc")" = 43ecf04edce92d162a74318fa1ce31ff0c5df67b
test "$(git hash-object "$work/ffmpeg/libavcodec/mlpdec.c")" = cc425f96018f92b51ee460dadf8b391a4e31dead
test "$(cat "$work/ffmpeg/RELEASE")" = 6.1.7
test "$(git hash-object "$work/ffmpeg/libavcodec/version.h")" = 1cf965139144df9fb5b0d4a7083f9c661a1ce544
test "$(git hash-object "$work/ffmpeg/libavcodec/version_major.h")" = b9164fe5c628d60449f42c13fd2eaf7abb13b503
materials="$RUNNER_TEMP/truehd-source-extracted/materials"
patch="$materials/truehd-jni-boundary.patch"
test "$(sha256sum "$materials/truehd-candidate.patch" | cut -d' ' -f1)" = e2db546ff9d6e038632e6669a74ead55dd1f6fb0afaf7368a57a6cbf5757f7c2
test "$(git hash-object "$materials/harden-truehd-ffmpeg617-jni.py")" = 702a7f8389c7c8a260804b20c61e0b3dc01d2ed2
test "$(git hash-object "$materials/audit-truehd-ffmpeg617-hardened-abis.sh")" = be3b24ec530d4350fb83149de2a615b831c5dbb0
test "$(sha256sum "$patch" | cut -d' ' -f1)" = 1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1
(cd "$work/media" && git apply --check "$patch" && git apply "$patch")
test "$(sha256sum "$jni/ffmpeg_jni.cc" | cut -d' ' -f1)" = a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8
sha256sum "$jni/ffmpeg_jni.cc" > evidence/hardened-source.sha256
# Restore the one documented checkout conversion (test reference only).
python3 - "$work/ffmpeg/tests/ref/fate/sub-scc" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])
s=p.read_bytes()
assert b'\r\n' not in s
p.write_bytes(s.replace(b'\n',b'\r\n'))
PY
cp "$patch" evidence/truehd-jni-boundary.patch
cp "$materials/truehd-candidate.patch" evidence/truehd-candidate.patch
# FFmpeg version.sh normally reads shallow Git metadata. Supply the exact
# abbreviated pinned revision when using a source archive without .git.
export revision=64f0876
ndk="$ANDROID_HOME/ndk/26.1.10909125"
cmake="$ANDROID_HOME/cmake/3.22.1/bin/cmake"
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
test -x "$cmake" && test -x "$toolchain/clang"
"$toolchain/clang" --version > evidence/native-toolchain.txt
"$cmake" --version >> evidence/native-toolchain.txt
# Keep the publisher's per-ABI FFmpeg settings, API level and decoder set.
test -f "$jni/build_ffmpeg.sh"
ln -s "$work/ffmpeg" "$jni/ffmpeg"
bash "$jni/build_ffmpeg.sh" "$(dirname "$jni")" "$ndk" linux-x86_64 23 flac alac pcm_mulaw pcm_alaw mp3 aac ac3 eac3 dca mlp truehd
cp "$RUNNER_TEMP/truehd-stock.aar" "$work/stock.aar"
test "$(sha256sum "$work/stock.aar" | cut -d' ' -f1)" = dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181
mkdir -p "$work/stock" "$work/candidate"
for abi in armeabi-v7a arm64-v8a x86 x86_64; do
  # Keep upstream max-page-size flag; explicitly include common-page-size on
  # 64-bit NDK r26 targets as recommended by the Android 16KiB guide.
  flags=()
  if [[ "$abi" = arm64-v8a || "$abi" = x86_64 ]]; then
    flags+=("-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,common-page-size=16384")
  fi
  "$cmake" -S "$jni" -B "$work/jni-$abi" -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-23 -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release "${flags[@]}"
  "$cmake" --build "$work/jni-$abi" --parallel 2
  lib="$work/jni-$abi/libffmpegJNI.so"
  test -s "$lib"
  "$toolchain/llvm-nm" --defined-only --format=posix "$lib" > "evidence/$abi-prestrip.nm"
  for archive in avcodec avutil swresample; do
    "$toolchain/llvm-ar" t "$work/ffmpeg/android-libs/$abi/lib$archive.a" > "evidence/$abi-$archive.members"
  done
  "$toolchain/llvm-strip" --strip-unneeded "$lib"
  cp "$lib" "$work/candidate/$abi.so"
  # Capture actual input object/archive identities, and relink without recompiling.
  obj="$work/jni-$abi/CMakeFiles/ffmpegJNI.dir/ffmpeg_jni.cc.o"
  test -s "$obj"
  sha256sum "$obj" "$work/ffmpeg/android-libs/$abi/"lib{avcodec,avutil,swresample}.a > "evidence/$abi-link-inputs.sha256"
  rm "$lib"
  "$cmake" --build "$work/jni-$abi" --parallel 2 | tee "evidence/$abi-relink.txt"
  sha256sum -c "evidence/$abi-link-inputs.sha256"
  grep -Fx "[1/1] Linking CXX shared library libffmpegJNI.so" "evidence/$abi-relink.txt"
  "$toolchain/llvm-strip" --strip-unneeded "$lib"
  cmp "$lib" "$work/candidate/$abi.so"
  echo "PASS $abi relink from unchanged native object and static archives"
  unzip -p "$work/stock.aar" "jni/$abi/libffmpegJNI.so" > "$work/stock/$abi.so"
  test -s "$work/stock/$abi.so"
  for kind in stock candidate; do
    "$toolchain/llvm-readelf" -h -l -d "$work/$kind/$abi.so" > "evidence/$kind-$abi.elf.txt"
    "$toolchain/llvm-nm" -D --defined-only "$work/$kind/$abi.so" > "evidence/$kind-$abi.symbols.txt"
  done
done
python3 - "$work" "$root" <<'PY'
import hashlib,json,re,struct,sys,zipfile
from pathlib import Path
work,root=map(Path,sys.argv[1:])
evidence=root/'evidence'
def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def elf(path,expected_class,expected_machine,require_16k):
    b=path.read_bytes()
    assert b[:4]==b'\x7fELF' and b[4]==expected_class and b[5]==1
    fmt='<HHIQQQIHHHHHH' if expected_class==2 else '<HHIIIIIHHHHHH'
    h=struct.unpack_from(fmt,b,16)
    assert h[0]==3 and h[1]==expected_machine
    phoff,phsize,phnum=h[4],h[8],h[9]
    assert phnum>0 and phoff+phsize*phnum<=len(b)
    loads=[]
    for i in range(phnum):
        p=struct.unpack_from('<IIQQQQQQ' if expected_class==2 else '<IIIIIIII',b,phoff+i*phsize)
        if p[0]!=1: continue
        if expected_class==2: _,flags,offset,va,_,filesz,memsz,align=p
        else: _,offset,va,_,filesz,memsz,flags,align=p
        assert offset+filesz<=len(b) and memsz>=filesz
        assert align>0 and align&(align-1)==0 and offset%align==va%align
        if require_16k: assert align>=16384 and offset%16384==va%16384,(path.name,p)
        assert not (flags&1 and flags&2),'Writable executable segment'
        loads.append(dict(offset=offset,vaddr=va,alignment=align,flags=flags))
    assert loads
    return loads
def exports(kind,abi):
    text=(evidence/f'{kind}-{abi}.symbols.txt').read_text()
    return sorted({line.split()[-1] for line in text.splitlines() if line.split() and re.match(r'^(Java_|JNI_On)',line.split()[-1])})
def dependencies(kind,abi):
    return sorted(re.findall(r'\(NEEDED\).*?\[([^]]+)\]',(evidence/f'{kind}-{abi}.elf.txt').read_text()))
rows=[]
for abi,cls,machine in [('armeabi-v7a',1,40),('arm64-v8a',2,183),('x86',1,3),('x86_64',2,62)]:
    stock,candidate=(work/k/f'{abi}.so' for k in ('stock','candidate'))
    sp,cp=elf(stock,cls,machine,False),elf(candidate,cls,machine,True)
    se,ce=exports('stock',abi),exports('candidate',abi)
    sd,cd=dependencies('stock',abi),dependencies('candidate',abi)
    assert len(se)==10 and se==ce,(abi,se,ce)
    assert cd==sd and 'libc++_shared.so' not in cd,(abi,sd,cd)
    rows.append(dict(abi=abi,elf_class=cls,machine=machine,stock_sha256=digest(stock),candidate_sha256=digest(candidate),stock_bytes=stock.stat().st_size,candidate_bytes=candidate.stat().st_size,stock_loads=sp,candidate_loads=cp,jni_exports=ce,needed=cd))
    print(f'PASS {abi} JNI contract, ELF class/machine and required segment alignment')
with zipfile.ZipFile(work/'stock.aar') as z:
    assert set(n for n in z.namelist() if n.startswith('jni/') and n.endswith('.so'))=={f'jni/{r["abi"]}/libffmpegJNI.so' for r in rows}
(evidence/'abi-audit.json').write_text(json.dumps(dict(rows=rows,stock_aar_sha256=digest(work/'stock.aar'),limits='four cross-compiled ELF files; no package, runtime, source reproducibility or licensing admission'),indent=2)+'\n')
print('PASS four-ABI isolated native static audit')
PY

python3 - <<'PY'
import json
from pathlib import Path
p=Path("evidence/abi-audit.json")
report=json.loads(p.read_text())
expected={
 "armeabi-v7a":"68846c4cbbb1c33b73a54a96e675b35fbc61c15d573750e06b59549c7ea7a4ab",
 "arm64-v8a":"d7d3bb1f13c302e65641f1452268ce4bf2d767d25f35cbf9accc4bab2607905c",
 "x86":"854d6aa3ad000fe23e087743611f2f76d5daaf340f4b02034bbcd91d75d7518c",
 "x86_64":"835730b79354fd4b8298dd56aaceb5ae108fca237084810b5c10d8af96dad771",
}
actual={r["abi"]:r["candidate_sha256"] for r in report["rows"]}
print("Expected prior audited hashes:",json.dumps(expected,sort_keys=True))
print("Archive-derived hashes:",json.dumps(actual,sort_keys=True))
assert actual==expected,"Archive-derived native reproduction mismatch"
report["source_archive_sha256"]="e0bf963f27d7a4c66bdabca28a44e9e8105d171fc93a983f2ea20e4207f8d82f"
report["relinked_all_four"]=True
report["hardened_patch_sha256"]="1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1"
report["hardened_source_sha256"]="a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8"
report["security_admission"]="OPEN"
report["ffmpeg"]="64f08760e20e4b48b5278f1cc1f8829f3c198f5c"
report["limits"]="archive-derived native rebuild/relink with pre-provisioned tools and stock AAR; no final application, permanent distribution, security or license acceptance"
Path("evidence/archive-rebuild.json").write_text(json.dumps(report,indent=2)+"\n")
print("PASS exact archive-derived four-ABI native rebuild and relink")
PY

python3 harness/ci/verify-truehd-ffmpeg617-hardened-linked-scope.py evidence
