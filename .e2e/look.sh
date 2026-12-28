#!/usr/bin/env bash
# Runs the app on an emulator with sample data and prints pictures of its screens into the log.
set -uo pipefail
app=io.github.karam360.qanat.looktest
out=out; mkdir -p $out
microsocks -i 127.0.0.1 -p 1080 >/dev/null 2>&1 &
size() { adb shell wm size "$1"; adb shell wm density "$2"; }
step() { adb shell am broadcast -n "$app/fr.husi.ui.home.LookReceiver" --es step "$1" >/dev/null; sleep "${2:-3}"; }
start() { adb shell am force-stop $app; adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep "${1:-6}"; }
again() { adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep "${1:-3}"; }
shot() { adb exec-out screencap -p > "$out/$1.png"; echo "shot $1"; }
back() { adb shell input keyevent BACK; sleep 1; }
tap() {
  for _ in 1 2 3 4 5; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml $out/ui.xml >/dev/null 2>&1
    local at; at=$(python3 .e2e/find.py $out/ui.xml "$1") && { adb shell input tap $at; sleep "${2:-2}"; return 0; }
    sleep 1
  done
  echo "no '$1' on screen"; return 1
}
dark() { adb shell cmd uimode night "$1" >/dev/null; sleep 3; }

adb install -r -g apk/qanat-look.apk
adb shell cmd appops set $app ACTIVATE_VPN allow
adb shell svc power stayon true; adb shell wm dismiss-keyguard
adb shell settings put system screen_off_timeout 1800000
size 1080x2340 420
adb shell settings put secure navigation_mode 2 || true
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1
start 8; step seed 6
case "${1:-1}" in
1)
  dark no; start; shot 01-home-off-light
  adb shell screenrecord --time-limit 9 --size 540x1170 /sdcard/on.mp4 & sleep 1; tap Connect 0; sleep 8; wait %+
  adb pull /sdcard/on.mp4 $out/ >/dev/null; ffmpeg -loglevel error -i $out/on.mp4 -vf "fps=6,scale=180:-1,tile=9x6" -frames:v 1 $out/02-connecting-frames.png
  (for _ in 1 2 3; do curl -s -m 20 -o /dev/null https://speed.cloudflare.com/__down?bytes=1000; done) &
  adb shell am start -a android.intent.action.VIEW -d https://example.com >/dev/null 2>&1; sleep 4; again 4
  shot 03-home-on-light
  tap "This month" 3; shot 04-usage; back
  adb shell input swipe 540 1400 540 300 300; sleep 2; shot 05-connections
  tap Edit 3; shot 06-profile-editor; back
  tap More 2; shot 07-connections-menu; back
  tap Group 3; shot 08-groups; back; back
  dark yes; again; shot 11-home-on-dark
  tap Settings 3; shot 12-settings-dark; back
  step disconnect 4; shot 13-home-off-dark
  step blocked 2; shot 22-home-blocked-dark
  dark no; again; shot 23-home-blocked-light
  ;;
2)
  dark no; start
  tap Settings 3; shot 24-settings
  adb shell input swipe 540 1700 540 300 300; sleep 2; shot 27-settings-end
  tap "Advanced settings" 3; shot 25-advanced
  tap "App Settings" 3; shot 26-app-settings; back
  tap "DNS Settings" 3; shot 31-dns; back; back
  adb shell input swipe 540 1700 540 300 300; sleep 2; tap "About Qanat" 3; shot 29-about; back; back; back
  dark yes; start; tap Settings 3; shot 32-settings-dark
  tap "Hotspot and USB" 3; shot 28-hotspot-dark; back
  tap "Kill switch" 1; shot 33-kill-switch-on-dark; tap "Kill switch" 1
  tap "Android’s own kill switch" 2; shot 36-hint-dark; back
  adb shell input swipe 540 1700 540 300 300; sleep 2; shot 37-settings-end-dark; back
  dark no
  adb shell cmd locale set-app-locales $app --user 0 --locales ar; sleep 1; start; shot 14-home-ar
  tap إعدادات 3; shot 15-settings-ar; back
  adb shell input swipe 540 1400 540 300 300; sleep 2; shot 30-connections-ar; back
  size 720x1280 320; start; shot 16-home-ar-small
  adb shell cmd locale set-app-locales $app --user 0 --locales en; start; shot 17-home-small
  adb shell settings put system font_scale 1.5; start; shot 18-home-small-largetext
  size 1080x2340 420; start; shot 19-home-largetext; tap Settings 3; shot 20-settings-largetext; back
  adb shell settings put system font_scale 1.0; size 2340x1080 420; start; shot 21-home-wide
  ;;
3)
  # The way to the Groups page that crashed once.
  dark no; start; tap Connect 7
  for round in 1 2 3 4; do
    adb shell am start -a android.intent.action.VIEW -d https://example.com >/dev/null 2>&1; sleep 4; again 4
    tap "This month" 3; back
    adb shell input swipe 540 1400 540 300 300; sleep 2
    tap Edit 3; back; tap More 2; back
    tap Group 3; shot 4$round-groups; back; back
  done
  ;;
4)
  dark no; start; tap Settings 3
  tap Theme 3; shot 34-theme; back
  adb shell input swipe 540 1700 540 300 300; sleep 2
  tap Backup 3; shot 33-backup; back
  tap "App Update" 3; shot 35-app-update; back
  tap "Advanced settings" 3
  for page in "Route Options" "Protocol Settings" "Inbound Settings" "Misc Settings" "NTP Client Settings" "Remote control" Network Plugin; do
    tap "$page" 3; shot "5-$(echo $page | tr ' ' -)"; back
  done
  ;;
esac
echo "=== crashes"
adb logcat -d | grep -E "FATAL EXCEPTION|QanatLook|E Thread\[" | cut -c1-400 | head -150
for picture in $out/*.png; do
  echo "PICTURE $(basename "$picture" .png)"
  convert "$picture" -resize "$([[ $picture == *frames* ]] && echo 1620x || echo 540x)" -quality 82 jpg:- | base64 -w 8000
done
echo "END PICTURES"
