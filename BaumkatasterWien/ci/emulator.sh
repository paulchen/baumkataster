#!/usr/bin/env bash
# GitHub-hosted Linux runner only. Create an isolated emulator for connected tests.
set -euo pipefail
api=${1:?Expected Android API level}
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
image="system-images;android-$api;google_apis;x86_64"
sdkmanager "platforms;android-36" "build-tools;36.0.0" emulator platform-tools "$image"
sudo chown "$(id -u)" /dev/kvm
echo no | avdmanager create avd --name "registry$api" --package "$image"
emulator -avd "registry$api" -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim \
    -gpu swiftshader -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
export ANDROID_SERIAL=emulator-5554
trap 'adb emu kill || true' EXIT
for attempt in {1..120}; do
    kill -0 "$pid" || { tail -100 "$RUNNER_TEMP/emulator.log"; exit 1; }
    if [[ $(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r') == 1 ]]; then
        adb shell input keyevent 82
        if [[ $api == 36 ]]; then
            adb shell wm size 1600x2560
            adb shell wm density 240
        else
            adb shell wm size 720x1280
            adb shell wm density 320
        fi
        for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
            adb shell settings put global "$setting" 0
        done
        ./gradlew --no-daemon :app:connectedDebugAndroidTest
        if [[ $api == 36 ]]; then ci/upgrade.sh; fi
        exit 0
    fi
    sleep 5
done
tail -100 "$RUNNER_TEMP/emulator.log"
exit 1
