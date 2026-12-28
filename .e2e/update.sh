#!/usr/bin/env bash
# Installs the previous release, then the new one over it, and prints what happened.
set -uo pipefail
app=io.github.karam360.qanat
mkdir -p out
bt=$(ls -d "$ANDROID_HOME"/build-tools/* | tail -1)
for f in old/*.apk new/*.apk; do
  echo "FILE $f $(sha256sum "$f" | cut -c1-64)"; "$bt/aapt2" dump badging "$f" | grep -E "^package:"
  "$bt/apksigner" verify --print-certs "$f" | grep "SHA-256 digest" | head -1; "$bt/aapt2" dump permissions "$f" | sort | sha256sum
done
info() { adb shell dumpsys package $app | grep -E "versionCode|firstInstallTime|lastUpdateTime" | head -3; }
open() { adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep "${1:-15}"; }
shot() { adb exec-out screencap -p > "out/$1.png"; echo "shot $1"; }
adb shell getprop ro.product.cpu.abilist
adb shell wm size 1080x2340; adb shell wm density 420; adb shell wm dismiss-keyguard
adb logcat -c
adb install -g old/qanat-arm64-v8a.apk && info
open 25; shot 50-old
adb shell am force-stop $app
adb shell settings put global package_verifier_enable 0
adb install -r -g new/qanat-arm64-v8a.apk && info
open 25; shot 51-new
adb shell pidof $app && echo "still running"
echo "=== crashes"
adb logcat -d | grep -E "FATAL EXCEPTION|E Thread\[|Fatal signal" | cut -c1-400 | head -60
for picture in out/*.png; do
  echo "PICTURE $(basename "$picture" .png)"
  convert "$picture" -resize 540x -quality 82 jpg:- | base64 -w 8000
done
echo "END PICTURES"
