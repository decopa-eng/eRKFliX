#!/usr/bin/env bash
# Host-only sanitizer feasibility, not Android ABI, product Java or physical runtime acceptance.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
root="$PWD"
work="$RUNNER_TEMP/ffmpeg617-jni-sanitizer"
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
python3 harness/ci/harden-truehd-ffmpeg617-jni.py "$jni"
git -C "$work/media" diff --check
test "$(git -C "$work/media" diff --name-only)" = libraries/decoder_ffmpeg/src/main/jni/ffmpeg_jni.cc
git -C "$work/media" diff > evidence/host-jni.patch
sha256sum "$jni" > evidence/host-jni-source.sha256
"$cc" --version > evidence/toolchain.txt
java -version >> evidence/toolchain.txt 2>&1
flags="-O1 -g -fno-omit-frame-pointer -fsanitize=address,undefined -fno-sanitize-recover=all"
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
mkdir -p "$work/classes"
find "$fixtures" -name '*.java' -print0 | xargs -0 javac -d "$work/classes"
"$cxx" -std=c++17 $flags -fPIC -shared -I"$fixtures" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  -I"$work/ffmpeg" "$jni" -Wl,--start-group "$work/ffmpeg/libavcodec/libavcodec.a" \
  "$work/ffmpeg/libswresample/libswresample.a" "$work/ffmpeg/libavutil/libavutil.a" -Wl,--end-group \
  -lm -pthread -o "$work/libffmpegJNI.so"
"$cxx" -std=c++17 $flags -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  "$fixtures/launcher.cc" -L"$JAVA_HOME/lib/server" -Wl,-rpath,"$JAVA_HOME/lib/server" -ljvm -o "$work/launcher"
sha256sum "$work/libffmpegJNI.so" "$work/launcher" > evidence/host-binaries.sha256
export ASAN_OPTIONS=detect_leaks=0:halt_on_error=1:abort_on_error=1:handle_segv=0
export UBSAN_OPTIONS=halt_on_error=1:print_stacktrace=1
timeout 120 "$work/launcher" "$work/classes" "$work" 2>&1 | tee evidence/host-runtime.txt
python3 - <<'PY'
from pathlib import Path
import re,json
s=Path("evidence/host-runtime.txt").read_text()
assert not re.search(r"AddressSanitizer|UndefinedBehaviorSanitizer|runtime error:|WARNING in native method",s)
assert re.findall(r"(?m)^PASS boundary (\w+)$",s)==["negative_input","negative_output","heap_input","heap_output","input_capacity","output_capacity"]
assert re.findall(r"(?m)^PASS PCM (\w+) samples=(\d+)$",s)==[("exact","256"),("grow","256"),("tail","256"),("one","1"),("after_reset","31")]
assert s.count("PASS real JNI host sanitizer boundary and exact G.711 PCM")==1
Path("evidence/host-result.json").write_text(json.dumps(dict(boundary=6,pcm=5,asan=True,ubsan=True,leak_detection=False,limits="host-only actual native code with Java contract model, no Android or general malformed-media acceptance"),indent=2)+"\n")
PY
