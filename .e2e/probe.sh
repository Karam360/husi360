#!/usr/bin/env bash
export PATH="$ANDROID_HOME/platform-tools:$PATH"
# What this emulator image offers for the hotspot check.
set -x
adb shell getprop ro.build.fingerprint
adb shell uname -a
adb shell dumpsys tethering | head -80
adb shell ip addr
adb shell cmd wifi status
adb shell cmd wifi start-softap QanatTest wpa2 password123 -b 2
sleep 8
adb shell dumpsys tethering | sed -n 1,80p
adb shell dumpsys wifi | grep -i -A12 softap | head -80
adb shell cmd wifi stop-softap
adb root; sleep 4; adb wait-for-device
adb shell 'zcat /proc/config.gz | grep -E "VETH|NET_NS|CONFIG_TUN|HWSIM|CONFIG_BRIDGE="'
adb shell 'ip netns add probe; ip netns; ip link add eth7 type veth peer name cli0; ip addr | grep -E "eth7|cli0"; which toybox busybox curl nc wget ping dhcpcd dhcpclient'
sleep 3
adb shell dumpsys ethernet | head -60
adb shell dumpsys connectivity trafficcontroller | head -5
adb shell cmd -l | grep -iE "tether|wifi|connectivity|ethernet|test_network"
true
