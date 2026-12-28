#!/usr/bin/env bash
# The kill switch, sharing over USB, the tiles and the home page.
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
blocked() { adb shell dumpsys notification --noredact | grep -q "Internet blocked"; }
connected() { adb shell dumpsys activity services $app | grep -q "VpnService" && adb logcat -d -s QanatE2e:I | grep "service " | tail -1 | grep -q Connected; }

connect() { step connect --es server 10.0.2.2.nip.io; } # by name, so that it has to be looked up
revive() { adb shell "su 2000 ${lib}lib/x86_64/libshizuku.so" | tail -1; sleep 4; }
say "without the kill switch"
connect; sleep 10
check "an app inside goes through Qanat" 0 page "$inside"
check "that is on the server's list" 0 test "$(served)" -gt 0
knock "$inside" off-idle; sleep 5; quiet
check "nothing goes around the VPN" 0 test "$(leaks off-idle)" = 0
knock "$inside" off-reload; for _ in 1 2 3; do step reload; sleep 6; done; quiet
echo "MEASURED: $(leaks off-reload) connections around the VPN in 3 reconnects without the kill switch"
knock "$inside" off-fail; sleep 1; step fail; sleep 5; quiet
check "after a drop the app is on the plain connection" 0 test "$(leaks off-fail)" -gt 0
check "and nothing is blocked" 1 blocked

adb shell settings put system notification_cooldown_enabled 0 # its own notice pushes ours down
say "with the kill switch"
step killswitch --es value on
connect; sleep 10
check "an app inside goes through Qanat" 0 page "$inside"
knock "$inside" on-reload; for _ in 1 2 3; do step reload; sleep 6; done; quiet
check "three reconnects let nothing out" 0 test "$(leaks on-reload)" = 0
check "and it is back" 0 page "$inside"
knock "$inside" on-fail; sleep 1; step fail; sleep 6
check "a drop lets nothing out" 0 test "$(leaks on-fail)" = 0
echo "MEASURED: $(leaks on-reload) in the reconnects, $(leaks on-fail) in the drop"
check "the app is offline" 1 page "$inside"
check "an app left out of Qanat stays online" 0 page "$outside"
check "the user is told" 0 blocked
adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 4; shot 1-blocked
check "the home page says so" 0 tap "Internet blocked"
adb shell cmd statusbar expand-notifications; sleep 2; shot 2-notification
tap Reconnect || { tap Expand; tap Reconnect || cat $out/ui.xml | tr ">" "\n" | grep -oE "text=\"[^\"]+\"|content-desc=\"[^\"]+\"" | head -40; }; adb shell cmd statusbar collapse; sleep 10
check "Reconnect brings it back" 0 page "$inside"
check "nothing went out meanwhile" 0 test "$(leaks on-fail)" = 0
check "the notice is gone" 1 blocked
quiet

step fail; sleep 5
adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 3
check "Unblock is on the home page" 0 tap Unblock; sleep 4
check "Unblock puts the app online without Qanat" 0 page "$inside"
check "the notice is gone" 1 blocked
check "no VPN is left" 1 vpn

say "Android ends Qanat's process"
connect; sleep 10
adb shell input keyevent HOME; sleep 2
knock "$inside" on-kill; sleep 2
date +%s.%N; adb shell 'pkill -9 -f hotspottest:bg'; sleep 25
check "the VPN comes back by itself" 0 within 40 vpn
check "through Qanat" 0 within 20 page "$inside"
quiet
echo "MEASURED: $(leaks on-kill) connections around the VPN when the process was killed"
grep on-kill $out/leaks.txt | sed -n '1p;$p'
step disconnect; sleep 4
check "disconnecting does not block" 0 page "$inside"
adb shell 'pkill -9 -f hotspottest:bg'; sleep 8
check "nor does it come back after that" 1 vpn
step killswitch --es value off

