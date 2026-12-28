package fr.husi.bg.hotspot

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable
import android.util.Log
import androidx.annotation.RequiresApi
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.system.exitProcess

/** The calls between Qanat's service process and [HotspotHelper]. */
internal object HotspotProtocol {
    const val DESCRIPTOR = "fr.husi.bg.hotspot.HotspotHelper"

    const val OPEN = IBinder.FIRST_CALL_TRANSACTION
    const val START = IBinder.FIRST_CALL_TRANSACTION + 1
    const val STOP = IBinder.FIRST_CALL_TRANSACTION + 2
    const val CLOSE = IBinder.FIRST_CALL_TRANSACTION + 3

    /** Shizuku sends this when the helper has to go; see `Shizuku.UserServiceArgs`. */
    const val DESTROY = 16777115

    const val RESULT_OK = 0
    const val RESULT_FAILED = 1
    const val RESULT_NOT_SUPPORTED = 2
}

/**
 * Runs in a process of its own with the shell's permissions, started by Shizuku. It does only what
 * an app may not: make the network that tethered devices are routed into, and turn the hotspot on
 * and off. The traffic itself never passes through here.
 *
 * The app's own classes, database and settings are not set up in this process, so don't use them.
 */
@Suppress("unused") // Shizuku creates it by name.
@RequiresApi(Build.VERSION_CODES.R)
internal class HotspotHelper(context: Context) : Binder() {

    private companion object {
        const val TAG = "QanatHotspot"
    }

    private class SharedNetwork(val tunName: String, val keepAlive: ConnectivityManager.NetworkCallback)

    private val shell by lazy { context.asShell() }
    private val connectivity by lazy { shell.getSystemService(ConnectivityManager::class.java) }
    private val testNetworks by lazy { TestNetworks(shell) }
    private val tethering by lazy { PrivilegedTethering(shell) }

    private var sharedNetwork: SharedNetwork? = null
    private var watchedOwner: IBinder? = null
    private val startedTypes = ConcurrentHashMap.newKeySet<Int>()

