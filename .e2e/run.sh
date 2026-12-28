#!/usr/bin/env bash
# The whole way: Shizuku, Qanat, hotspot, a device on it, and the server its traffic must reach.
set -uo pipefail
app=io.github.karam360.qanat.hotspottest
shizuku=moe.shizuku.privileged.api
out=out; mkdir -p $out
failures=0
say() { echo; echo "=== $*"; }
check() { # name, expected exit status 0 or 1, command
  local name="$1" want="$2" got=0; shift 2
  "$@" || got=1
  if [ "$got" = "$want" ]; then echo "PASS: $name"; else echo "FAIL: $name"; failures=$((failures + 1)); fi
}
step() { adb shell am broadcast -n "$app/fr.husi.bg.hotspot.HotspotE2eReceiver" --es step "$1" >/dev/null; }
status() { adb logcat -d -s QanatE2e:I | grep "status Hotspot" | tail -1; }
await() { # pattern, seconds
  for _ in $(seq "$2"); do status | grep -q "$1" && return 0; sleep 1; done
  echo "still: $(status)"; return 1
}
shot() { adb exec-out screencap -p > "$out/$1.png"; }
tap() { # visible text
  for _ in 1 2 3 4 5 6 7 8 9 10 11 12; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
    local at; at=$(python3 .e2e/find.py "$out/ui.xml" "$1") && { adb shell input tap $at; sleep 2; return 0; }
    [ "${2:-}" = scroll ] && adb shell input swipe 160 480 160 250 400
    sleep 1
  done
  echo "no '$1' on screen"; return 1
}

say "server on this machine"
microsocks -i 127.0.0.1 -p 1080 > $out/socks.log 2>&1 &
(cd .e2e/client && CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -o ../../client.bin .)

say "Shizuku, as the shell user"
adb install -r -g shizuku.apk
adb install -r -g apk/qanat-e2e.apk
adb shell pm grant $app moe.shizuku.manager.permission.API_V23
adb shell cmd appops set $app ACTIVATE_VPN allow
adb shell svc power stayon true; adb shell wm dismiss-keyguard
lib=$(adb shell pm path $shizuku | sed 's/package://;s/base.apk//' | tr -d '\r')
adb shell "${lib}lib/x86_64/libshizuku.so" | tail -5
adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null
sleep 8; shot 1-start

say "connect"
step connect; sleep 10; shot 2-connected
adb shell dumpsys connectivity | grep -E "VPN CONNECTED|VPN\[" | cut -c1-200 | head -3

say "share"
# The hotspot takes this emulator's Wi-Fi, so the phone itself needs mobile data to stay online.
adb shell svc data enable
for _ in $(seq 60); do adb shell dumpsys connectivity | grep -q "ni{MOBILE.* CONNECTED\|ni{.*LTE.*CONNECTED\|Transports: CELLULAR.*VALIDATED" && break; sleep 1; done
# Its only Wi-Fi device cannot be a client and a hotspot, and now and then it goes back to its
# access point while the hotspot starts. That breaks any hotspot, so it leaves Wi-Fi first.
adb shell svc wifi disable; sleep 6
adb shell dumpsys connectivity | grep -oE "ni\{[A-Z_]+[^}]{0,40}|^Active default network: .*"
adb shell cmd wifi status | head -4
step share
check "sharing turns on" 0 await "phase=On" 60
status
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p' | tee $out/tether.txt
shot 3-sharing

if ! status | grep -q phase=On; then
  say "does this emulator's hotspot work at all?"
  adb logcat -d > $out/first.txt
  grep -E "QanatE2e|QanatHotspot|Tethering|SoftAp|hostapd|HostapdHal|WifiNative|WifiHAL|wificond|IpServer|netd" $out/first.txt | cut -c1-300 | tail -150
  adb shell am force-stop $app; adb shell pkill -9 -f shizuku; adb root; sleep 3; adb wait-for-device
  adb logcat -c
  adb shell cmd wifi start-softap Baseline wpa2 password123 -b 2; sleep 12
  adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p'
  adb logcat -d | grep -E "Tethering|SoftAp|hostapd|IpServer" | cut -c1-300 | tail -40
  exit 1
fi

