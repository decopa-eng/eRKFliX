#!/usr/bin/env bash
# Isolated four-ABI ELF and JNI contract audit. No production substitution or binary publication.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
root="$PWD"
mkdir -p evidence "$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
work="$RUNNER_TEMP/truehd-ffmpeg617-hardened-abi-audit"
test ! -e "$work/media" && test ! -e "$work/ffmpeg"
# Acquire and validate the exact stock dependency before expensive native work.
# Reuse Gradle's previously downloaded artifact only when its full digest matches.
python3 - "$work/stock.aar" <<'PY'
import hashlib, pathlib, shutil, sys
root=pathlib.Path.home()/".gradle/caches/modules-2/files-2.1/org.jellyfin.media3/media3-ffmpeg-decoder/1.9.0+1"
expected="dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181"
matches=[p for p in root.glob("*/media3-ffmpeg-decoder-1.9.0+1.aar") if p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==expected]
if matches:
    shutil.copyfile(sorted(matches)[0],sys.argv[1])
    print("PASS exact stock AAR from existing Gradle cache")
PY
if [ ! -s "$work/stock.aar" ]; then
  url='https://repo.maven.apache.org/maven2/org/jellyfin/media3/media3-ffmpeg-decoder/1.9.0%2B1/media3-ffmpeg-decoder-1.9.0%2B1.aar'
  curl --fail --silent --show-error --retry 2 --retry-max-time 120 --max-time 90 --proto '=https' "$url" -o "$work/stock.aar"
fi
echo "dfc726c8bc9d9db02e15b160f886a03bdd6dd51e88ba2de89aa74caf5e8cd181  $work/stock.aar" | sha256sum -c -
sha256sum "$work/stock.aar" > evidence/stock-aar.sha256
fetch_exact() {
  git init "$1"
  git -C "$1" fetch --depth=1 --no-tags "$2" "$3"
  git -C "$1" checkout --detach FETCH_HEAD
  test "$(git -C "$1" rev-parse HEAD)" = "$3"
}
fetch_exact "$work/media" https://github.com/androidx/media.git 7cc1056f840ce226598d3b990d4a6f7cd17e2831
fetch_exact "$work/ffmpeg" https://github.com/FFmpeg/FFmpeg.git 64f08760e20e4b48b5278f1cc1f8829f3c198f5c
jni="$work/media/libraries/decoder_ffmpeg/src/main/jni"
test "$(git hash-object "$jni/ffmpeg_jni.cc")" = 43ecf04edce92d162a74318fa1ce31ff0c5df67b
test "$(git hash-object "$work/ffmpeg/libavcodec/mlpdec.c")" = cc425f96018f92b51ee460dadf8b391a4e31dead
test "$(cat "$work/ffmpeg/RELEASE")" = 6.1.7
test "$(git hash-object "$work/ffmpeg/libavcodec/version.h")" = 1cf965139144df9fb5b0d4a7083f9c661a1ce544
test "$(git hash-object "$work/ffmpeg/libavcodec/version_major.h")" = b9164fe5c628d60449f42c13fd2eaf7abb13b503
python3 - "$jni/ffmpeg_jni.cc" <<'PY'
from pathlib import Path
import sys
p=Path(sys.argv[1])
s=p.read_text()
def replace(old,new):
    global s
    assert s.count(old)==1,old
    s=s.replace(old,new)
# The pinned FFmpeg's read_major_sync uses the predeclared stereo count for
# a stereo TrueHD substream. Only seed known stereo, not unknown or surround.
replace('  context->err_recognition = AV_EF_IGNORE_ERR;',
'''  if (context->codec_id == AV_CODEC_ID_TRUEHD && rawChannelCount == 2) {
    av_channel_layout_default(&context->ch_layout, 2);
  }
  context->err_recognition = AV_EF_IGNORE_ERR;''')
# Keep the upstream TrueHD recreate workaround, but preserve the known
# channel count before releasing the old context. No general flush change.
replace('    releaseContext(context);\n    const AVCodec* codec = avcodec_find_decoder(codecId);',
'''    const int previousChannelCount = context->ch_layout.nb_channels;
    releaseContext(context);
    const AVCodec* codec = avcodec_find_decoder(codecId);''')
