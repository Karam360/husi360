@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.bg

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ProxyInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import androidx.core.content.ContextCompat
import fr.husi.Key
import fr.husi.database.DataStore
import fr.husi.database.preference.getBlocking
import fr.husi.database.preference.setBlocking
import fr.husi.fmt.ConfigMetadata
import fr.husi.fmt.LOCALHOST4
import fr.husi.fmt.RuleApps
import fr.husi.fmt.singbox.SingBoxConstants
import fr.husi.fmt.hysteria.HysteriaBean
import fr.husi.ktx.Logs
import fr.husi.ktx.blankAsNull
import fr.husi.ktx.broadcastReceiver
import fr.husi.ktx.listByLineIgnoringComments
import fr.husi.lib.R
import fr.husi.repository.resolveAndroidRepository
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.reboot_required
import fr.husi.utils.Subnet
import kotlinx.coroutines.runBlocking
import java.util.regex.PatternSyntaxException
import android.net.VpnService as BaseVpnService

@SuppressLint("VpnServicePolicy")
class VpnService : BaseVpnService(),
    BaseService.Interface {

    companion object {

        const val PRIVATE_VLAN4_CLIENT = VpnConstants.PRIVATE_VLAN4_CLIENT
        const val PRIVATE_VLAN4_ROUTER = VpnConstants.PRIVATE_VLAN4_ROUTER
        const val PRIVATE_VLAN6_CLIENT = VpnConstants.PRIVATE_VLAN6_CLIENT
        const val PRIVATE_VLAN6_ROUTER = VpnConstants.PRIVATE_VLAN6_ROUTER

    }

    override fun attachBaseContext(newBase: Context) {
        val languageContext = ContextCompat.getContextForLanguage(newBase)
        super.attachBaseContext(languageContext)
    }

    var conn: ParcelFileDescriptor? = null

    /** The kill switch: a VPN without a core behind it, until the next one or until released. */
    @Volatile
    private var heldTun: ParcelFileDescriptor? = null

    /** Of [conn] or [heldTun]. */
    private var tunSettings: TunSettings? = null

    /** Whether the user expects a VPN: it was up, and they have not turned it off since. */
    @Volatile
    private var isArmed = false

    /**
     * Android looks up the apps of a VPN when it starts. An app that is installed later, or
     * installed again, goes the other way until the next start, even if it is on the list.
     */
    private val installReceiver = broadcastReceiver { _, intent ->
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return@broadcastReceiver
        val installedApp = intent.data?.schemeSpecificPart
        val isListed = installedApp in tunSettings?.appFilter?.packages.orEmpty()
        if (isListed && data.state.connected) stopRunner(restart = true)
    }

    override var upstreamInterfaceName: String? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(
            installReceiver,
            IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") },
        )
    }

    override suspend fun startProcesses() {
        ServiceRegistry.vpnService = this
        super.startProcesses() // launch proxy instance
        isArmed = true
        DataStore.isKillSwitchArmed.set(true)
    }

    override var wakeLock: PowerManager.WakeLock? = null

    @SuppressLint("WakelockTimeout")
    override fun acquireWakeLock() {
        wakeLock = resolveAndroidRepository().power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "husi:vpn")
            .apply { acquire() }
    }

    override suspend fun killProcesses() {
        conn?.close()
        conn = null
        super.killProcesses()
    }

    override fun onBind(intent: Intent) = when (intent.action) {
        SERVICE_INTERFACE -> super<BaseVpnService>.onBind(intent)
        else -> super<BaseService.Interface>.onBind(intent)
    }

    override val data = BaseService.Data(this)
    override val tag = "SagerNetVpnService"
    override fun createNotifier(profileName: String): ServiceNotifier =
        ServiceNotification(this, profileName, "service-vpn")

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isKillSwitchOn = DataStore.killSwitch.getBlocking()
        val isRecovering = isKillSwitchOn && data.state == ServiceState.Stopped && !isHoldingTraffic &&
                DataStore.isKillSwitchArmed.getBlocking()
        if (intent == null && !isRecovering) {
            if (data.state == ServiceState.Stopped && !isHoldingTraffic) {
                clearStaleForegroundState(startId)
            }
            return START_NOT_STICKY
        }
        if (DataStore.serviceMode.getBlocking() == Key.MODE_VPN) {
            if (prepare(this) != null) {
                VpnRequestNotification.request(this)
            } else {
                if (isRecovering) {
                    // Android ended the process while the VPN was up, and apps are online without it.
                    isArmed = true
                    val _ = holdTraffic()
                }
                val _ = super<BaseService.Interface>.onStartCommand(
                    intent ?: Intent(this, javaClass),
                    flags,
                    startId,
                )
                return if (isKillSwitchOn) START_STICKY else START_NOT_STICKY
            }
        }
        stopRunner()
        return START_NOT_STICKY
    }

    inner class NullConnectionException : NullPointerException() {
        override fun getLocalizedMessage() = runBlocking {
            resolveRepository().getString(Res.string.reboot_required)
        }
    }

    fun startVpn(): Int {
        val settings = currentSettings(checkNotNull(data.proxy).metadata)
        val held = heldTun
        val tun = if (held != null && settings == tunSettings) {
            held
        } else {
            establish(settings) ?: throw NullConnectionException()
        }
        conn = tun
        tunSettings = settings
        if (held !== tun) held?.close()
        forgetHeldTun()
        return tun.fd
    }

    override val isHoldingTraffic: Boolean
        get() = heldTun != null

    /**
     * Keeps the VPN of a core that is gone. Nothing reads from it any more, so what enters it is
     * lost. The next core takes the same one over when it can: replacing a VPN leaves its apps
     * without one for a few milliseconds.
     */
    override fun holdTraffic(): Boolean {
        if (!isArmed || !DataStore.killSwitch.getBlocking()) return false
        if (heldTun != null && conn == null) return true
        val running = conn
        if (running != null) {
            heldTun = running
            conn = null
            return true
        }
        return try {
            val settings = currentSettings(metadata = null)
            heldTun = establish(settings)
            tunSettings = settings
            isHoldingTraffic
        } catch (e: Exception) {
            Logs.e("block the internet after the VPN dropped", e)
            false
        }
    }

    override fun releaseTraffic() {
        isArmed = false
        heldTun?.close()
        forgetHeldTun()
        DataStore.isKillSwitchArmed.setBlocking(false)
    }

    private fun forgetHeldTun() {
        if (heldTun == null) return
        heldTun = null
        DataStore.isInternetBlocked.setBlocking(false)
    }

    /** Which apps go into the VPN: all but [packages], or none but [packages]. */
    private data class AppFilter(val isExcluding: Boolean, val packages: Set<String>)

    /** All that Android is told about a VPN. */
    private data class TunSettings(
        val sessionName: String,
        val mtu: Int,
        val networkStrategy: String,
        val isLanOutside: Boolean,
        val fakeDnsRange4: String?,
        val fakeDnsRange6: String?,
        val appFilter: AppFilter?,
        val httpProxyPort: Int?,
        val httpProxyBypass: List<String>,
        val isMetered: Boolean,
        val isBypassAllowed: Boolean,
    )

    // address & route & MTU ...... use GUI config
    private fun currentSettings(metadata: ConfigMetadata?): TunSettings {
        val hasHttpProxy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && DataStore.appendHttpProxy.getBlocking() &&
                DataStore.inboundUsername.getBlocking().isEmpty() && DataStore.inboundPassword.getBlocking().isEmpty()
        return TunSettings(
            sessionName = DataStore.vpnSessionName.getBlocking().trim().blankAsNull()
                ?: getString(R.string.app_name),
            mtu = DataStore.mtu.getBlocking(),
            networkStrategy = DataStore.networkStrategy.getBlocking(),
            isLanOutside = DataStore.bypassLan.getBlocking(),
            fakeDnsRange4 = DataStore.fakeDNSRange4.getBlocking().blankAsNull(),
            fakeDnsRange6 = DataStore.fakeDNSRange6.getBlocking().blankAsNull(),
            appFilter = currentAppFilter(metadata),
            httpProxyPort = ifOrNull(hasHttpProxy) { DataStore.mixedPort.getBlocking() },
            httpProxyBypass = DataStore.httpProxyBypass.getBlocking().listByLineIgnoringComments(),
            isMetered = DataStore.meteredNetwork.getBlocking(),
            isBypassAllowed = DataStore.allowAppsBypassVpn.getBlocking(),
        )
    }

    private fun establish(settings: TunSettings): ParcelFileDescriptor? {
        val builder = Builder().setConfigureIntent(resolveAndroidRepository().configureIntent(this))
            .setSession(settings.sessionName)
            .setMtu(settings.mtu)
        builder.addNetwork(settings)
        if (settings.appFilter != null) builder.addAppFilter(settings.appFilter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(settings.isMetered)
            if (settings.httpProxyPort != null) {
                builder.setHttpProxy(
                    ProxyInfo.buildDirectProxy(LOCALHOST4, settings.httpProxyPort, settings.httpProxyBypass),
                )
            }
        }
        if (settings.isBypassAllowed) builder.allowBypass()
        return builder.establish()
    }

    private fun Builder.addNetwork(settings: TunSettings) {
        when (settings.networkStrategy) {
            SingBoxConstants.STRATEGY_IPV4_ONLY -> {
                addAddress(PRIVATE_VLAN4_CLIENT, 30)
                addDnsServer(PRIVATE_VLAN4_ROUTER)
            }

            SingBoxConstants.STRATEGY_IPV6_ONLY -> {
                addAddress(PRIVATE_VLAN6_CLIENT, 126)
                addDnsServer(PRIVATE_VLAN6_ROUTER)
            }

            else -> {
                addAddress(PRIVATE_VLAN4_CLIENT, 30)
                addAddress(PRIVATE_VLAN6_CLIENT, 126)

                addDnsServer(PRIVATE_VLAN4_ROUTER)
                addDnsServer(PRIVATE_VLAN6_ROUTER)
            }
        }

        if (settings.isLanOutside) {
            for (cidr in privateRoutes) {
                val address = cidr.substringBefore("/")
                val prefixLength = cidr.substringAfter("/").toInt()
                addRoute(address, prefixLength)
            }
            val fakeDNSRange4 by lazy { settings.fakeDnsRange4?.let { Subnet.fromString(it) } }
            val fakeDNSRange6 by lazy { settings.fakeDnsRange6?.let { Subnet.fromString(it) } }
            when (settings.networkStrategy) {
                SingBoxConstants.STRATEGY_IPV4_ONLY -> {
                    addRoute(PRIVATE_VLAN4_ROUTER, 32)
                    fakeDNSRange4?.let {
                        addRoute(it.address.hostAddress!!, it.prefixSize)
                    }
                }

                SingBoxConstants.STRATEGY_IPV6_ONLY -> {
                    // https://issuetracker.google.com/issues/149636790
                    addRoute("2000::", 3)
                    fakeDNSRange6?.let {
                        addRoute(it.address.hostAddress!!, it.prefixSize)
                    }
                }

                else -> {
                    addRoute(PRIVATE_VLAN4_ROUTER, 32)
                    fakeDNSRange4?.let {
                        addRoute(it.address.hostAddress!!, it.prefixSize)
                    }
                    fakeDNSRange6?.let {
                        addRoute(it.address.hostAddress!!, it.prefixSize)
                    }
                    addRoute("2000::", 3)
                }
            }
        } else {
            when (settings.networkStrategy) {
                SingBoxConstants.STRATEGY_IPV4_ONLY -> {
                    addRoute("0.0.0.0", 0)
                }

                SingBoxConstants.STRATEGY_IPV6_ONLY -> {
                    addRoute("::", 0)
                }

                else -> {
                    addRoute("0.0.0.0", 0)
                    addRoute("::", 0)
                }
            }
        }
    }

    private fun currentAppFilter(metadata: ConfigMetadata?): AppFilter? {
        val proxyApps = DataStore.proxyApps.getBlocking()
        val needBypassRootUid = metadata?.trafficProfiles.orEmpty().any {
            it.hysteriaBean?.protocol == HysteriaBean.PROTOCOL_FAKETCP
        }
        if (!proxyApps && !needBypassRootUid) return null

        val allApps by lazy {
            packageManager.getInstalledPackages(PackageManager.GET_PERMISSIONS).filter {
                when (it.packageName) {
                    packageName -> false
                    "android" -> true
                    else -> it.requestedPermissions?.contains(Manifest.permission.INTERNET) == true
                }
            }.map { it.packageName }
        }
        val selectedApps = DataStore.packages.getBlocking().filterTo(HashSet()) { it.isNotBlank() }
        val bypassMode = DataStore.bypassMode.getBlocking()
        // Excluding the root uid is only possible through an allow list.
        val bypass = proxyApps && bypassMode && !needBypassRootUid
        val individual = when {
            !proxyApps -> allApps
            bypassMode && needBypassRootUid -> allApps - selectedApps
            else -> selectedApps
        }.toMutableSet()

        // Rules matching an app only work if that app's traffic enters the VPN.
        val ruleApps = metadata?.let { resolveRuleApps(it.ruleApps) { allApps } }.orEmpty()
        if (bypass) {
            individual.removeAll(ruleApps)
        } else {
            individual.addAll(ruleApps)
        }

        // Allow husi itself using VPN.
        individual.remove(packageName)
        if (!bypass) individual.add(packageName)
        return AppFilter(isExcluding = bypass, packages = individual)
    }

    private fun Builder.addAppFilter(filter: AppFilter) {
        val added = mutableListOf<String>()
        for (app in filter.packages) {
            try {
                if (filter.isExcluding) {
                    addDisallowedApplication(app)
                } else {
                    addAllowedApplication(app)
                }
                added.add(app)
            } catch (ex: PackageManager.NameNotFoundException) {
                Logs.w(ex)
            }
        }
        Logs.d("Add ${if (filter.isExcluding) "bypass" else "allow"}: ${added.joinToString(", ")}")
    }

    private fun resolveRuleApps(
        ruleApps: RuleApps,
        installedApps: () -> List<String>,
    ): Set<String> {
        val regexes = ruleApps.packageNameRegexes.mapNotNull {
            try {
                Regex(it)
            } catch (e: PatternSyntaxException) {
                Logs.w("Skip invalid package name regex: $it", e)
                null
            }
        }
        if (regexes.isEmpty()) {
            return ruleApps.packageNames
        }
        return ruleApps.packageNames + installedApps().filter { app ->
            regexes.any { it.containsMatchIn(app) }
        }
    }

    override fun onRevoke() = stopRunner()

    override fun onDestroy() {
        unregisterReceiver(installReceiver)
        conn?.close()
        conn = null
        heldTun?.close()
        forgetHeldTun()
        super<BaseService.Interface>.onDestroy()
        if (ServiceRegistry.vpnService === this) {
            ServiceRegistry.vpnService = null
        }
        super<BaseVpnService>.onDestroy()
    }

    private val privateRoutes
        get() = listOf(
            "1.0.0.0/8",
            "2.0.0.0/7",
            "4.0.0.0/6",
            "8.0.0.0/7",
            "11.0.0.0/8",
            "12.0.0.0/6",
            "16.0.0.0/4",
            "32.0.0.0/3",
            "64.0.0.0/3",
            "96.0.0.0/6",
            "100.0.0.0/10",
            "100.128.0.0/9",
            "101.0.0.0/8",
            "102.0.0.0/7",
            "104.0.0.0/5",
            "112.0.0.0/5",
            "120.0.0.0/6",
            "124.0.0.0/7",
            "126.0.0.0/8",
            "128.0.0.0/3",
            "160.0.0.0/5",
            "168.0.0.0/8",
            "169.0.0.0/9",
            "169.128.0.0/10",
            "169.192.0.0/11",
            "169.224.0.0/12",
            "169.240.0.0/13",
            "169.248.0.0/14",
            "169.252.0.0/15",
            "169.255.0.0/16",
            "170.0.0.0/7",
            "172.0.0.0/12",
            "172.32.0.0/11",
            "172.64.0.0/10",
            "172.128.0.0/9",
            "173.0.0.0/8",
            "174.0.0.0/7",
            "176.0.0.0/4",
            "192.0.1.0/24",
            "192.0.3.0/24",
            "192.0.4.0/22",
            "192.0.8.0/21",
            "192.0.16.0/20",
            "192.0.32.0/19",
            "192.0.64.0/18",
            "192.0.128.0/17",
            "192.1.0.0/16",
            "192.2.0.0/15",
            "192.4.0.0/14",
            "192.8.0.0/13",
            "192.16.0.0/12",
            "192.32.0.0/11",
            "192.64.0.0/12",
            "192.80.0.0/13",
            "192.88.0.0/18",
            "192.88.64.0/19",
            "192.88.96.0/23",
            "192.88.98.0/24",
            "192.88.100.0/22",
            "192.88.104.0/21",
            "192.88.112.0/20",
            "192.88.128.0/17",
            "192.89.0.0/16",
            "192.90.0.0/15",
            "192.92.0.0/14",
            "192.96.0.0/11",
            "192.128.0.0/11",
            "192.160.0.0/13",
            "192.169.0.0/16",
            "192.170.0.0/15",
            "192.172.0.0/14",
            "192.176.0.0/12",
            "192.192.0.0/10",
            "193.0.0.0/8",
            "194.0.0.0/7",
            "196.0.0.0/7",
            "198.0.0.0/12",
            "198.16.0.0/15",
            "198.20.0.0/14",
            "198.24.0.0/13",
            "198.32.0.0/12",
            "198.48.0.0/15",
            "198.50.0.0/16",
            "198.51.0.0/18",
            "198.51.64.0/19",
            "198.51.96.0/22",
            "198.51.101.0/24",
            "198.51.102.0/23",
            "198.51.104.0/21",
            "198.51.112.0/20",
            "198.51.128.0/17",
            "198.52.0.0/14",
            "198.56.0.0/13",
            "198.64.0.0/10",
            "198.128.0.0/9",
            "199.0.0.0/8",
            "200.0.0.0/7",
            "202.0.0.0/8",
            "203.0.0.0/18",
            "203.0.64.0/19",
            "203.0.96.0/20",
            "203.0.112.0/24",
            "203.0.114.0/23",
            "203.0.116.0/22",
            "203.0.120.0/21",
            "203.0.128.0/17",
            "203.1.0.0/16",
            "203.2.0.0/15",
            "203.4.0.0/14",
            "203.8.0.0/13",
            "203.16.0.0/12",
            "203.32.0.0/11",
            "203.64.0.0/10",
            "203.128.0.0/9",
            "204.0.0.0/6",
            "208.0.0.0/4",
        )
}
