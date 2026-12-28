#!/usr/bin/env bash
# Do quiet connections (like the ones that bring messages) live through Doze inside Qanat?
set -uo pipefail
. .e2e/lib.sh
setup; adb shell dumpsys battery unplug
a=$(uid $chrome); b=$(uid $maps); q=$(uid $app)
held() { ss -tn state established '( sport = :9100 )' | tail -n +2 | wc -l; }
hold() { local h=${2:-$door}; for i in 1 2 3 4 5 6 7 8 9 10; do adb shell "su $1 sh -c 'sleep 900 | nc -w 900 $h 9100' >/dev/null 2>&1 &" </dev/null; done; sleep 5; }
phone() { adb shell "su 0 ss -tnp state established '( dport = :9100 or dport = :1080 )'" 2>/dev/null | awk 'NR>1{print $4}' | sed 's/.*://' | sort | uniq -c | tr -s ' \n' ' '; }
clear_() { adb shell "su 0 pkill nc"; sleep 3; }
doze() { adb shell input keyevent SLEEP; sleep 3; adb shell dumpsys deviceidle force-idle $1 >/dev/null; sleep ${2:-12}; }
wake() { adb shell dumpsys deviceidle unforce >/dev/null; adb shell input keyevent WAKEUP; sleep 6; }
adb shell dumpsys deviceidle whitelist +$chrome >/dev/null
adb logcat -c
for exempt in no yes; do
  [ $exempt = yes ] && adb shell dumpsys deviceidle whitelist +$app >/dev/null
  pause=8 step connect
  for depth in light deep; do
    clear_; hold $a; echo "Qanat exempt: $exempt, $depth, an exempt app's quiet connections: start $(held)"
    doze $depth; echo "MEASURED   in Doze $(held)   phone ports: $(phone)"; wake; echo "MEASURED   after waking $(held)"
  done
  clear_; hold $b; echo "Qanat exempt: $exempt, deep, an ordinary app: start $(held)"; doze deep; echo "MEASURED   in Doze $(held)"; wake
  pause=4 step disconnect
done
clear_; hold $a; echo "no VPN, exempt app: start $(held)"; doze deep; echo "MEASURED   in Doze $(held)"; wake
clear_; hold $b; echo "no VPN, ordinary app: start $(held)"; doze deep; echo "MEASURED   in Doze $(held)"; wake
echo "--- log"; adb logcat -d | grep -iE "destroy.*socket|Destroyed [0-9]+ sockets|SOCK_DESTROY" | tail -30 | cut -c1-220
exit 0
