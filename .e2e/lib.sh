#!/usr/bin/env bash
# Shared by the emulator checks.
set -uo pipefail
app=io.github.karam360.qanat.hotspottest
shizuku=moe.shizuku.privileged.api
out=out; mkdir -p $out
failures=0
door=198.51.100.7
say() { echo; echo "=== $*"; }
check() { # name, expected exit status 0 or 1, command
  local name="$1" want="$2" got=0; shift 2
  "$@" || got=1
  if [ "$got" = "$want" ]; then echo "PASS: $name"; else echo "FAIL: $name"; failures=$((failures + 1)); fi
}
step() { local name="$1"; shift; adb shell am broadcast -n "$app/fr.husi.bg.hotspot.HotspotE2eReceiver" --es step "$name" "$@" >/dev/null; }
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
    [ "${2:-}" = scroll ] && adb shell input swipe 160 360 160 130 400
    sleep 1
  done
  echo "no '$1' on screen"; return 1
}

prepare() {
say "server on this machine"
# A public address that is really this machine. Whoever gets there did not come through the server,
# which runs as a user who may not go there.
sudo ip addr add $door/32 dev lo
sudo iptables -I OUTPUT -d $door -m owner --uid-owner nobody -j REJECT
sudo -u nobody microsocks -i 127.0.0.1 -p 1080 > $out/socks.log 2>&1 &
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
}
leave_wifi() {
# The hotspot takes this emulator's Wi-Fi, so the phone itself needs mobile data to stay online.
adb shell svc data enable
for _ in $(seq 60); do adb shell dumpsys connectivity | grep -q "ni{MOBILE.* CONNECTED\|ni{.*LTE.*CONNECTED\|Transports: CELLULAR.*VALIDATED" && break; sleep 1; done
# Its only Wi-Fi device cannot be a client and a hotspot, and now and then it goes back to its
# access point while the hotspot starts. That breaks any hotspot, so it leaves Wi-Fi first.
adb shell svc wifi disable; sleep 6
}
plug() { # a device: another network namespace whose cable ends in the hotspot's interface
  iface=$(adb shell dumpsys tethering | sed -nE 's/^ +([a-z0-9_]+) - TetheredState.*/\1/p' | grep -v rndis | head -1)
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
    ip netns exec guest ip addr add ${gateway%.*}.$([ "${gateway##*.}" = 77 ] && echo 78 || echo 77)/24 dev cable0
    ip netns exec guest ip route add default via $gateway
    ip netns exec guest ping -c 1 -W 2 $gateway" 2>/dev/null | grep received
}
guest() { adb shell "ip netns exec guest /data/local/tmp/client $gateway $1; echo status \$?" | tee $out/client.txt; grep -q "status 0" $out/client.txt; }
finish() {
adb logcat -d > $out/logcat.txt
say "log"
grep -E "QanatE2e|QanatHotspot|FATAL EXCEPTION|SoftApManager.*(started|stopped)|Found upstream" $out/logcat.txt | cut -c1-250 | head -80
for picture in $out/*.png; do
  echo "PICTURE $(basename "$picture" .png)"
  convert "$picture" -resize 400x -quality 45 jpg:- | base64 -w 6000
done
echo; echo "$failures failures"
sudo pkill microsocks; kill $(jobs -p) 2>/dev/null
[ "$failures" = 0 ]
}