say "USB"
connect; sleep 8; leave_wifi
adb shell "ip link del rndis0; ip netns del usbpc; ip netns add usbpc; ip link add rndis0 type veth peer name pc0; ip link set pc0 netns usbpc; ip netns exec usbpc ip link set lo up; ip netns exec usbpc ip link set pc0 up" 2>/dev/null
adb shell "ps -A | grep -i shizuku"; step share --es method Usb; sleep 4
usb() { adb shell am broadcast -a android.hardware.usb.action.USB_STATE --ez connected "$1" --ez configured "$1" --ez rndis "$1" --ez host_connected false >/dev/null; }
usb true
check "USB sharing turns on" 0 await "Usb=On" 40
status
adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p'
adb shell dumpsys tethering | sed -n '/  Log:/,$p' | tail -15 | cut -c1-200
usbgate=$(adb shell ip -4 addr show rndis0 | sed -nE 's/.*inet ([0-9.]+)\/.*/\1/p' | head -1)
adb shell "ip netns exec usbpc ip addr add ${usbgate%.*}.$([ "${usbgate##*.}" = 77 ] && echo 78 || echo 77)/24 dev pc0; ip netns exec usbpc ip route add default via $usbgate" 2>/dev/null
computer() { adb shell "ip netns exec usbpc /data/local/tmp/client $usbgate http://example.com/; echo status \$?" | tee $out/page.txt; grep -q "status 0" $out/page.txt; }
n=$(served)
sleep 3
check "the computer opens a page" 0 computer
grep -q "status 0" $out/page.txt || {
  adb shell "ip netns exec usbpc ip addr; ip netns exec usbpc ip route; ip netns exec usbpc ping -c 2 -W 2 $usbgate; ip rule | grep -E 'rndis|testtun'; ip -s link show rndis0; ip -s link show testtun0; netstat -lnup | grep ':53 '; iptables -L tetherctrl_FORWARD -nv"
  adb logcat -d | grep -iE "dnsmasq|tetherInterface|TetherController|hotspot-in|QanatHot" | tail -20 | cut -c1-220
}
check "Shizuku's end is no surprise" 0 await "Usb=On" 1; revive # Android restarts adb for USB, and Shizuku with it
check "through Qanat" 0 test "$(served)" -gt "$n"
step share
check "the hotspot joins in" 0 await "Hotspot=On.*Usb=On\|Usb=On.*Hotspot=On" 60
plug
check "a device opens a page" 0 guest http://example.com/
check "the computer still does" 0 computer
step unshare --es method Usb; sleep 1; usb false
check "USB turns off alone" 0 await "Hotspot=On.*Usb=Off\|Usb=Off.*Hotspot=On" 30
sleep 2; adb shell dumpsys tethering | sed -n '/Tether state/,/Hardware offload/p'
check "the device is still online" 0 guest http://example.com/
check "the computer is not" 1 computer
step unshare
check "then the hotspot" 0 await "phases={}, problem=null" 40

say "tiles"
step disconnect; sleep 4
revive
vpntile=$app/fr.husi.bg.TileService; hotspottile=$app/fr.husi.bg.hotspot.HotspotTileService
for t in $hotspottile $vpntile; do adb shell cmd statusbar add-tile $t; done; sleep 3
panel() { adb shell cmd statusbar expand-settings; sleep 3; shot "$1"; }
click() { adb shell cmd statusbar expand-settings; sleep 2; adb shell cmd statusbar click-tile $1; sleep 2; }
top() { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | grep -q "$app"; }
adb shell input keyevent HOME; panel 3-tiles-off
click $hotspottile; sleep 3
check "with the VPN off the hotspot tile opens Qanat" 0 top; shot 4-tile-opened
adb shell input keyevent HOME
click $vpntile; sleep 8
check "the VPN tile connects" 0 vpn
click $hotspottile
check "the hotspot tile turns it on" 0 await "Hotspot=On" 60
panel 5-tiles-on
click $hotspottile
check "and off" 0 await "phases={}, problem=null" 40
adb shell cmd statusbar collapse; adb shell input keyevent HOME
adb shell "pkill -9 -f shizuku_server; pkill -9 -f :hotspot"; sleep 2
click $hotspottile; sleep 25
check "without Shizuku it opens the page that helps" 0 tap "Shizuku"; shot 6-tile-shizuku
adb shell input keyevent HOME
click $vpntile; sleep 4
check "the VPN tile disconnects" 1 vpn
adb shell cmd statusbar collapse

say "the home page"
revive
connect; sleep 8
adb shell am force-stop com.none; adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 4
adb shell input keyevent BACK; adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 4
shot 7-home
tap "Start hotspot" scroll
check "the home button starts the hotspot" 0 await "Hotspot=On" 60; shot 8-home-on
tap "Stop hotspot" scroll
check "and stops it" 0 await "phases={}, problem=null" 40
tap "Kill switch" scroll; sleep 1; shot 9-kill-switch
finish
