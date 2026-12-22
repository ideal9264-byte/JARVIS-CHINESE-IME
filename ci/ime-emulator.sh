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
audio=(-no-audio)
# Keep the guest audio device for voice tests without forwarding the host mic.
if [[ "${IME_VOICE_SMOKE:-0}" == 1 ]]; then audio=(-grpc 8554 -grpc-use-token); fi
"$ANDROID_HOME/emulator/emulator" -avd ime_ci -port 5554 -no-window "${audio[@]}" -no-snapshot \
  -no-boot-anim -gpu swiftshader_indirect -accel on -cores 2 -memory 3072 >/tmp/ime-avd.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for n in $(seq 1 100); do
  if ! kill -0 "$pid"; then tail -60 /tmp/ime-avd.log; exit 1; fi
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; then break; fi
  sleep 2
done
test "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1
test "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1
adb shell getprop ro.product.cpu.abilist
sha256sum "$apk"
adb install -r "$apk"
# The headless device can blank or lock during long build/model steps.
adb shell svc power stayon true
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb shell wm size 1080x2340
adb shell wm density 420
adb shell settings put secure show_ime_with_hard_keyboard 1
ime=com.jarvis.ime.v27.preview/com.jarvis.ime.JarvisImeService
adb shell ime enable "$ime"
adb shell ime set "$ime"
adb shell am start -W -n com.jarvis.ime.v27.preview/com.jarvis.ime.MainActivity
sleep 2
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
log=build/ime-smoke/typing.txt
capture_failure() {
  adb exec-out screencap -p >build/ime-smoke/failure.png || true
  for shot in prefix-before.png prefix-after.png failure-live.png; do
    adb exec-out run-as com.jarvis.ime.v27.preview cat "files/$shot" >"build/ime-smoke/$shot" || rm -f "build/ime-smoke/$shot"
  done
  adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp|mInputMethodWindow|mShowingLockscreen" | tail -35 || true
  adb shell dumpsys power | grep -E 'mWakefulness=|Display Power|Wake Locks:' | head -25 || true
  adb logcat -d -b crash | tail -100 || true
  adb logcat -d -s JarvisIME JarvisVoiceQA | tail -50 || true
}
if [ ! -f "$test_apk" ]; then
  echo 'Missing instrumentation APK; Android typing verification did not run' >&2
  capture_failure
  exit 1
fi
adb install -r "$test_apk"
typing_failed=0
if ! adb shell am instrument -w -r com.jarvis.ime.v27.preview.test/com.jarvis.ime.smoke.KeyboardSmoke | tr -d '\r' | tee "$log"; then
  typing_failed=1
fi
if grep -Fq 'IME smoke failure:' "$log" ||
   ! grep -Fxq 'Verified real Android keyboard taps: 我的哥这是啥ab12你好请问' "$log" ||
   ! grep -Fxq 'INSTRUMENTATION_CODE: -1' "$log"; then
  typing_failed=1
fi
if (( typing_failed )); then
  echo 'Android typing verification did not pass' >&2
  capture_failure
  for shot in failure.png failure-live.png; do
    if [[ -f "build/ime-smoke/$shot" ]]; then
      mv "build/ime-smoke/$shot" "build/ime-smoke/typing-$shot"
    fi
  done
else
  adb exec-out run-as com.jarvis.ime.v27.preview cat files/verified-editor.png >build/ime-smoke/result.png || rm -f build/ime-smoke/result.png
  for shot in verified-letter-layout.png verified-literal-enter.png verified-nine-key.png verified-nine-reading.png verified-picker-26.png verified-picker-9.png verified-colloquial-candidates.png; do
    adb exec-out run-as com.jarvis.ime.v27.preview cat "files/$shot" >"build/ime-smoke/$shot" || rm -f "build/ime-smoke/$shot"
  done
fi

