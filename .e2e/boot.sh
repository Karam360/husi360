#!/usr/bin/env bash
# Boots an emulator without a window. Usage: boot.sh API
set -euo pipefail
api="$1"
export PATH="$ANDROID_HOME/platform-tools:$PATH"
echo "$ANDROID_HOME/platform-tools" >> "$GITHUB_PATH"
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules
sudo udevadm control --reload-rules
sudo udevadm trigger --name-match=kvm
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
image="system-images;android-$api;google_apis;x86_64"
yes | "$sdk/sdkmanager" --licenses >/dev/null || true
"$sdk/sdkmanager" --install emulator platform-tools "$image" >/dev/null
echo no | "$sdk/avdmanager" create avd --force -n test -k "$image" -d pixel_6
nohup "$ANDROID_HOME/emulator/emulator" -avd test -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 4096 -cores 4 -accel on >emulator.log 2>&1 &
timeout 300 adb wait-for-device
timeout 400 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'
adb shell settings put global window_animation_scale 0
adb logcat -G 16M
