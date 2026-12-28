# Runs on the phone as root: CPU time and wake-ups of every thread of the app. ticks.sh APP
for p in $(ps -A -o PID,NAME | grep "$1" | awk '{print $1}'); do
  n=$(tr '\0' ' ' < /proc/$p/cmdline | cut -c1-80)
  for t in /proc/$p/task/*; do
    c=$(cat $t/comm 2>/dev/null) || continue
    set -- "$1" $(sed 's/.*) //' $t/stat 2>/dev/null | cut -d' ' -f12,13)
    v=$(awk '/^voluntary/{print $2}' $t/status 2>/dev/null)
    echo "$p|${t##*/}|$c|$(( ${2:-0} + ${3:-0} ))|${v:-0}|$n"
  done
done
