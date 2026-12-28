#!/usr/bin/env bash
# What the shell, and so Shizuku, may do about battery. Commands run as the shell; only the traffic checks use su.
set -uo pipefail
. .e2e/lib.sh
setup
adb shell id | cut -c1-40
adb shell dumpsys battery unplug
pause=8 step connect
a=$(uid $chrome); b=$(uid $maps); q=$(uid $app); echo "chrome $a maps $b qanat $q"
run() { echo "\$ $*"; adb shell "$*; echo \"  exit \$?\"" 2>&1 </dev/null | head -${lines:-6}; }

say "1. battery statistics"
run "dumpsys batterystats --reset"
for i in 1 2 3; do way $a; done
adb shell input keyevent SLEEP; sleep 20; adb shell input keyevent WAKEUP
time adb shell dumpsys batterystats --usage > $out/usage.txt 2>&1; wc $out/usage.txt; head -12 $out/usage.txt; grep -E "u0a$((q - 10000))|UID $q" $out/usage.txt | head -5
time adb shell dumpsys batterystats --checkin > $out/checkin.txt 2>&1; wc $out/checkin.txt; grep -E "^9,$q,l," $out/checkin.txt | head -20
grep -E "^9,0,l,(bt|gn|m|dc|gmcd|gwfcd|wr|kwl|wua)," $out/checkin.txt | head -20
lines=30 run "dumpsys batterystats $app | grep -iE 'wake|mobile|wi-?fi|cpu|total run' | head -30"

say "2. block one app's network while the VPN is on"
run "cmd connectivity help | grep -iE -A3 'chain3|package-networking|trafficcontroller|background'"
echo "before: maps $(way $b), chrome $(way $a)"
run "cmd connectivity set-chain3-enabled true"; run "cmd connectivity set-package-networking-enabled false $maps"
echo "MEASURED blocked: maps $(way $b), chrome $(way $a), qanat itself $(way $q)"
run "cmd connectivity get-package-networking-enabled $maps"
run "cmd connectivity set-package-networking-enabled false $app"; echo "MEASURED Qanat's own app blocked: chrome $(way $a)"
run "cmd connectivity set-package-networking-enabled true $app"; echo "back: chrome $(way $a)"
run "cmd connectivity set-chain3-enabled false"; echo "MEASURED undone: maps $(way $b)"

say "3. data saver per app"
run "cmd netpolicy add restrict-background-blacklist $b"; run "cmd netpolicy list restrict-background-blacklist"; run "cmd netpolicy remove restrict-background-blacklist $b"

say "4. background limits per app"
run "cmd appops get $maps RUN_ANY_IN_BACKGROUND"; run "cmd appops set $maps RUN_ANY_IN_BACKGROUND ignore"; run "cmd appops get $maps RUN_ANY_IN_BACKGROUND"
run "am get-standby-bucket $maps"; run "am set-standby-bucket $maps restricted"; run "am get-standby-bucket $maps"
adb shell input keyevent SLEEP; sleep 45; adb shell input keyevent WAKEUP
echo "MEASURED restricted, screen was off 45 s: maps $(way $b)"
adb shell monkey -p $maps -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6; adb shell input keyevent HOME; sleep 2
run "am get-standby-bucket $maps"
run "cmd appops set $maps RUN_ANY_IN_BACKGROUND default"; run "cmd appops get $maps RUN_ANY_IN_BACKGROUND"

say "5. sleep sooner (Doze settings)"
get() { adb shell dumpsys deviceidle | grep -E "^ +(light_after_inactive_to|light_idle_to|inactive_to|idle_after_inactive_to|sensing_to|locating_to)=" | tr -s ' \n' ' '; echo; }
echo "default: $(get)"
run "settings put global device_idle_constants light_after_inactive_to=15000,inactive_to=60000"; sleep 1; echo "MEASURED with settings: $(get)"
run "settings delete global device_idle_constants"; sleep 1; echo "undone: $(get)"
run "device_config put device_idle light_after_inactive_to 15000"; sleep 1; echo "MEASURED with device_config: $(get)"
run "device_config delete device_idle light_after_inactive_to"; sleep 1; echo "undone: $(get)"
run "device_config get_sync_disabled_for_tests"

say "6. Doze and Qanat, without a battery exemption"
run "dumpsys deviceidle whitelist +$chrome"; adb shell dumpsys deviceidle whitelist | grep -c $app
adb shell input keyevent SLEEP; sleep 4
run "dumpsys deviceidle force-idle light"; sleep 4; echo "MEASURED light Doze: exempt chrome $(way $a), maps $(way $b)"; adb shell dumpsys deviceidle unforce >/dev/null
adb shell input keyevent SLEEP; sleep 2; run "dumpsys deviceidle force-idle"; sleep 4; echo "MEASURED deep Doze: exempt chrome $(way $a), maps $(way $b), $(adb shell dumpsys deviceidle get deep)"
adb shell dumpsys deviceidle unforce >/dev/null; adb shell input keyevent WAKEUP; run "dumpsys deviceidle whitelist -$chrome"

say "7. phone settings"
for k in mobile_data_always_on wifi_scan_always_enabled ble_scan_always_enabled wifi_scan_throttle_enabled adaptive_battery_management_enabled network_recommendations_enabled captive_portal_mode; do echo "$k = $(adb shell settings get global $k)"; done
run "settings put global mobile_data_always_on 0"; run "settings get global mobile_data_always_on"; adb shell dumpsys connectivity | grep -iE "always.?on|cellular.*request" | head -5
run "settings delete global mobile_data_always_on"
run "cmd power help | grep -iE 'mode|saver|suppress'"; run "dumpsys power | grep -iE 'low.?power|LightDeviceIdle' | head -5"

say "8. after a restart"
adb shell cmd connectivity set-chain3-enabled true; adb shell cmd connectivity set-package-networking-enabled false $maps; adb shell cmd appops set $maps RUN_ANY_IN_BACKGROUND ignore; adb shell am set-standby-bucket $maps restricted
adb shell settings put global device_idle_constants light_after_inactive_to=15000; adb shell device_config put device_idle inactive_to 60000; sleep 12
adb reboot; sleep 10; timeout 100 adb wait-for-device; timeout 120 adb shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done'; sleep 5
run "cmd connectivity get-chain3-enabled"; run "cmd connectivity get-package-networking-enabled $maps"; run "cmd appops get $maps RUN_ANY_IN_BACKGROUND"; run "am get-standby-bucket $maps"; echo "$(get)"
exit 0
