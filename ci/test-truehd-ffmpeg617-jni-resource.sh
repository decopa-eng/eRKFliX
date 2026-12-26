#!/usr/bin/env bash
# Matched host-only resource comparison, not Android or product acceptance.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
root="$PWD"
work="$RUNNER_TEMP/ffmpeg617-jni-resource"
mkdir -p "$work" evidence
export JAVA_HOME="$JAVA_HOME_21_X64"
export PATH="$JAVA_HOME/bin:$PATH"
cc="$(command -v clang-18)"
cxx="$(command -v clang++-18)"
fetch_exact() {
  git init "$1"
  git -C "$1" fetch --depth=1 --no-tags "$2" "$3"
  git -C "$1" checkout --detach FETCH_HEAD
  test "$(git -C "$1" rev-parse HEAD)" = "$3"
}
fetch_exact "$work/media" https://github.com/androidx/media.git 7cc1056f840ce226598d3b990d4a6f7cd17e2831
fetch_exact "$work/ffmpeg" https://github.com/FFmpeg/FFmpeg.git 64f08760e20e4b48b5278f1cc1f8829f3c198f5c
jni="$work/media/libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc"
test "$(git hash-object "$jni")" = 43ecf04edce92d162a74318fa1ce31ff0c5df67b
test "$(sha256sum harness/ci/truehd-candidate.patch | cut -d' ' -f1)" = e2db546ff9d6e038632e6669a74ead55dd1f6fb0afaf7368a57a6cbf5757f7c2
git -C "$work/media" apply --check "$root/harness/ci/truehd-candidate.patch"
git -C "$work/media" apply "$root/harness/ci/truehd-candidate.patch"
cp "$jni" "$work/baseline.cc"
python3 harness/ci/harden-truehd-ffmpeg617-jni.py "$jni"
git -C "$work/media" diff --check
test "$(git -C "$work/media" diff --name-only)" = libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc
git -C "$work/media" diff > evidence/host-jni.patch
echo "a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8  $jni" | sha256sum -c -
echo "1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1  evidence/host-jni.patch" | sha256sum -c -
sha256sum "$work/baseline.cc" "$jni" > evidence/host-jni-source.sha256
"$cc" --version > evidence/toolchain.txt
java -version >> evidence/toolchain.txt 2>&1
flags="-O2 -g -fno-omit-frame-pointer"
(
 cd "$work/ffmpeg"
 ./configure --cc="$cc" --cxx="$cxx" --enable-static --disable-shared --enable-pic \
   --disable-doc --disable-programs --disable-everything --disable-autodetect --disable-network \
   --disable-avdevice --disable-avformat --disable-swscale --disable-postproc --disable-avfilter \
   --disable-asm --enable-swresample --enable-decoder=flac,alac,pcm_mulaw,pcm_alaw,mp3,aac,ac3,eac3,dca,mlp,truehd \
   --extra-cflags="$flags" --extra-ldflags="$flags" 2>&1 | tee "$root/evidence/configure.txt"
 make -j2 2>&1 | tee "$root/evidence/native-build.txt"
)
fixtures="$root/harness/ci/fixtures/jni-sanitizer"
mkdir -p "$work/classes" "$work/baseline" "$work/hardened"
javac -d "$work/classes" "$fixtures/androidx/media3/decoder/SimpleDecoderOutputBuffer.java" \
  "$root/harness/ci/fixtures/jni-resource/androidx/media3/decoder/ffmpeg/FfmpegAudioDecoder.java"
for variant in baseline hardened; do
  source="$jni"
  if [[ "$variant" = baseline ]]; then source="$work/baseline.cc"; fi
  "$cxx" -std=c++17 $flags -fPIC -shared -I"$fixtures" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    -I"$work/ffmpeg" "$source" -Wl,--start-group "$work/ffmpeg/libavcodec/libavcodec.a" \
    "$work/ffmpeg/libswresample/libswresample.a" "$work/ffmpeg/libavutil/libavutil.a" -Wl,--end-group \
    -lm -pthread -o "$work/$variant/libffmpegJNI.so"
done
"$cxx" -std=c++17 $flags -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  "$fixtures/launcher.cc" -L"$JAVA_HOME/lib/server" -Wl,-rpath,"$JAVA_HOME/lib/server" -ljvm -o "$work/launcher"
sha256sum "$work"/{baseline,hardened}/libffmpegJNI.so "$work/launcher" "$work/ffmpeg/libavcodec/libavcodec.a" "$work/ffmpeg/libavutil/libavutil.a" "$work/ffmpeg/libswresample/libswresample.a" > evidence/host-binaries.sha256
# Same JVM, same FFmpeg archives, fresh process per trial, alternate order.
for trial in 1 2 3 4; do
  order=(baseline hardened)
  if (( trial % 2 == 0 )); then order=(hardened baseline); fi
  for variant in "${order[@]}"; do
    /usr/bin/time -f '%M %U %S %e' -o "evidence/$trial-$variant.time" \
      timeout 180 "$work/launcher" "$work/classes" "$work/$variant" > "evidence/$trial-$variant.txt" 2>&1
    cat "evidence/$trial-$variant.txt"
  done
done
python3 harness/ci/verify-truehd-ffmpeg617-jni-resource.py evidence
