# Kill switch (Android)

Keeps apps offline when Qanat's VPN ends by itself. It is off until the user turns it on, behind the
**Kill switch** switch under **Settings > Protection**.

## How it works

When the connection ends with an error, or restarts to reload or switch servers, `VpnService` keeps
its TUN device open (`holdTraffic`). Android goes on sending the same apps into it, and nothing reads
from it any more, so whatever enters it is lost.

The next connection takes the same device over when the VPN's settings are still the same. When they
are not, for example after the list of apps changed, Android replaces the VPN, which leaves its apps
without one for a few milliseconds.

The block ends when the next connection is up, or when the user presses Unblock in the notification or
on the home page. Disconnecting never blocks.

When Android ends the `:bg` process, the VPN goes with it. The service is then sticky: Android starts it
again after about a second, and it blocks first and reconnects after that.

## What it can't cover

| Case | Why |
| --- | --- |
| The moment until Android restarts a killed process | no code of Qanat is running |
| Force stop, and the time after a restart of the phone | Android does not start the app by itself |
| Another VPN app takes over | Android allows one VPN, and the user chose the other |
| Apps left out of the VPN | they were never in it |

Android's **Block connections without VPN**, under its own VPN settings, covers the first two. It also
cuts off the apps that are left out of the VPN.

A server that stops answering needs no kill switch: the VPN stays up and apps get no answer.

Devices on the hotspot or the USB cable are not part of the phone's VPN. They go offline with Qanat
whether the kill switch is on or not, see [hotspot.md](hotspot.md).
