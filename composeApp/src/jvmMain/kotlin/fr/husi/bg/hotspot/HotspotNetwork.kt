package fr.husi.bg.hotspot

/**
 * The addresses of the network tethered devices are routed into.
 *
 * They come from ranges reserved for documentation, so they never collide with a real network. The
 * DNS servers don't exist: the core answers whatever is sent to them.
 */
data class HotspotNetwork(
    val addresses: List<String>,
    val dnsServers: List<String>,
) {
    companion object {
        const val MTU = 1500

        private const val ADDRESS4 = "192.0.2.2/24"
        private const val DNS_SERVER4 = "192.0.2.1"
        private const val ADDRESS6 = "2001:db8::2/64"

        // Outside ADDRESS6: Android hands that prefix to the tethered devices.
        private const val DNS_SERVER6 = "2001:db8:1::1"

        /**
         * IPv4 is always there, because Android's hotspot cannot do without it. With [ipv6], devices
         * get IPv6 addresses too, just like the phone's own apps do inside the VPN.
         */
        fun of(ipv6: Boolean) = if (ipv6) {
            HotspotNetwork(listOf(ADDRESS4, ADDRESS6), listOf(DNS_SERVER4, DNS_SERVER6))
        } else {
            HotspotNetwork(listOf(ADDRESS4), listOf(DNS_SERVER4))
        }
    }
}
