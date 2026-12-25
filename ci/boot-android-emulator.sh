#!/usr/bin/env bash
# Only for disposable standard GitHub-hosted Android emulators.
set -euo pipefail
image="${1:?SDK system image required}"
avd="${2:?AVD name required}"
# Only the 16 KiB replay opts into the pinned newer AVD creation tools.
tools_bin="$ANDROID_HOME/cmdline-tools/latest/bin"
if [[ -n "${ERKVISION_CMDLINE_TOOLS_VERSION:-}" ]]; then
  test "$CI" = true
  test "$ERKVISION_CMDLINE_TOOLS_VERSION" = 22.0
  "$tools_bin/sdkmanager" --install "cmdline-tools;$ERKVISION_CMDLINE_TOOLS_VERSION"
  tools_bin="$ANDROID_HOME/cmdline-tools/$ERKVISION_CMDLINE_TOOLS_VERSION/bin"
  test -x "$tools_bin/sdkmanager"
  test -x "$tools_bin/avdmanager"
  "$tools_bin/sdkmanager" --version
  grep -Eq '^Pkg.Revision[[:space:]]*=[[:space:]]*22\.0[[:space:]]*
test -e /dev/kvm
sudo chmod a+rw /dev/kvm
df -h .
sdkmanager --install "platform-tools" "emulator" "$image"
printf '%s\n' "$ANDROID_HOME/platform-tools" "$ANDROID_HOME/emulator" >> "$GITHUB_PATH"
emulator -accel-check
# avdmanager and emulator must resolve the same explicit runner-local AVD home.
export ANDROID_AVD_HOME="$RUNNER_TEMP/erkvision-avds"
mkdir -p "$ANDROID_AVD_HOME"
printf '%s\n' "ANDROID_AVD_HOME=$ANDROID_AVD_HOME" >> "$GITHUB_ENV"
printf 'no\n' | avdmanager create avd -n "$avd" -k "$image" --path "$ANDROID_AVD_HOME/$avd.avd" --force
if [ ! -s "$ANDROID_AVD_HOME/$avd.ini" ] || [ ! -s "$ANDROID_AVD_HOME/$avd.avd/config.ini" ]; then
  echo "AVD creation did not produce the expected files"
  avdmanager list avd || true
  find "$ANDROID_AVD_HOME" -maxdepth 2 -type f -print
  exit 1
fi
# Opt-in only for a fresh, disposable test AVD with a large APK.
# Reject broken major.minor AVD targets before boot.
if [[ -n "${ERKVISION_CMDLINE_TOOLS_VERSION:-}" ]]; then
  IFS=';' read -r package_type expected_target image_tag image_abi <<< "$image"
  test "$package_type" = system-images
  [[ "$expected_target" =~ ^android-[0-9]+(\.[0-9]+)?$ ]]
  mkdir -p evidence
  cp "$ANDROID_AVD_HOME/$avd.ini" evidence/avd-target.ini
  grep -Fx "target=$expected_target" evidence/avd-target.ini
  grep -E '^image.sysdir.1=' "$ANDROID_AVD_HOME/$avd.avd/config.ini" | tee evidence/avd-system-image.txt
fi
partition_args=()
if [[ -n "${ERKVISION_AVD_DATA_MB:-}" ]]; then
  [[ "$ERKVISION_AVD_DATA_MB" =~ ^[0-9]+$ ]]
  (( ERKVISION_AVD_DATA_MB >= 2048 && ERKVISION_AVD_DATA_MB <= 4096 ))
  config="$ANDROID_AVD_HOME/$avd.avd/config.ini"
  sed -i '/^disk\.dataPartition\.size=/d' "$config"
  printf 'disk.dataPartition.size=%sM\n' "$ERKVISION_AVD_DATA_MB" >> "$config"
  partition_args=(-partition-size "$ERKVISION_AVD_DATA_MB")
fi
avd_list="$(emulator -list-avds)"
printf '%s\n' "$avd_list"
grep -Fxq "$avd" <<< "$avd_list"
adb start-server
# Use the installed platform-tools and keep the emulator alive across workflow steps.
# swiftshader is the modern software-renderer mode; no snapshot from another runner.
nohup emulator -avd "$avd" -port 5554 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader -accel on -memory 4096 -cores 2 "${partition_args[@]}" > "$RUNNER_TEMP/emulator.log" 2>&1 </dev/null &
pid=$!
echo "$pid" > "$RUNNER_TEMP/emulator.pid"
trap 'code=$?; if [ "$code" -ne 0 ]; then echo "Emulator startup failed (exit $code)"; adb devices -l || true; tail -n 120 "$RUNNER_TEMP/emulator.log" || true; fi' EXIT
deadline=$((SECONDS + 600))
while (( SECONDS < deadline )); do
  kill -0 "$pid" 2>/dev/null || { echo "Emulator process exited before ADB became ready"; exit 1; }
  if [ "$(timeout 10 adb -s emulator-5554 get-state 2>/dev/null || true)" = device ]; then
    echo "ADB transport ready"
    break
  fi
  sleep 3
