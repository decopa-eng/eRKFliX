#!/usr/bin/env bash
# Idempotent setup of a disposable CI Android TV emulator only.
set -euo pipefail
test "${CI:-}" = true
test "${ANDROID_SERIAL:-}" = emulator-5554

run_adb() {
  local attempt code
  for attempt in 1 2 3; do
    printf 'TV setup command (attempt %s): %s\n' "$attempt" "$*" >&2
    if timeout 20 adb -s "$ANDROID_SERIAL" "$@"; then
      return 0
    else
      code=$?
    fi
    printf 'TV setup command failed: exit %s\n' "$code" >&2
    if [ "$attempt" -eq 3 ]; then return "$code"; fi
    # A fresh boot can briefly lose transport or binder service readiness.
    sleep 3
  done
}

features="$(run_adb shell pm list features)"
grep -q 'feature:android.software.leanback' <<< "$features" || {
  echo 'Required Android TV leanback feature missing' >&2
  exit 1
}
run_adb shell wm size 1920x1080
run_adb shell wm density 320
run_adb shell settings put secure show_ime_with_hard_keyboard 0
for key in window_animation_scale transition_animation_scale animator_duration_scale; do
  run_adb shell settings put global "$key" 0
done
size="$(run_adb shell wm size)"
density="$(run_adb shell wm density)"
grep -Eq '(^|: )1920x1080\r?$' <<< "$size"
grep -Eq '(^|: )320\r?$' <<< "$density"
for key in window_animation_scale transition_animation_scale animator_duration_scale; do
  value="$(run_adb shell settings get global "$key" | tr -d '\r')"
  [[ "$value" == 0 || "$value" == 0.0 ]]
done
test "$(run_adb shell settings get secure show_ime_with_hard_keyboard | tr -d '\r')" = 0
echo 'Android TV feature and disposable setup verified'
