#!/usr/bin/env bash
# Where does the one connection per reconnect come from?
. .e2e/lib.sh
prepare
python3 .e2e/leaks.py >/dev/null 2>&1 </dev/null &
touch $out/leaks.txt
adb root >/dev/null; sleep 3; adb wait-for-device
adb shell "su 2000 ${lib}lib/x86_64/libshizuku.so" | tail -1 # the last one ended with adb's shell
# Android 15 takes the network from apps in the background, and these only pretend to be running.
adb shell dumpsys deviceidle whitelist +$shizuku +com.android.chrome
adb push client.bin /data/local/tmp/client >/dev/null; adb shell chmod 755 /data/local/tmp/client
uid() { adb shell pm list packages -U "$1" | sed -nE "s/^package:$1 uid:([0-9]+).*/\1/p" | head -1; }
inside=$(uid $shizuku); outside=$(uid com.android.chrome)
echo "app inside the VPN: $inside, app outside: $outside"
page() { adb shell "su $1 /data/local/tmp/client 8.8.8.8 http://example.com/; echo status \$?" | tee $out/page.txt; grep -q "status 0" $out/page.txt; }
served() { grep -c "example.com\|:80" $out/socks.log; }
# An app that knocks at this machine all the time. Behind the VPN nobody answers there.
knock() { adb shell "su $1 sh -c 'while :; do echo $2 | timeout 1 nc $door 9099; sleep 0.1; done'" >/dev/null 2>&1 </dev/null & }
quiet() { adb shell 'pkill -9 -f 9099' </dev/null; sleep 1; }
leaks() { grep -c " $1$" $out/leaks.txt; }
vpn() { adb shell dumpsys connectivity | grep -E "ni\{VPN CONNECTED" | grep -q .; }
within() { local s="$1"; shift; for _ in $(seq "$s"); do "$@" && return 0; sleep 1; done; return 1; }

step level; sleep 1; adb shell 'pkill -9 -f hotspottest:bg'; sleep 6
step killswitch --es value on
step connect --es server 10.0.2.2.nip.io; sleep 10
adb shell 'cat > /data/local/tmp/watch.sh' <<'EOS'
last=
while :; do
  now="$(ip -o link show | grep -oE ' tun[0-9]+: <[^>]*>' | tr '\n' ' ') $(ip rule | grep -E 'uidrange 10|tun' | tr '\t\n' ' ;') $(for t in tun0 tun1 tun2 tun3 tun4; do echo -n "$t:"; ip route show table $t 2>/dev/null | tr '\n' ,; done)"
  [ "$now" = "$last" ] || echo "WATCH $(date +%s.%N) $now"
  last="$now"
done
EOS
adb shell sh /data/local/tmp/watch.sh > $out/watch.txt 2>&1 </dev/null &
knock "$inside" diag; sleep 4
for _ in 1 2 3; do echo "RELOAD $(adb shell date +%s.%N)"; step reload; sleep 6; done; quiet
adb shell pkill -f watch.sh
echo "--- leaks"; cat $out/leaks.txt
echo "--- watch"; cut -c1-900 $out/watch.txt
echo "--- clock here $(date +%s.%N) there $(adb shell date +%s.%N)"
echo "--- system"; adb logcat -d -v epoch | grep -E " Vpn |Vpn  *:|ConnectivityService.*(VPN|tun)|netd.*(tun|Vpn|network(Create|Add|Remove|Destroy))|QanatE2e" | tail -60 | cut -c1-260
echo "--- engine"; adb shell "cat /sdcard/Android/data/$app/files/stderr.log" | grep -vE '^\s*["{}\]]' | tail -400 | cut -c1-260
