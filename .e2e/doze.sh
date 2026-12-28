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
detail() { adb logcat -d | grep -E "Destroyed live tcp sockets for uids=.*10000|Destroyed [1-9][0-9]* sockets" | tail -4 | while read -r l; do
  n=$(echo "$l" | grep -oE "Destroyed [0-9]+ sockets"); [ -n "$n" ] && echo "     $n"
  echo "$l" | grep -q exemptUids && { for u in $a $q; do echo "$l" | grep -qE "[ {]$u[,}]" && echo "     $u spared" || echo "     $u NOT spared"; done; }
done; adb logcat -c; }
echo "chrome $a, qanat $q"
sleep 60 # let the emulator's own start-up traffic settle
for round in 1 2 3; do for exempt in yes no; do
  sign=-; [ $exempt = yes ] && sign=+
  adb shell dumpsys deviceidle whitelist $sign$app >/dev/null
  pause=6 step connect
  for depth in light deep; do
    clear_; hold $a; adb logcat -c; s0=$(held); p0=$(phone)
    doze $depth 8; s1=$(held); p1=$(phone); d=$(detail); wake; echo "MEASURED round $round, Qanat exempt $exempt, $depth: $s0 before, $s1 in Doze, $(held) after waking | $p0 -> $p1"; [ $s1 = 10 ] || echo "$d"
  done
  pause=3 step disconnect
done; done
exit 0