if [[ "${IME_VOICE_SMOKE:-0}" == 1 ]]; then
  adb emu avd hostmicoff
  runner=com.jarvis.ime.v27.preview.test/com.jarvis.ime.smoke.KeyboardSmoke
  adb shell pm grant com.jarvis.ime.v27.preview android.permission.RECORD_AUDIO
  run_model_setup() {
    adb shell am instrument -w -r -e mode installVoice "$runner" | tr -d '\r' | tee "$1"
  }
  model_setup_ok() {
    grep -Fxq 'Verified Android model download and integrity' "$1" &&
      grep -Fxq 'INSTRUMENTATION_CODE: -1' "$1"
  }
  if run_model_setup build/ime-smoke/model-install-direct.txt &&
      model_setup_ok build/ime-smoke/model-install-direct.txt; then
    echo 'Model setup passed on emulator direct networking'
    cp build/ime-smoke/model-install-direct.txt build/ime-smoke/model-install.txt
  elif grep -Fq 'java.net.UnknownHostException' build/ime-smoke/model-install-direct.txt; then
    echo 'Emulator DNS unavailable; retry the real in-app HTTPS setup using the local host DNS relay'
    (
      port=8253
      python3 ci/model-connect-relay.py "$port" &
      relay_pid=$!
      cleanup_model_relay() {
        adb shell settings put global http_proxy :0 >/dev/null 2>&1 || true
        adb reverse --remove "tcp:$port" >/dev/null 2>&1 || true
        kill "$relay_pid" >/dev/null 2>&1 || true
      }
      trap cleanup_model_relay EXIT
      sleep 1
      kill -0 "$relay_pid"
      adb reverse "tcp:$port" "tcp:$port"
      adb shell settings put global http_proxy "127.0.0.1:$port"
      # Reset only the model cache for this disposable debug APK so the pause and
      # resume check still begins with a fresh model. The direct log is retained.
      adb shell run-as com.jarvis.ime.v27.preview rm -rf no_backup/sensevoice-yue-v1
      sleep 1
      run_model_setup build/ime-smoke/model-install.txt
      model_setup_ok build/ime-smoke/model-install.txt
      echo 'Model setup passed with the CI host DNS relay (not direct device networking)'
    )
  else
    echo 'The in-app model setup did not pass; no network fallback for this failure'
    exit 1
  fi
  adb shell cmd connectivity airplane-mode enable
  adb shell svc wifi disable
  adb shell svc data disable
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard
  # Obtain a public upstream Mandarin sample on the host, never from user recordings.
  fixture=sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17
  voice_dir=$(mktemp -d)
  curl -fsSL --retry 2 --max-time 120 "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/$fixture.tar.bz2" -o "$voice_dir/upstream.tar.bz2"
  tar -xjf "$voice_dir/upstream.tar.bz2" -C "$voice_dir" "$fixture/test_wavs/zh.wav"
  python3 -m venv "$voice_dir/venv"
  py="$voice_dir/venv/bin/python"
  "$py" -m pip -q install grpcio-tools==1.76.0
  proto="$ANDROID_HOME/emulator/lib"
  "$py" -m grpc_tools.protoc -I "$proto" --python_out="$voice_dir" --grpc_python_out="$voice_dir" "$proto/emulator_controller.proto"
  (
    for ((attempt=0; attempt<300; attempt++)); do
      if adb shell run-as com.jarvis.ime.v27.preview test -f files/voice-fixture-ready; then
        PYTHONPATH="$voice_dir" "$py" ci/inject-voice-fixture.py "$voice_dir/$fixture/test_wavs/zh.wav" 270
        sleep 0.75 # let the last virtual input buffer reach AudioRecord
        adb shell run-as com.jarvis.ime.v27.preview touch files/voice-fixture-done
        exit 0
      fi
      sleep 0.25
    done
    echo "Fixture receiver never became ready" >&2
    exit 1
  ) >build/ime-smoke/audio-inject.txt 2>&1 &
  feeder=$!
  adb shell am instrument -w -r -e mode offlineVoice -e audioFixture 1 "$runner" | tr -d '\r' | tee build/ime-smoke/voice-offline.txt
  if ! grep -Fxq "Verified offline Mandarin dictation committed once" build/ime-smoke/voice-offline.txt; then kill "$feeder" 2>/dev/null || true; fi
  feed_status=0
  wait "$feeder" || feed_status=$?
  cat build/ime-smoke/audio-inject.txt
  adb logcat -d -s JarvisVoiceQA | tee build/ime-smoke/voice-native-timing.txt
  if (( feed_status )) || ! grep -Fxq 'Verified offline Mandarin dictation committed once' build/ime-smoke/voice-offline.txt ||
     ! grep -Fxq 'Verified offline Android microphone, silence and cancellation' build/ime-smoke/voice-offline.txt ||
     ! grep -Fxq 'INSTRUMENTATION_CODE: -1' build/ime-smoke/voice-offline.txt; then
    capture_failure
    exit 1
  fi
  adb exec-out run-as com.jarvis.ime.v27.preview cat files/verified-offline-quiet-voice.png >build/ime-smoke/voice-offline.png
fi

# A separate voice result never masks a typing failure.
exit "$typing_failed"
