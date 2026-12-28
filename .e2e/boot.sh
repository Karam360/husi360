#!/usr/bin/env bash
# Boots an emulator without a window. Usage: boot.sh API
set -euo pipefail
api="$1"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
echo "$ANDROID_HOME/platform-tools" >> "$GITHUB_PATH"
trap 'status=$?; [ $status = 0 ] || { tail -50 emulator.log; df -h / /mnt; adb devices; }; exit $status' EXIT
sudo chmod 666 /dev/kvm
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
image="system-images;android-$api;google_apis;x86_64"
{ yes || true; } 2>/dev/null | "$sdk/sdkmanager" --licenses >/dev/null || true
"$sdk/sdkmanager" --install emulator platform-tools "$image" >/dev/null
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | "$sdk/avdmanager" create avd --force -n test -k "$image"
adb start-server
nohup "$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-audio -no-boot-anim -no-snapshot \
  -no-metrics -gpu swiftshader_indirect -memory 4096 -cores 4 -partition-size 4096 >emulator.log 2>&1 </dev/null &
timeout 120 adb wait-for-device
timeout 240 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
adb logcat -G 16M
