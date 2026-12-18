#!/usr/bin/env bash
# Run only on a fresh, disposable CI worker. Never change a physical device.
set -euo pipefail
: "${GITHUB_ACTIONS:?This smoke test requires a disposable Actions runner}"
apk=app/build/outputs/apk/debug/app-debug.apk
sha256sum "$apk"
tools=$(find "$ANDROID_HOME/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)
"$tools/apksigner" verify --verbose "$apk"
"$tools/aapt" dump badging "$apk" | head -n 1 || true
test "$(stat -c %s "$apk")" -lt 50000000
mkdir -p build/ime-smoke
if [ ! -w /dev/kvm ]; then
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
fi
sdkbin="$ANDROID_HOME/cmdline-tools/latest/bin"
if [ ! -x "$sdkbin/sdkmanager" ]; then
  sdkbin=$(dirname "$(find -L "$ANDROID_HOME/cmdline-tools" -name sdkmanager | sort -V | tail -1)")
fi
export PATH="$sdkbin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
command -v sdkmanager avdmanager adb
image="system-images;android-35;google_apis;x86_64"
sdkmanager --install "emulator" "$image" > /tmp/sdk-install.log || {
  tail -c 800 /tmp/sdk-install.log
  exit 1
}
export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --name ime_ci --device pixel_6 --package "$image" --force --path "$ANDROID_AVD_HOME/ime_ci.avd"
avdmanager list avd
"$ANDROID_HOME/emulator/emulator" -list-avds
if [ ! -f "$ANDROID_AVD_HOME/ime_ci.ini" ]; then
  test -f "$ANDROID_AVD_HOME/ime_ci.avd/config.ini"
  printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-35\n' "$ANDROID_AVD_HOME/ime_ci.avd" >"$ANDROID_AVD_HOME/ime_ci.ini"
fi
export ANDROID_SERIAL=emulator-5554
adb start-server
"$ANDROID_HOME/emulator/emulator" -avd ime_ci -port 5554 -no-window -no-audio -no-snapshot \
  -no-boot-anim -gpu swiftshader_indirect -accel on -cores 2 -memory 3072 >/tmp/ime-avd.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for n in $(seq 1 100); do
  if ! kill -0 "$pid"; then tail -60 /tmp/ime-avd.log; exit 1; fi
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then break; fi
  sleep 2
done
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb shell getprop ro.product.cpu.abilist
adb install -r "$apk"
adb shell input keyevent 82
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell wm size 1080x2340
adb shell wm density 420
adb shell settings put secure show_ime_with_hard_keyboard 1
ime=com.jarvis.ime.v26.preview/com.jarvis.ime.JarvisImeService
adb shell ime enable "$ime"
adb shell ime set "$ime"
adb shell am start -W -n com.jarvis.ime.v26.preview/com.jarvis.ime.MainActivity
sleep 2
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
run_keystrokes() {
  if [ -f "$test_apk" ]; then
    adb install -r "$test_apk"
    adb shell am instrument -w com.jarvis.ime.v26.preview.test/com.jarvis.ime.smoke.KeyboardSmoke | tee build/ime-smoke/typing.txt
    grep -F "Verified real Android keyboard taps:" build/ime-smoke/typing.txt
    adb exec-out screencap -p >build/ime-smoke/result.png
  else
    python3 ci/ime-smoke.py
  fi
}
run_keystrokes || {
  adb exec-out screencap -p >build/ime-smoke/failure.png
  adb logcat -d -b crash | tail -100
  adb logcat -d -s JarvisIME | tail -50
  exit 1
}
