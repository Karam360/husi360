#!/usr/bin/env bash
# The whole way: Shizuku, Qanat, hotspot, a device on it, and the server its traffic must reach.
. .e2e/lib.sh
prepare

say "connect"
step connect; sleep 10; shot 2-connected
adb shell dumpsys connectivity | grep -E "VPN CONNECTED|VPN\[" | cut -c1-200 | head -3

say "share"
leave_wifi
adb shell dumpsys connectivity | grep -oE "ni\{[A-Z_]+[^}]{0,40}|^Active default network: .*"
adb shell cmd wifi status | head -4
step share
check "sharing turns on" 0 await "Hotspot=On" 60
status
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p' | tee $out/tether.txt
shot 3-sharing

if ! status | grep -q Hotspot=On; then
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
adb push client.bin /data/local/tmp/client >/dev/null; adb shell chmod 755 /data/local/tmp/client
adb shell "ip rule | grep testtun; ip addr | grep -A3 -E ' (test)?tun[0-9]+:'"

say "a device joins"
plug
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
check "sharing is still on" 0 await "Hotspot=On" 5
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
check "sharing turns on again" 0 await "Hotspot=On" 60
plug
check "the device is back" 0 guest http://example.com/
step disconnect
check "disconnecting Qanat ends sharing" 0 await "phases={}" 60
status; sleep 3
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p' | tee $out/tether-off.txt
check "the hotspot is off" 1 grep -q "TetheredState" $out/tether-off.txt
check "the device is offline" 1 guest http://example.com/

say "what the page looks like"
step connect; sleep 8
adb shell am force-stop com.none >/dev/null 2>&1
adb shell am start -n $app/fr.husi.ui.MainActivity --ez fr.husi.extra.HOTSPOT_PAGE true >/dev/null; sleep 4; shot 4-page
tap "Wi‑Fi hotspot"
check "the switch turns it on" 0 await "Hotspot=On" 60
sleep 2; shot 5-page-on
plug
check "a device opens a page" 0 guest http://example.com/
tap "Wi‑Fi hotspot"
check "the switch turns it off" 0 await "phases={}, problem=null" 60
sleep 2; shot 6-page-off

finish
