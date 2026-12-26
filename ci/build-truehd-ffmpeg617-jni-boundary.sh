#!/usr/bin/env bash
# Isolated FFmpeg 6.1.7 compatibility experiment. No production upgrade or security clearance.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
test "$(git -C project rev-parse HEAD)" = b71b00799f672b4e72a285d4a47a9164fc9d81d2
root="$PWD"
mkdir -p evidence "$RUNNER_TEMP/truehd-ffmpeg617-jni-boundary"
work="$RUNNER_TEMP/truehd-ffmpeg617-jni-boundary"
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
python3 experiment/ci/harden-truehd-ffmpeg617-jni.py "$jni/ffmpeg_jni.cc"
git -C "$work/media" diff --check
test "$(git -C "$work/media" diff --name-only)" = libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc
git -C "$work/media" diff > evidence/truehd-jni-boundary.patch
sha256sum evidence/truehd-jni-boundary.patch > evidence/truehd-jni-boundary.patch.sha256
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
  -DCMAKE_BUILD_TYPE=Release
"$cmake" --build "$work/jni-build" --parallel 2
lib="$work/jni-build/libffmpegJNI.so"
test -s "$lib"
"$toolchain/llvm-readelf" -h -l -d "$lib" > evidence/candidate-elf.txt
grep -q 'Advanced Micro Devices X86-64' evidence/candidate-elf.txt
"$toolchain/llvm-strip" --strip-unneeded "$lib"
# Reuse already verified exact stock AAR; no second Maven request.
sha256sum "$lib" > evidence/candidate-native.sha256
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
            changed_entries=[name],scope='test-only x86_64 native diagnostic; not reproducible stock-build or signature claim')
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
# Only the exact expected decoder version string changes in the test itself.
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
cp experiment/ci/fixtures/FfmpegJniBoundaryInstrumentedTest.kt "project/$test_path"
cmp experiment/ci/fixtures/FfmpegJniBoundaryInstrumentedTest.kt "project/$test_path"
git -C project ls-files --others --exclude-standard | grep -Fx "$test_path"
