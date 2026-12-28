#!/usr/bin/env bash
# What Qanat itself does while nothing happens.
set -uo pipefail
. .e2e/lib.sh
setup; adb root >/dev/null; sleep 3; adb wait-for-device
adb push .e2e/ticks.sh /data/local/tmp/ticks.sh >/dev/null
sample() { # name, seconds
  adb shell sh /data/local/tmp/ticks.sh $app > $out/a.txt </dev/null; local t0=$(date +%s.%N); sleep "$2"
  adb shell sh /data/local/tmp/ticks.sh $app > $out/b.txt </dev/null; local t1=$(date +%s.%N)
  python3 .e2e/ticks.py $out/a.txt $out/b.txt $(echo "$t1 - $t0" | bc) "$1"
}
off() { adb shell input keyevent HOME; adb shell svc power stayon false; adb shell input keyevent SLEEP; sleep 15; adb shell dumpsys power | grep -m1 mWakefulness=; }
on() { adb shell input keyevent WAKEUP; adb shell svc power stayon true; adb shell wm dismiss-keyguard; sleep 3; }
front() { adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 6; }
adb shell dumpsys battery unplug
pause=8 step connect; front
say "connected, Qanat's home page on the screen"; sample "home page open" 60
adb shell input keyevent HOME; sleep 15; say "connected, Qanat left, screen on"; sample "left, screen on" 60
say "connected, screen off"; off; sample "screen off" 90
say "40 quiet connections"; on
u=$(uid $chrome); for i in $(seq 40); do adb shell "su $u sh -c 'sleep 900 | nc -w 900 $door 9100' >/dev/null 2>&1 &" </dev/null; done; sleep 8
echo "held: $(ss -tn state established '( sport = :9100 )' | tail -n +2 | wc -l)"
off; sample "screen off, 40 quiet connections" 90
echo "held after: $(ss -tn state established '( sport = :9100 )' | tail -n +2 | wc -l)"
say "deep Doze"; adb shell dumpsys deviceidle force-idle; sleep 5; sample "Doze" 60
echo "still held in Doze: $(ss -tn state established '( sport = :9100 )' | tail -n +2 | wc -l)"
adb shell dumpsys deviceidle unforce >/dev/null; on
say "kill switch on"; step killswitch --es value on; pause=10 step reload; off; sample "screen off, kill switch" 60
say "held by the kill switch, no VPN"; on; pause=5 step fail; off; sample "screen off, held" 60
on; step killswitch --es value off; step disconnect; say "disconnected"; off; sample "disconnected, screen off" 45
say "alarms, jobs, wake locks, services"
adb shell dumpsys alarm | grep -c "$app" ; adb shell dumpsys alarm | grep "$app" | head -5
adb shell dumpsys jobscheduler | grep -E "JOB .*$app" | head -5
adb shell dumpsys power | grep -iE "wake_lock.*(husi|qanat)" | head
adb shell dumpsys activity services $app | grep -E "ServiceRecord|isForeground" | head -12
exit 0
