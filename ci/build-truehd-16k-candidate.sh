#!/usr/bin/env bash
# Rebuild only the exact audited 16KiB x86_64 candidate. Fail closed on any byte difference.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
test "$(git -C project rev-parse HEAD)" = b71b00799f672b4e72a285d4a47a9164fc9d81d2
root="$PWD"
mkdir -p evidence "$RUNNER_TEMP/truehd-native-candidate"
work="$RUNNER_TEMP/truehd-native-candidate"
test ! -e "$work/media" && test ! -e "$work/ffmpeg"
fetch_exact() {
  git init "$1"
  git -C "$1" fetch --depth=1 --no-tags "$2" "$3"
  git -C "$1" checkout --detach FETCH_HEAD
  test "$(git -C "$1" rev-parse HEAD)" = "$3"
}
fetch_exact "$work/media" https://github.com/androidx/media.git 7cc1056f840ce226598d3b990d4a6f7cd17e2831
fetch_exact "$work/ffmpeg" https://github.com/FFmpeg/FFmpeg.git 37c90f55d8b6c3948c79449b04755527b4ae1351
jni="$work/media/libraries/decoder_ffmpeg/src/main/jni"
test "$(git hash-object "$jni/ffmpeg_jni.cc")" = 43ecf04edce92d162a74318fa1ce31ff0c5df67b
test "$(git hash-object "$work/ffmpeg/libavcodec/mlpdec.c")" = 0ee1f0982c63da215e879d46cb1e837809170b97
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
ndk="$ANDROID_HOME/ndk/26.1.10909125"
cmake="$ANDROID_HOME/cmake/3.22.1/bin/cmake"
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install 'ndk;26.1.10909125' 'cmake;3.22.1'
toolchain="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
"$toolchain/clang" --version > evidence/native-toolchain.txt
"$cmake" --version >> evidence/native-toolchain.txt
# Same x86_64 API23 configuration and decoder set as the pinned publisher
# build.sh and Media3 build_ffmpeg.sh; no unrelated ABI builds.
(
  cd "$work/ffmpeg"
  ./configure --libdir=android-libs/x86_64 --arch=x86_64 --cpu=x86-64 \
    --cross-prefix="$toolchain/x86_64-linux-android23-" \
    --nm="$toolchain/llvm-nm" --ar="$toolchain/llvm-ar" \
    --ranlib="$toolchain/llvm-ranlib" --strip="$toolchain/llvm-strip" \
    --target-os=android --enable-static --disable-shared --disable-doc \
    --disable-programs --disable-everything --disable-avdevice --disable-avformat \
    --disable-swscale --disable-postproc --disable-avfilter --disable-symver \
    --enable-swresample --extra-ldexeflags=-pie --disable-v4l2-m2m --disable-vulkan \
    --disable-asm --enable-decoder=flac,alac,pcm_mulaw,pcm_alaw,mp3,aac,ac3,eac3,dca,mlp,truehd
  make -j2
  make install-libs
)
ln -s "$work/ffmpeg" "$jni/ffmpeg"
"$cmake" -S "$jni" -B "$work/jni-build" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=x86_64 -DANDROID_PLATFORM=android-23 -DANDROID_STL=c++_static \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,common-page-size=16384
"$cmake" --build "$work/jni-build" --parallel 2
lib="$work/jni-build/libffmpegJNI.so"
test -s "$lib"
"$toolchain/llvm-readelf" -h -l -d "$lib" > evidence/candidate-elf.txt
grep -q 'Advanced Micro Devices X86-64' evidence/candidate-elf.txt
"$toolchain/llvm-strip" --strip-unneeded "$lib"
test "$(sha256sum "$lib" | cut -d' ' -f1)" = e12ec42be009e78b816bf41393fb6181df1180f86ff3f6ba0f09a226aa2dcda8
# Official Maven artifact, same Java classes and same non-x86_64 entries.
url='https://repo.maven.apache.org/maven2/org/jellyfin/media3/media3-ffmpeg-decoder/1.9.0%2B1/media3-ffmpeg-decoder-1.9.0%2B1.aar'
curl --fail --silent --show-error --retry 3 --proto '=https' "$url" -o "$work/stock.aar"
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
