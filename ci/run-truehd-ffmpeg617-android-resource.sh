#!/usr/bin/env bash
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$PATH"
test "$CI" = true
test "$ANDROID_SERIAL" = emulator-5554
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
test "$(adb shell getprop ro.product.cpu.abi | tr -d '\r')" = x86_64
test "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" = 35
adb shell getconf PAGE_SIZE | tr -d '\r' | tee evidence/paired-page-size.txt
test "$(cat evidence/paired-page-size.txt)" = 4096
pkg=dev.jdtech.jellyfin.player.local.test
runner="$pkg/androidx.test.runner.AndroidJUnitRunner"
for trial in 1 2 3 4; do
  order=(baseline hardened)
  if (( trial % 2 == 0 )); then order=(hardened baseline); fi
  for variant in "${order[@]}"; do
    apk="$RUNNER_TEMP/paired-apks/$variant.apk"
    adb install -r -t "$apk"
    remote="$(adb shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package://p')"
    [[ "$remote" = /data/app/*/base.apk && "$remote" != *$'\n'* ]]
    adb pull "$remote" "$RUNNER_TEMP/paired-apks/installed.apk"
    cmp "$apk" "$RUNNER_TEMP/paired-apks/installed.apk"
    adb shell am force-stop "$pkg"
    adb logcat -c
    timeout 240 adb shell am instrument -w -r -e class 'dev.jdtech.jellyfin.player.local.engine.FfmpegJniResourceInstrumentedTest#actualMatchedValidPcmResource' "$runner" | tr -d '\r' | tee "evidence/$trial-$variant-runtime.txt"
    adb logcat -d -s eRKVISION.JniResource:I '*:S' > "evidence/$trial-$variant-window.txt"
    adb logcat -d -b crash > "evidence/$trial-$variant-crash.txt"
    test ! -s "evidence/$trial-$variant-crash.txt" || ! grep -E 'FATAL EXCEPTION|Fatal signal|Cmdline:' "evidence/$trial-$variant-crash.txt"
    cat "evidence/$trial-$variant-window.txt"
  done
done
python3 experiment/ci/verify-truehd-ffmpeg617-android-resource.py evidence
