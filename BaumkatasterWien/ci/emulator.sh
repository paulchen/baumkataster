#!/usr/bin/env bash
# GitHub-hosted Linux runner only. Create an isolated emulator for connected tests.
set -euo pipefail
api=${1:?Expected Android API level}
avd="registry$api"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
# Keep avdmanager and the emulator on the same registry even if their home defaults differ.
export ANDROID_USER_HOME="$RUNNER_TEMP/android-$api"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
image="system-images;android-$api;google_apis;x86_64"
sdkmanager "platforms;android-36" "build-tools;36.0.0" emulator platform-tools "$image"
sudo chown "$(id -u)" /dev/kvm
avdmanager create avd --name "$avd" --device pixel --package "$image" \
    --path "$ANDROID_AVD_HOME/$avd.avd"
if [[ ! -s "$ANDROID_AVD_HOME/$avd.ini" || ! -s "$ANDROID_AVD_HOME/$avd.avd/config.ini" ]] ||
    ! emulator -list-avds | grep -Fx "$avd"; then
    echo "Cannot find $avd in $ANDROID_AVD_HOME after creation" >&2
    ls -la "$ANDROID_AVD_HOME" >&2
    avdmanager list avd >&2
    exit 1
fi
emulator -avd "$avd" -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim \
    -gpu swiftshader -no-metrics > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
export ANDROID_SERIAL=emulator-5554
trap 'if kill -0 "$pid" 2>/dev/null; then adb emu kill 2>/dev/null || kill "$pid" || true; fi' EXIT
for attempt in {1..120}; do
    kill -0 "$pid" 2>/dev/null || { tail -100 "$RUNNER_TEMP/emulator.log"; exit 1; }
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
        test_options=()
        if [[ $api == 23 ]]; then
            # AGP fails to copy optional device files on Android 6. Standard reports are separate.
            test_options+=("-Pandroid.enableAdditionalTestOutput=false")
        fi
        ./gradlew --no-daemon "${test_options[@]}" :app:connectedDebugAndroidTest
        if [[ $api == 36 ]]; then
            ci/upgrade.sh
            if [[ ${GITHUB_REF_TYPE:-} == branch && ${GITHUB_EVENT_NAME:-} != pull_request ]]; then
                python3 ci/release-smoke.py screenshots "$RUNNER_TEMP/screenshots" ||
                    echo "::warning::Screenshot capture incomplete. Review the emulator artifact."
            fi
        fi
        exit 0
    fi
    sleep 5
done
tail -100 "$RUNNER_TEMP/emulator.log"
exit 1