    /** Without Qanat's service nothing carries the devices' traffic any more. */
    private val ownerDeath = IBinder.DeathRecipient { closeAndExit("Qanat's service is gone") }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        when (code) {
            HotspotProtocol.OPEN -> {
                data.enforceInterface(HotspotProtocol.DESCRIPTOR)
                val owner = data.readStrongBinder()
                answer(reply, { open(owner) }) { parcel, tun ->
                    parcel.writeString(tun.name)
                    // Closes this process' copy, so the app's is the only one.
                    tun.descriptor.writeToParcel(parcel, Parcelable.PARCELABLE_WRITE_RETURN_VALUE)
                }
            }

            HotspotProtocol.START -> {
                data.enforceInterface(HotspotProtocol.DESCRIPTOR)
                val owner = data.readStrongBinder()
                val type = data.readInt()
                val typesToStop = data.createIntArray() ?: IntArray(0)
                answer(reply, { start(owner, type, typesToStop) })
            }

            HotspotProtocol.STOP -> {
                data.enforceInterface(HotspotProtocol.DESCRIPTOR)
                val type = data.readInt()
                answer(reply, { stop(type) })
            }

            HotspotProtocol.CLOSE -> {
                data.enforceInterface(HotspotProtocol.DESCRIPTOR)
                val runningTypes = data.createIntArray() ?: IntArray(0)
                answer(reply, { close(runningTypes) })
            }

            HotspotProtocol.DESTROY -> closeAndExit("asked to")

            else -> return super.onTransact(code, data, reply, flags)
        }
        return true
    }

    private fun <T> answer(reply: Parcel?, call: () -> T, writeResult: (Parcel, T) -> Unit = { _, _ -> }) {
        val result = runCatching(call).onFailure { Log.e(TAG, "call failed", it) }
        if (reply == null) return
        val failure = result.exceptionOrNull()
        when (failure) {
            null -> {
                reply.writeInt(HotspotProtocol.RESULT_OK)
                writeResult(reply, result.getOrThrow())
            }

            is UnsupportedOperationException -> {
                reply.writeInt(HotspotProtocol.RESULT_NOT_SUPPORTED)
                reply.writeString(failure.message)
            }

            else -> {
                reply.writeInt(HotspotProtocol.RESULT_FAILED)
                reply.writeString("${failure.javaClass.simpleName}: ${failure.message}")
            }
        }
    }

    @Synchronized
    private fun open(owner: IBinder): TestTun {
        closeNetwork()
        if (!tethering.canUseTestNetworks()) {
            throw UnsupportedOperationException("setPreferTestNetworks is missing")
        }
        val address = InetAddress.getByName(HotspotNetwork.ADDRESS)
        val tun = testNetworks.createTun(TestNetworks.linkAddress(address, HotspotNetwork.PREFIX_LENGTH))
        try {
            // The network belongs to the app rather than to this process: when Shizuku stops, which
            // turning the hotspot on can cause, devices stay routed through Qanat. When the app
            // dies instead, the hotspot goes off right after, see ownerDeath.
            testNetworks.register(tun.name, InetAddress.getByName(HotspotNetwork.DNS_SERVER), owner)
            watch(owner)
            sharedNetwork = SharedNetwork(tun.name, keepAlive())
        } catch (e: Throwable) {
            tun.descriptor.close()
            throw e
        }
        Log.i(TAG, "opened ${tun.name}")
        return tun
    }

    /** Android drops a network that nobody asks for within seconds. */
    private fun keepAlive(): ConnectivityManager.NetworkCallback {
        val callback = ConnectivityManager.NetworkCallback()
        connectivity.requestNetwork(testNetworkRequest(), callback)
        return callback
    }

    @Synchronized
    private fun watch(owner: IBinder) {
        if (watchedOwner === owner) return
        owner.linkToDeath(ownerDeath, 0)
        watchedOwner = owner
    }

    /**
     * [owner] says whose network it is, because this may be a second helper that did not open it:
     * the first one ends together with Shizuku.
     *
     * Not synchronized, because it can take long and must not hold up [closeAndExit].
     */
    private fun start(owner: IBinder, type: Int, typesToStop: IntArray) {
        watch(owner)
        tethering.setPreferTestNetworks(true)
        // Tethering picks its upstream when the first device type comes up, so all have to go down.
        if (typesToStop.isNotEmpty()) {
            typesToStop.forEach(tethering::stop)
            Thread.sleep(STOP_SETTLE_MILLIS)
        }
        startedTypes.add(type)
        tethering.start(type)
        Log.i(TAG, "started tethering type $type")
    }

    private fun stop(type: Int) {
        tethering.stop(type)
        startedTypes.remove(type)
        Log.i(TAG, "stopped tethering type $type")
    }

    /**
     * Turns tethering off before the network goes. The other way round, Android would move the
     * devices to the phone's own connection.
     */
    @Synchronized
    private fun close(runningTypes: IntArray) {
        val types = runningTypes.toMutableSet().apply { addAll(startedTypes) }
        val failures = types.mapNotNull { type -> runCatching { tethering.stop(type) }.exceptionOrNull() }
        failures.firstOrNull()?.let { throw it }
        startedTypes.clear()
        if (types.isNotEmpty()) Thread.sleep(STOP_SETTLE_MILLIS)
        if (tethering.canUseTestNetworks()) tethering.setPreferTestNetworks(false)
        closeNetwork()
    }

    private fun closeNetwork() {
        watchedOwner?.let { owner -> val _ = runCatching { owner.unlinkToDeath(ownerDeath, 0) } }
        watchedOwner = null
        val network = sharedNetwork ?: return
        sharedNetwork = null
        val _ = runCatching { connectivity.unregisterNetworkCallback(network.keepAlive) }
        connectivity.findNetwork(network.tunName)?.let { registered ->
            runCatching { testNetworks.unregister(registered) }
                .onFailure { Log.w(TAG, "unregister ${network.tunName}", it) }
        }
        Log.i(TAG, "closed ${network.tunName}")
    }

    private fun closeAndExit(reason: String) {
        Log.i(TAG, "leaving: $reason")
        runCatching { close(IntArray(0)) }.onFailure { Log.e(TAG, "close failed", it) }
        exitProcess(0)
    }
}

/** How long Android needs after stopping tethering before it can start again. */
private const val STOP_SETTLE_MILLIS = 2_000L

@RequiresApi(Build.VERSION_CODES.R)
internal fun testNetworkRequest(): NetworkRequest = NetworkRequest.Builder()
    .clearCapabilities()
    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
    .addTransportType(TestNetworks.TRANSPORT_TEST)
    .build()

internal fun ConnectivityManager.findNetwork(interfaceName: String): Network? {
    @Suppress("DEPRECATION") val networks = allNetworks
    return networks.firstOrNull { getLinkProperties(it)?.interfaceName == interfaceName }
}
