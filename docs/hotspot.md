# Hotspot sharing (Android)

Shares Qanat's connection with the devices on the phone's own hotspot, with the computer on its USB
cable, or with both, without root. It is off until the user turns it on, with the button on the home
page or under **Settings > Hotspot sharing**, and it never starts by itself.

The way in was found by [Shizzi](https://github.com/carlelieser/shizzi) (MIT). Its control of
Android's tethering is reused in `PrivilegedTethering.kt`; the rest differs, because Qanat already
has a core that can carry the traffic.

## How it works

```
device ))) hotspot or USB -> Android's tethering -> testtunN -> libcore/hotspot -> Qanat's route -> server
```

1. `HotspotHelper` runs in a process of its own with the shell's permissions, started by Shizuku.
   It creates a TUN device, registers it as a *test network*, tells tethering to prefer such
   networks, and turns the hotspot or USB tethering on.
2. The TUN device's file descriptor goes to the `:bg` process, where `libcore/hotspot` attaches it to
   the running instance as the inbound `hotspot-in`. Nothing is forwarded in the helper.
3. `TetheringMonitor` watches which network tethering really uses. When devices would go anywhere
   else for two seconds, sharing ends and all tethering is turned off.

The hotspot and USB share one session, one network and one inbound. Turning on the second leaves the
first alone, and the session ends with the last of them.

Because the traffic enters the core directly, the VPN's per-app settings don't apply to it. Route
rules do, except rules that match an app.

The network belongs to the `:bg` process, not to the helper. If Shizuku stops, devices keep going
through Qanat, but Qanat cannot turn the hotspot off until Shizuku is back. When sharing ends in the
meantime, the network stays without the core behind it, so devices are offline rather than on the
phone's own connection, until the hotspot goes off.

## Requirements

- Android 13 or newer. On Android 11 and 12 it works only if the phone's tethering module already
  has `setPreferTestNetworks`; the helper checks. Shizzi's replacement system module is not offered.
- Shizuku 13 or newer, running and allowed for Qanat.

## Limits

- Devices get IPv4 only, see `HotspotNetwork`.
- Sharing turns off all tethering when it ends, because whatever stayed on would bypass Qanat.
- USB sharing needs a computer on the cable. Android refuses it on a charger.
- On some phones, starting USB sharing restarts Android's debugging service, which ends a Shizuku that
  was started from a computer or over wireless debugging. Sharing goes on, and ends with the cable.
- Bluetooth and Ethernet tethering go through Qanat when they are turned on in Android's
  settings while sharing is on. Those already on when sharing starts are turned off.
- If Android kills the `:bg` process, the helper turns the hotspot off, but devices can reach the
  phone's own connection for the moment that takes.
