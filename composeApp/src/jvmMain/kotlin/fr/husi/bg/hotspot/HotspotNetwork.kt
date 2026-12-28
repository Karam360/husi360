package fr.husi.bg.hotspot

/**
 * The network tethered devices are routed into.
 *
 * Its addresses come from a range reserved for documentation, so they never collide with a real
 * network. The DNS server does not exist: the core answers whatever is sent to it.
 *
 * It has no IPv6, so devices get none. With it they would prefer IPv6 for every site, while the
 * phone's own apps prefer IPv4 inside the VPN, and nothing would load over a server without IPv6.
 */
object HotspotNetwork {
    const val MTU = 1500
    const val ADDRESS = "192.0.2.2"
    const val PREFIX_LENGTH = 24
    const val DNS_SERVER = "192.0.2.1"
}