replace('/* rawChannelCount= */ -1);','/* rawChannelCount= */ previousChannelCount);')
p.write_text(s)
PY
git -C "$work/media" diff --check
test "$(git -C "$work/media" diff --name-only)" = libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc
git -C "$work/media" diff > evidence/truehd-candidate.patch
test "$(sha256sum evidence/truehd-candidate.patch | cut -d' ' -f1)" = e2db546ff9d6e038632e6669a74ead55dd1f6fb0afaf7368a57a6cbf5757f7c2
test "$(git -C harness hash-object ci/harden-truehd-ffmpeg617-jni.py)" = 702a7f8389c7c8a260804b20c61e0b3dc01d2ed2
python3 harness/ci/harden-truehd-ffmpeg617-jni.py "$jni/ffmpeg_jni.cc"
git -C "$work/media" diff --check
test "$(git -C "$work/media" diff --name-only)" = libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc
git -C "$work/media" diff > evidence/truehd-jni-boundary.patch
echo "1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1  evidence/truehd-jni-boundary.patch" | sha256sum -c -
echo "a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8  $jni/ffmpeg_jni.cc" | sha256sum -c -
sha256sum "$jni/ffmpeg_jni.cc" > evidence/hardened-source.sha256
ndk="$ANDROID_HOME/ndk/26.1.10909125"
cmake="$ANDROID_HOME/cmake/3.22.1/bin/cmake"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install 'ndk;26.1.10909125' 'cmake;3.22.1'
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$toolchain/clang" --version > evidence/native-toolchain.txt
"$cmake" --version >> evidence/native-toolchain.txt
# Keep the publisher's per-ABI FFmpeg settings, API level and decoder set.
test "$(git -C "$work/media" hash-object libraries/decoder_ffmpeg/src/main/jni/build_ffmpeg.sh)" = "$(git -C "$work/media" rev-parse HEAD:libraries/decoder_ffmpeg/src/main/jni/build_ffmpeg.sh)"
ln -s "$work/ffmpeg" "$jni/ffmpeg"
bash "$jni/build_ffmpeg.sh" "$(dirname "$jni")" "$ndk" linux-x86_64 23 flac alac pcm_mulaw pcm_alaw mp3 aac ac3 eac3 dca mlp truehd
# Stock dependency already acquired and hash checked before native build.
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
  "$toolchain/llvm-strip" --strip-unneeded "$lib"
  cp "$lib" "$work/candidate/$abi.so"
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
(evidence/'abi-audit.json').write_text(json.dumps(dict(rows=rows,ffmpeg='64f08760e20e4b48b5278f1cc1f8829f3c198f5c',media='7cc1056f840ce226598d3b990d4a6f7cd17e2831',prior_runtime_x86_64_sha256='8e8961b44023cc76947d9a2826d8225e5456b2076cddce7e07f2c0a42bdbac9a',hardened_patch_sha256='1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1',hardened_source_sha256='a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8',security_admission='OPEN',stock_aar_sha256=digest(work/'stock.aar'),limits='four cross-compiled ELF files; no package, runtime, source reproducibility or licensing admission'),indent=2)+'\n')
old={'armeabi-v7a':('f7df1cc54bebf2bc64f6940c85811243eb2ab7769436c9d22049b79adf5aadcb',1367988),'arm64-v8a':('d3cb99dc05bd23d3afe80d9ae303d0e9109fcbeae293dd55ea69f49513cb596a',1469760),'x86':('2f48f12f1b421dfeed1d239aaf8b8852fe4e70aa70bb392a2a8aa181e995da30',1482324),'x86_64':('34159e62e4a7aeb2203a24017b872343e6ae8f2a90ba0ca102c62b4685335863',1572048)}
comparison=[]
for r in rows:
    prior_hash,prior_bytes=old[r['abi']]
    assert r['candidate_sha256']!=prior_hash, 'Unexpected unchanged hardened native identity'
    comparison.append(dict(abi=r['abi'],prior_sha256=prior_hash,prior_bytes=prior_bytes,candidate_sha256=r['candidate_sha256'],candidate_bytes=r['candidate_bytes'],delta_bytes=r['candidate_bytes']-prior_bytes))
(evidence/'hardened-footprint.json').write_text(json.dumps(dict(rows=comparison,limits='stripped native byte comparison only; not RAM, CPU or APK overhead'),indent=2)+'\n')
print('PASS four-ABI isolated hardened native static audit')
PY