done
test "$(timeout 10 adb -s emulator-5554 get-state 2>/dev/null || true)" = device
deadline=$((SECONDS + 600))
while (( SECONDS < deadline )); do
  kill -0 "$pid" 2>/dev/null || { echo "Emulator process exited before boot completed"; exit 1; }
  boot="$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  if [ "$boot" = 1 ] && timeout 10 adb shell pm path android >/dev/null 2>&1; then
    echo "Android boot and package manager ready"
    exit 0
  fi
  sleep 3
done
echo "Android boot/package manager timed out"
exit 1
 "$tools_bin/../source.properties"
fi
export PATH="$tools_bin:$ANDROID_HOME/emulator:$ANDROID_HOME/platform-tools:$PATH"
test -e /dev/kvm
sudo chmod a+rw /dev/kvm
df -h .
sdkmanager --install "platform-tools" "emulator" "$image"
printf '%s\n' "$ANDROID_HOME/platform-tools" "$ANDROID_HOME/emulator" >> "$GITHUB_PATH"
emulator -accel-check
# avdmanager and emulator must resolve the same explicit runner-local AVD home.
export ANDROID_AVD_HOME="$RUNNER_TEMP/erkvision-avds"
mkdir -p "$ANDROID_AVD_HOME"
printf '%s\n' "ANDROID_AVD_HOME=$ANDROID_AVD_HOME" >> "$GITHUB_ENV"
printf 'no\n' | avdmanager create avd -n "$avd" -k "$image" --path "$ANDROID_AVD_HOME/$avd.avd" --force
if [ ! -s "$ANDROID_AVD_HOME/$avd.ini" ] || [ ! -s "$ANDROID_AVD_HOME/$avd.avd/config.ini" ]; then
  echo "AVD creation did not produce the expected files"
  avdmanager list avd || true
  find "$ANDROID_AVD_HOME" -maxdepth 2 -type f -print
  exit 1
fi
# Opt-in only for a fresh, disposable test AVD with a large APK.
partition_args=()
if [[ -n "${ERKVISION_AVD_DATA_MB:-}" ]]; then
  [[ "$ERKVISION_AVD_DATA_MB" =~ ^[0-9]+$ ]]
  (( ERKVISION_AVD_DATA_MB >= 2048 && ERKVISION_AVD_DATA_MB <= 4096 ))
  config="$ANDROID_AVD_HOME/$avd.avd/config.ini"
  sed -i '/^disk\.dataPartition\.size=/d' "$config"
  printf 'disk.dataPartition.size=%sM\n' "$ERKVISION_AVD_DATA_MB" >> "$config"
  partition_args=(-partition-size "$ERKVISION_AVD_DATA_MB")
fi
avd_list="$(emulator -list-avds)"
printf '%s\n' "$avd_list"
grep -Fxq "$avd" <<< "$avd_list"
adb start-server
# Use the installed platform-tools and keep the emulator alive across workflow steps.
# swiftshader is the modern software-renderer mode; no snapshot from another runner.
nohup emulator -avd "$avd" -port 5554 -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader -accel on -memory 4096 -cores 2 "${partition_args[@]}" > "$RUNNER_TEMP/emulator.log" 2>&1 </dev/null &
pid=$!
echo "$pid" > "$RUNNER_TEMP/emulator.pid"
trap 'code=$?; if [ "$code" -ne 0 ]; then echo "Emulator startup failed (exit $code)"; adb devices -l || true; tail -n 120 "$RUNNER_TEMP/emulator.log" || true; fi' EXIT
deadline=$((SECONDS + 600))
while (( SECONDS < deadline )); do
  kill -0 "$pid" 2>/dev/null || { echo "Emulator process exited before ADB became ready"; exit 1; }
  if [ "$(timeout 10 adb -s emulator-5554 get-state 2>/dev/null || true)" = device ]; then
    echo "ADB transport ready"
    break
  fi
  sleep 3
done
test "$(timeout 10 adb -s emulator-5554 get-state 2>/dev/null || true)" = device
deadline=$((SECONDS + 600))
while (( SECONDS < deadline )); do
  kill -0 "$pid" 2>/dev/null || { echo "Emulator process exited before boot completed"; exit 1; }
  boot="$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)"
  if [ "$boot" = 1 ] && timeout 10 adb shell pm path android >/dev/null 2>&1; then
    echo "Android boot and package manager ready"
    exit 0
  fi
  sleep 3
done
echo "Android boot/package manager timed out"
exit 1
