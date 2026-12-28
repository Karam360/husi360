#!/usr/bin/env bash
# Which way apps go: into Qanat (the server's log says so) or around it (they reach this machine).
set -uo pipefail
app=io.github.karam360.qanat.bypasstest
shizuku=moe.shizuku.privileged.api
door=11.22.33.44
out=out; mkdir -p $out; touch $out/door.txt $out/socks.log
failures=0
say() { echo; echo "=== $*"; }
step() { local name="$1"; shift; adb shell am broadcast -n "$app/fr.husi.bg.BypassE2eReceiver" --es step "$name" "$@" >/dev/null; sleep "${pause:-2}"; }
state() { adb logcat -d -s QanatE2e:I | grep "after " | tail -1 | sed 's/.*after //'; }
shot() { adb exec-out screencap -p > "$out/$1.png"; echo "shot $1"; }
expect() { # name, wanted, got
  if [ "$2" = "$3" ]; then echo "AS SAID: $1 ($3)"; else echo "NOT AS SAID: $1 (said $2, is $3)"; failures=$((failures + 1)); fi
}
uid() { adb shell pm list packages -U --user "${2:-0}" "$1" | sed -nE "s/^package:$1 uid:([0-9]+).*/\1/p" | head -1; }
way() { # uid, host: which way does a connection of this app go?
  local tag before; tag="knock$(date +%s%N)"
  before=$(wc -l < $out/socks.log)
  adb shell "su $1 sh -c 'echo $tag | timeout 4 nc -w 2 ${2:-$door} 9099'" >/dev/null 2>&1 </dev/null; sleep 1
  if tail -n +$((before + 1)) $out/socks.log | grep -q ":9099"; then echo qanat
  elif grep -q " $tag$" $out/door.txt; then echo around
  else echo nowhere; fi
}
site() { # uid, name: the same for a web page, whose name a rule can see
  local before; tag="page$(date +%s%N)"
  before=$(wc -l < $out/socks.log)
  adb shell "su $1 sh -c 'printf \"GET /$tag HTTP/1.1\\r\\nHost: $2\\r\\n\\r\\n\" | timeout 4 nc -w 2 $2 9099'" >/dev/null 2>&1 </dev/null; sleep 1
  if tail -n +$((before + 1)) $out/socks.log | grep -q ":9099"; then echo qanat
  elif grep -q "/$tag " $out/door.txt; then echo around
  else echo nowhere; fi
}
named() { adb shell "su $1 ping -c 1 -W 1 $2" 2>/dev/null </dev/null | sed -nE '1s/^PING [^(]*\(([0-9.]+)\).*/\1/p'; }
fake() { case "$(named "$1" "$2")" in 198.51.100.*) echo qanat;; "") echo nothing;; *) echo network;; esac; }
connect() { step disconnect; pause=6 step connect; }
tap() { # visible text
  for _ in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1
    local at; at=$(python3 .e2e/find.py "$out/ui.xml" "$1") && { adb shell input tap $at; sleep 2; return 0; }
    sleep 1
  done
  echo "no '$1' on screen"; tr '>' '\n' < $out/ui.xml | grep -oE '(text|content-desc)="[^"]+"' | sort -u | head -40; return 1
}
texts() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$out/ui.xml" >/dev/null 2>&1; tr '>' '\n' < $out/ui.xml | grep -oE '(text|content-desc)="[^"]+"' | cut -c1-160 | awk '!s[$0]++' | head -45; }

say "set-up"
sudo ip addr add $door/32 dev lo
sudo -u nobody stdbuf -oL -eL microsocks -i 127.0.0.1 -p 1080 > $out/socks.log 2>&1 &
python3 .e2e/door.py > $out/door.log 2>&1 &
adb install -r -g apk/qanat-e2e.apk
adb install -r -g shizuku.apk
adb shell cmd appops set $app ACTIVATE_VPN allow
adb shell svc power stayon true; adb shell wm dismiss-keyguard
adb shell wm size 1080x2340; adb shell wm density 420
adb root >/dev/null; sleep 3; adb wait-for-device
chrome=com.android.chrome; maps=com.google.android.apps.maps; youtube=com.google.android.youtube
adb shell dumpsys deviceidle whitelist +$shizuku +$chrome +$maps +$youtube +$app >/dev/null
adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8
a=$(uid $chrome); b=$(uid $maps); c=$(uid $youtube); s=$(uid $shizuku); q=$(uid $app)
echo "chrome $a, maps $b, youtube $c, shizuku $s, qanat $q"
step server; step apps --es mode off
expect "with Qanat off an app goes straight out" around "$(way $a)"

if [ "${1:-1}" = 1 ]; then
say "the list is off"
connect
expect "every app uses Qanat" qanat "$(way $a)"
expect "and its names" qanat "$(fake $a example.com)"
expect "Qanat's own traffic" qanat "$(way $q)"

say "Bypass with nothing ticked"
step apps --es mode skip; connect
expect "every app uses Qanat" qanat "$(way $a)"

say "Bypass with Chrome ticked"
step apps --es mode skip --es apps $chrome; connect
expect "Chrome goes around" around "$(way $a)"
expect "Chrome's names are asked outside" network "$(fake $a example.com)"
expect "Chrome by name" around "$(way $a $door.nip.io)"
expect "another app uses Qanat" qanat "$(way $b)"
expect "and its names" qanat "$(fake $b example.com)"
adb shell "ip rule | grep -E 'tun|unreach|prohibit' | head; ip route get 8.8.8.8 uid $a; ip route get 8.8.8.8 uid $b; ip -6 route get 2001:4860:4860::8888 uid $a; ip -6 route get 2001:4860:4860::8888 uid $b" 2>&1

say "Proxy with Chrome ticked"
step apps --es mode only --es apps $chrome; connect
expect "Chrome uses Qanat" qanat "$(way $a)"
expect "another app goes around" around "$(way $b)"
expect "and its names" network "$(fake $b example.com)"

say "Proxy with nothing ticked"
step apps --es mode only; connect
echo "MEASURED: chrome $(way $a), maps $(way $b), youtube $(way $c), qanat itself $(way $q)"
adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 4; shot 1-nothing-ticked; texts

say "the list is changed while connected"
step apps --es mode skip; connect
step apps --es mode skip --es apps $chrome; sleep 4
echo "MEASURED: before a reconnect Chrome goes $(way $a)"
pause=8 step reload
expect "after a reconnect Chrome goes around" around "$(way $a)"

say "an app is installed again while connected"
adb uninstall $shizuku >/dev/null
step apps --es mode only --es apps $shizuku,$chrome; connect
adb install -g shizuku.apk >/dev/null; sleep 12; s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null
expect "Proxy: a ticked app uses Qanat after it is installed" qanat "$(way $s)"
adb install -r -g shizuku.apk >/dev/null; sleep 12
expect "and after an update" qanat "$(way $(uid $shizuku))"
step apps --es mode skip --es apps $shizuku; connect
expect "Bypass: a ticked app goes around" around "$(way $s)"
adb uninstall $shizuku >/dev/null; adb install -g shizuku.apk >/dev/null; sleep 12; s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null
expect "Bypass: it still does after it is installed again" around "$(way $s)"

say "Add newly installed apps"
adb uninstall $shizuku >/dev/null
step autoadd --es value on; step apps --es mode only --es apps $chrome; connect
adb install -g shizuku.apk >/dev/null; sleep 12; s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null
step look; echo "MEASURED, Proxy, window open: $(state); the new app goes $(way $s)"
adb uninstall $shizuku >/dev/null; step apps --es mode only --es apps $chrome; connect
adb shell input keyevent HOME; adb shell "ps -A -o PID,NAME | grep $app"
main=$(adb shell "ps -A -o PID,NAME | grep '$app\$'" | awk '{print $1}'); adb shell kill -9 $main; sleep 2
adb install -g shizuku.apk >/dev/null; sleep 12; s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null
step look; echo "MEASURED, Proxy, window process gone: $(state); the new app goes $(way $s)"
adb uninstall $shizuku >/dev/null; step apps --es mode skip; connect
adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 5
adb install -g shizuku.apk >/dev/null; sleep 12; s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null
step look; echo "MEASURED, Bypass: $(state); the new app goes $(way $s)"
step autoadd --es value off

elif [ "$1" = 2 ]; then
connect # the first start makes the default rules
say "rules"
step apps --es mode off
step rule --es app $chrome --es to direct; step rule --es domain full:$door.nip.io --es to direct; connect
expect "a rule sends one app around" around "$(way $a)"
expect "another app uses Qanat" qanat "$(way $b)"
expect "a rule sends one web page around" around "$(site $b $door.nip.io)"
expect "another web page uses Qanat" qanat "$(site $b $door.sslip.io)"
echo "MEASURED: something else than a web page of that site goes $(way $b $door.nip.io)"
expect "another site uses Qanat" qanat "$(way $b $door.sslip.io)"
echo "MEASURED: names of the direct app come from $(fake $a example.com), of the direct site from $(fake $b $door.nip.io)"
step norules; step rule --es app $chrome --es to direct; step apps --es mode only --es apps $maps; connect
expect "a direct rule for an app that is not ticked" around "$(way $a)"
step norules; step rule --es app $chrome --es to proxy; step apps --es mode skip --es apps $chrome; connect
echo "MEASURED: an app ticked under Bypass that also has a rule goes $(way $a)"
step norules; step rule --es app $chrome --es action bypass --es to proxy; step apps --es mode off; connect
echo "MEASURED: a rule with the action bypass, to proxy: $(way $a)"
step norules; step rule --es app $chrome --es action bypass --es to direct; connect
echo "MEASURED: a rule with the action bypass, to direct: $(way $a)"
step norules

say "Bypass LAN"
step apps --es mode off; step lan --es value outside; connect
expect "this network's own addresses are reached" around "$(way $a 10.0.2.2)"
adb shell "for t in 10.0.2.2 192.168.1.1 100.64.0.1 224.0.0.251 1.1.1.1 192.169.0.1 9.9.9.9 172.15.0.1 172.32.0.1; do ip route get \$t uid $a | head -1; done; ip -6 route get fd00::1 uid $a; ip -6 route get 2606:4700::1111 uid $a" 2>&1
step lan --es value inside; connect
expect "and with the switch off, by the rule for the local network" around "$(way $a 10.0.2.2)"
adb shell "ip route get 10.0.2.2 uid $a | head -1"
step lan --es value outside

say "IPv4 only"
step strategy --es value ipv4_only; step apps --es mode skip --es apps $chrome; connect
adb shell "ip -6 route get 2001:4860:4860::8888 uid $a; ip -6 route get 2001:4860:4860::8888 uid $b; ip -6 rule | grep -vE 'local|main' | head -30" 2>&1
step strategy --es value '""'

connect; adb shell "ip rule | grep -c tun0"
say "the kill switch"
step killswitch --es value on; step apps --es mode skip --es apps $chrome; connect
step fail; sleep 4
expect "a ticked app stays online after a drop" around "$(way $a)"
expect "another app does not" nowhere "$(way $b)"
step disconnect; step killswitch --es value off

say "a work profile and a cloned app"
step apps --es mode off; connect
work=$(adb shell pm create-user --profileOf 0 --managed work | grep -oE '[0-9]+$'); adb shell am start-user -w "$work"
adb install --user "$work" -g shizuku.apk >/dev/null; sleep 5; w=$(uid $shizuku "$work"); echo "work profile $work, app $w"
echo "MEASURED: an app in the work profile goes $(way "$w")"
adb shell "ip rule | grep tun | head -5"
adb shell pm remove-user "$work"
clone=$(adb shell pm create-user --profileOf 0 --user-type android.os.usertype.profile.CLONE clone | tee /dev/stderr | grep -oE '[0-9]+$')
if [ -n "$clone" ]; then
  adb shell am start-user -w "$clone"; adb shell pm install-existing --user "$clone" $shizuku; sleep 3; w=$(uid $shizuku "$clone")
  echo "MEASURED: a cloned app ($w) goes $(way "$w")"; adb shell pm remove-user "$clone"
fi

say "what the pages say, and copying the list"
step disconnect; step apps --es mode skip --es apps $chrome,$maps
adb shell am force-stop $app; adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
tap Settings; shot 2-settings; texts; tap "Choose apps"; sleep 4; shot 3-bypass; texts
step look; before=$(state); echo "before: $before"
tap Copy; tap "Import from Clipboard"; sleep 4; step look; echo "after copy and paste: $(state)"; shot 4-pasted
expect "pasting the copied list changes nothing" "${before#*: }" "$(state | sed 's/^[^:]*: //')"
step apps --es mode only --es apps $chrome,$maps; sleep 2; step look; before=$(state)
tap Copy; tap "Import from Clipboard"; sleep 4; step look
expect "nor under Proxy" "${before#*: }" "$(state | sed 's/^[^:]*: //')"
step clip --es value "nothing_to_do_with_apps"; adb shell input tap 540 60; tap "Import from Clipboard"; sleep 3; step look
expect "other text on the clipboard changes nothing" "${before#*: }" "$(state | sed 's/^[^:]*: //')"
step apps --es mode skip --es apps $maps; sleep 2; step clip --es value $chrome; tap "Import from Clipboard"; sleep 3; step look
echo "MEASURED: pasting a bare app name under Bypass: $(state)"
tap Proxy; sleep 2; shot 5-proxy; texts | head -20
adb shell input keyevent BACK; sleep 2; shot 6-settings-proxy; texts | grep -A2 "Choose apps"
step apps --es mode only; sleep 2; texts | grep -A2 "Choose apps"
step apps --es mode skip; sleep 2; texts | grep -A2 "Choose apps"
step apps --es mode skip --es apps $chrome; sleep 2; texts | grep -A2 "Choose apps"
adb shell cmd locale set-app-locales $app --user 0 --locales ar; sleep 2
adb shell am force-stop $app; adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 6
tap إعدادات; shot 7-settings-ar; tap "اختيار التطبيقات"; sleep 4; shot 8-bypass-ar

elif [ "$1" = 4 ]; then
rules() { adb shell "ip rule | grep '13000.*uidrange'" | grep -oE "uidrange [0-9-]+" | tr '\n' ' '; echo; }
try() { # name
  echo "--- $1"; adb shell log -t QanatMark "$1"; date -u +%T; rules
  adb install -g shizuku.apk >/dev/null; for t in 3 6 10 20; do sleep 4; echo "after ~$t s, app $(uid $shizuku): $(rules)"; done
  adb shell dumpsys activity processes | grep -E "Proc.*qanat|procstate.*qanat" | head -4
  echo "MEASURED: $1: chrome goes $(way $a), the installed app $(way "$(uid $shizuku)")"
  adb logcat -d | sed -n "/QanatMark: $1/,\$p" | grep -E "QanatMark|VpnService|FATAL|Vpn  |AppChange|AndroidRuntime: (Process|android.app)" | cut -c1-200 | head -25
}
setup() { adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 5; adb uninstall $shizuku >/dev/null; step apps --es mode only --es apps $chrome,$shizuku; connect; }
main() { adb shell "ps -A -o PID,NAME | grep '$app\$'" | awk '{print $1}'; }
closed() { adb shell input keyevent HOME; sleep 2; adb shell kill -9 $(main); sleep 3; echo "main process now: $(main)"; }
step apps --es mode only --es apps $chrome; connect; closed; step reload; sleep 28
adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 5
adb uninstall $shizuku; step apps --es mode only --es apps $chrome,$shizuku; sleep 3; step look; connect; step look
adb logcat -d | grep -E "QanatE2e|VpnService|FATAL|am_proc|Start proc.*qanat|Process .*qanat.*died|NameNotFound" | cut -c1-220 | tail -40
elif [ "$1" = 5 ]; then
inside() { adb shell "ip rule | grep -c '13000.*uidrange.*tun'" | tr -d '\r'; }
step apps --es mode off; missing=0
for n in $(seq 12); do
  [ $((n % 3)) = 0 ] && { step rule --es app $chrome --es to direct; step norules; }
  adb shell log -t QanatMark "round $n"
  step disconnect; pause=6 step connect
  if [ "$(inside)" = 0 ]; then
    missing=$((missing + 1)); echo "MISSING in round $n after 6 s"; sleep 15; echo "after 21 s: $(inside) rules"
    adb logcat -d | sed -n "/QanatMark: round $n\$/,\$p" | grep -E "QanatMark|QanatE2e|VpnService|ServiceRecord.*qanat|Vpn  |AndroidRuntime|fr.husi|BaseService|ProxyInstance: [^ ]|$(adb shell pidof $app:bg | tr -d '\r') .* [WE] " | cut -c1-260 | head -40
  fi
done
echo "MEASURED: the VPN was missing after $missing of 12 connects"
else
crashes() { adb logcat -d | grep -A1 "FATAL EXCEPTION" | grep -c "Process: $app"; }
report() { sleep 14; echo "MEASURED: $1: chrome goes $(way $a), Qanat crashed $(crashes) times so far"; }
main() { adb shell "ps -A -o PID,NAME | grep '$app\$'" | awk '{print $1}'; }
front() { adb shell am start -n $app/fr.husi.ui.MainActivity >/dev/null; sleep 5; }
swiped() { adb shell input keyevent HOME; sleep 2; adb shell kill -9 $(main); sleep 3; echo "main process now: $(main)"; }
say "a reconnect"
step apps --es mode only --es apps $chrome; connect
report "just connected"
step reload; report "reconnect, window open"
adb shell input keyevent HOME; sleep 8
step reload; report "reconnect, window in the background"
front; connect; report "connected again"
swiped; step reload; report "reconnect, window closed"
pause=0 step reload; pause=0 step reload; sleep 1; step reload; report "three reconnects in a row, window closed"
front; step disconnect; sleep 3; swiped; pause=6 step connect; report "connected without a window"
step reload; report "reconnect after that"
step disconnect; sleep 3; echo "MEASURED: turned off: chrome goes $(way $a)"
sleep 20; echo "crashes in the end: $(crashes)"
say "installing a listed app"
front; adb uninstall $shizuku >/dev/null; step apps --es mode only --es apps $chrome,$shizuku; connect
adb shell input keyevent HOME; sleep 8; adb install -g shizuku.apk >/dev/null
report "installed, window in the background"
s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null; echo "MEASURED: the installed app goes $(way $s)"; adb shell "ip rule | grep '13000.*uidrange'" | grep -oE "uidrange [0-9-]+" | tr "\n" " "; echo "app $s"; adb logcat -d | grep -E " VpnService: |PACKAGE_ADDED.*qanat|AppChangeReceiver: on|Established by" | cut -c1-200 | tail -7
front; adb uninstall $shizuku >/dev/null; connect; swiped; adb install -g shizuku.apk >/dev/null
report "installed, window closed"
s=$(uid $shizuku); adb shell dumpsys deviceidle whitelist +$shizuku >/dev/null; echo "MEASURED: the installed app goes $(way $s)"; adb shell "ip rule | grep '13000.*uidrange'" | grep -oE "uidrange [0-9-]+" | tr "\n" " "; echo "app $s"; adb logcat -d | grep -E " VpnService: |PACKAGE_ADDED.*qanat|AppChangeReceiver: on|Established by" | cut -c1-200 | tail -7
sleep 20; echo "crashes in the end: $(crashes)"
adb logcat -d | grep -A12 "FATAL EXCEPTION" | grep -A11 "Process: $app" | cut -c1-260 | head -30
fi
adb logcat -d > $out/logcat.txt
grep -E "QanatE2e.*failed|FATAL EXCEPTION" -A6 $out/logcat.txt | cut -c1-250 | head -40
for picture in $out/*.png; do
  echo "PICTURE $(basename "$picture" .png)"
  convert "$picture" -resize 540x -quality 80 jpg:- | base64 -w 8000
done
echo "END PICTURES"
echo; echo "$failures not as said"
sudo pkill microsocks; kill $(jobs -p) 2>/dev/null
exit 0
