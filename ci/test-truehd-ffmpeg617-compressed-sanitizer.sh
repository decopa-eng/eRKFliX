#!/usr/bin/env bash
# Host-only compressed audio sanitizer coverage, not Android or security acceptance.
set -euo pipefail
test "${CI:-}" = true
test "${RUNNER_OS:-}" = Linux
test "${RUNNER_ARCH:-}" = X64
root="$PWD"
work="$RUNNER_TEMP/ffmpeg617-compressed-sanitizer"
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
echo "a70b4fc7542d6a5aadf2bc3e831922e3d863b3a6885a7e8484e7316cd54d78a8  $jni" | sha256sum -c -
echo "1ce8adea204a4baf8568413062013bb4ac9ea9f5537fa57fa5a479bcbbfe8ae1  evidence/host-jni.patch" | sha256sum -c -
sha256sum "$jni" > evidence/host-jni-source.sha256
# The separately qualified corpus must be present and bound to its manifest.
python3 - "$work/corpus" <<'PY'
import hashlib,json,sys
from pathlib import Path
corpus=Path(sys.argv[1])
rows=json.loads(Path("evidence/compressed-fixtures.json").read_text())
assert [r["name"] for r in rows]==["ac3-stereo","ac3-surround","eac3-stereo","eac3-surround","mp3-stereo","aac-stereo","flac-stereo","dts-stereo","alac-stereo","mlp-stereo","truehd-stereo"]
for row in rows:
    if row["codec"]=="alac":
        extra=(corpus/f'{row["name"]}-extra.bin').read_bytes()
        assert len(extra)==row["extradata"]["bytes"]==36
        assert hashlib.sha256(extra).hexdigest()==row["extradata"]["sha256"]
        assert extra[:12]==bytes.fromhex("00000024616c616300000000")
    else:
        assert row["extradata"] is None
    assert [p["index"] for p in row["packets"]]==list(range(6))
    for packet in row["packets"]:
        data=(corpus/f'{row["name"]}-{packet["index"]}.bin').read_bytes()
        assert 8<=len(data)<=4096 and len(data)==packet["bytes"] and hashlib.sha256(data).hexdigest()==packet["sha256"]
        assert packet["samples"]==row["samples_per_frame"]
print("PASS all 66 fixture packet identities, sample durations and ALAC atom before native build")
PY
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
javac -d "$work/classes" "$fixtures/androidx/media3/decoder/SimpleDecoderOutputBuffer.java" \
  "$root/harness/ci/fixtures/jni-compressed/androidx/media3/decoder/ffmpeg/FfmpegAudioDecoder.java"
"$cxx" -std=c++17 $flags -fPIC -shared -I"$fixtures" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  -I"$work/ffmpeg" "$jni" -Wl,--start-group "$work/ffmpeg/libavcodec/libavcodec.a" \
  "$work/ffmpeg/libswresample/libswresample.a" "$work/ffmpeg/libavutil/libavutil.a" -Wl,--end-group \
  -lm -pthread -o "$work/libffmpegJNI.so"
"$cxx" -std=c++17 $flags -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
  "$fixtures/launcher.cc" -L"$JAVA_HOME/lib/server" -Wl,-rpath,"$JAVA_HOME/lib/server" -ljvm -o "$work/launcher"
sha256sum "$work/libffmpegJNI.so" "$work/launcher" > evidence/host-binaries.sha256
export ASAN_OPTIONS=detect_leaks=0:halt_on_error=1:abort_on_error=1:handle_segv=0
export UBSAN_OPTIONS=halt_on_error=1:print_stacktrace=1
export ERKVISION_CORPUS="$work/corpus"
timeout 120 "$work/launcher" "$work/classes" "$work" 2>&1 | tee evidence/host-runtime.txt
python3 - <<'PY'
from pathlib import Path
import re,json
p=Path("evidence")
s=(p/"host-runtime.txt").read_text()
assert not re.search(r"AddressSanitizer|UndefinedBehaviorSanitizer|runtime error:|WARNING in native method",s)
expected=["ac3-stereo","ac3-surround","eac3-stereo","eac3-surround","mp3-stereo","aac-stereo","flac-stereo","dts-stereo","alac-stereo","mlp-stereo","truehd-stereo"]
rows=re.findall(r"(?m)^PASS compressed (\S+) valid=(\d+) truncated=(\d+) recovery=(\d+)$",s)
assert rows==[(x,"6","2","2") for x in expected],rows
assert s.count("PASS compressed corpus completed")==1
(p/"host-compressed-result.json").write_text(json.dumps(dict(rows=[dict(case=x,valid=int(v),truncated=int(t),recovery=int(r)) for x,v,t,r in rows],asan=True,ubsan=True,check_jni=True,leak_detection=False,limits="actual hardened native source, host Java contract model, fixed generated corpus and bounded packet prefixes only; not fuzzing, Android or security acceptance"),indent=2)+"\n")
PY
