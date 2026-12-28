app=io.github.karam360.qanat.bypasstest
shizuku=moe.shizuku.privileged.api
door=11.22.33.44
chrome=com.android.chrome; maps=com.google.android.apps.maps; youtube=com.google.android.youtube
out=out; mkdir -p $out; touch $out/door.txt $out/socks.log
say() { echo; echo "=== $*"; }
step() { local name="$1"; shift; adb shell am broadcast -n "$app/fr.husi.bg.BypassE2eReceiver" --es step "$name" "$@" >/dev/null; sleep "${pause:-2}"; }
uid() { adb shell pm list packages -U "$1" | sed -nE "s/^package:$1 uid:([0-9]+).*/\1/p" | head -1; }
way() { # uid: which way does a connection of this app go?
  local tag before; tag="knock$(date +%s%N)"
  before=$(wc -l < $out/socks.log)
  adb shell "su $1 sh -c 'echo $tag | timeout 4 nc -w 2 $door 9099'" >/dev/null 2>&1 </dev/null; sleep 1
  if tail -n +$((before + 1)) $out/socks.log | grep -q ":9099"; then echo qanat
  elif grep -q " $tag$" $out/door.txt; then echo around
  else echo nowhere; fi
}
setup() {
  sudo ip addr add $door/32 dev lo
  sudo -u nobody stdbuf -oL -eL microsocks -i 127.0.0.1 -p 1080 > $out/socks.log 2>&1 &
  python3 .e2e/door.py > $out/door.log 2>&1 &
  python3 .e2e/hold.py > $out/hold.log 2>&1 &
  adb install -r -g apk/qanat-e2e.apk
  adb shell cmd appops set $app ACTIVATE_VPN allow
  adb shell svc power stayon true; adb shell wm dismiss-keyguard; adb shell locksettings set-disabled true
  adb shell monkey -p $app -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 8
  step server; step apps --es mode off
}