adb root >/dev/null; sleep 3; adb wait-for-device
plug() { # a device: another network namespace whose cable ends in the hotspot's interface
  iface=$(adb shell dumpsys tethering | sed -nE 's/^ +([a-z0-9_]+) - TetheredState.*/\1/p' | head -1)
  gateway=$(adb shell ip -4 addr show "$iface" | sed -nE 's/.*inet ([0-9.]+)\/.*/\1/p' | head -1)
  mac=$(adb shell cat "/sys/class/net/$iface/address" | tr -d "\r")
  echo "hotspot is $iface $gateway"
  adb shell "ip link del guest0; ip netns del guest; set -e
    ip netns add guest
    ip link add guest0 type veth peer name cable0
    ip link set cable0 netns guest
    ip link set guest0 address $mac
    ip link set guest0 up
    tc qdisc add dev guest0 clsact
    tc filter add dev guest0 ingress protocol all prio 1 matchall action mirred ingress redirect dev $iface
    tc qdisc add dev $iface clsact || true
    tc filter del dev $iface egress prio 1 || true
    tc filter add dev $iface egress protocol all prio 1 matchall action mirred egress redirect dev guest0
    ip netns exec guest ip link set lo up
    ip netns exec guest ip link set cable0 up
    ip netns exec guest ip addr add ${gateway%.*}.77/24 dev cable0
    ip netns exec guest ip route add default via $gateway
    ip netns exec guest ping -c 1 -W 2 $gateway" 2>/dev/null | grep received
}
adb push client.bin /data/local/tmp/client >/dev/null; adb shell chmod 755 /data/local/tmp/client
adb shell "ip rule | grep testtun; ip addr | grep -A3 -E ' (test)?tun[0-9]+:'"

say "a device joins"
plug
guest() { adb shell "ip netns exec guest /data/local/tmp/client $gateway $1; echo status \$?" | tee $out/client.txt; grep -q "status 0" $out/client.txt; }
networks() { adb shell dumpsys connectivity | grep -oE "ni\{[A-Z_]+[^}]{0,40}|^Active default network: .*"; }
why() {
  echo "--- why"
  networks; adb shell "ping -c 1 -W 2 10.0.2.2 | tail -2"
  adb shell "ip netns exec guest /data/local/tmp/client 192.0.2.1 http://example.com/?direct
    ip netns exec guest /data/local/tmp/client 8.8.8.8 http://example.com/?google
    ip route show table testtun0; ip -s link show testtun0; ps -A | grep dnsmasq; ndc tether status; ndc tether dns list
    ip neigh show dev $iface; netstat -lnup 2>/dev/null | grep ':53 '; iptables -L tetherctrl_FORWARD -nv; iptables -t nat -L tetherctrl_nat_POSTROUTING -nv"
  adb shell dumpsys tethering | sed -n '/  Log:/,$p' | tail -40 | cut -c1-250
  adb logcat -d | grep -iE "dnsmasq|TetherController|netd +:|DnsResolver" | tail -20 | cut -c1-250
  echo "---"
}

check "a device opens a page" 0 guest http://example.com/
grep -q "status 0" $out/client.txt || why
check "its traffic went through Qanat's server" 0 grep -q "example.com\|:80" $out/socks.log
tail -5 $out/socks.log
check "a big page too" 0 guest http://speed.cloudflare.com/__down?bytes=20000000

say "reconnect with devices on"
step reload; sleep 12
check "sharing is still on" 0 await "phase=On" 5
check "the device is back" 0 guest http://example.com/

say "Shizuku goes away"
adb shell "pkill -9 -f shizuku_server; pkill -9 -f :hotspot"; sleep 2
status
check "the user is told" 0 await "ShizukuStopped" 5
check "the device still goes through Qanat" 0 guest http://example.com/
before=$(wc -l < $out/socks.log)
step unshare
check "turning off without Shizuku says the hotspot is still on" 0 await "HotspotLeftOn" 60
sleep 3
check "the device never falls back to the phone's own connection" 1 guest http://example.com/
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p' | tee $out/tether-left.txt
check "tethering still points at Qanat" 0 grep -q testtun $out/tether-left.txt

say "Shizuku is back"
adb shell "su 2000 ${lib}lib/x86_64/libshizuku.so" | tail -2; sleep 5
step share
check "sharing turns on again" 0 await "phase=On" 60
plug
check "the device is back" 0 guest http://example.com/
step disconnect
check "disconnecting Qanat ends sharing" 0 await "phase=Off" 60
status; sleep 3
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p' | tee $out/tether-off.txt
check "the hotspot is off" 1 grep -q "TetheredState" $out/tether-off.txt
check "the device is offline" 1 guest http://example.com/

say "what the page looks like"
step connect; sleep 8
adb shell am force-stop com.none >/dev/null 2>&1
tap Settings; tap "Hotspot sharing" scroll; sleep 1; shot 4-page
adb shell input tap 256 156 # its switch
check "the switch turns it on" 0 await "phase=On" 60
sleep 2; shot 5-page-on
plug
check "a device opens a page" 0 guest http://example.com/
adb shell input tap 256 156
check "the switch turns it off" 0 await "phase=Off, problem=null" 60
sleep 2; shot 6-page-off

adb logcat -d > $out/logcat.txt
say "log"
grep -E "QanatE2e|QanatHotspot|FATAL EXCEPTION|SoftApManager.*(started|stopped)|Found upstream" $out/logcat.txt | cut -c1-250 | head -80
for picture in $out/*.png; do
  echo "PICTURE $(basename "$picture" .png)"
  convert "$picture" -resize 400x -quality 45 jpg:- | base64 -w 6000
done
echo; echo "$failures failures"
[ "$failures" = 0 ]
