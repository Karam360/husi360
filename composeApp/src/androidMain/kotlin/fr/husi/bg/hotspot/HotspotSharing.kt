package fr.husi.bg.hotspot

import android.net.ConnectivityManager
import android.os.Binder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import androidx.annotation.RequiresApi
import fr.husi.bg.ServiceRegistry
import fr.husi.bg.ServiceState
import fr.husi.ktx.Logs
import fr.husi.ktx.readableMessage
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Shares Qanat's connection over the phone's hotspot. Lives in the service process, next to the
 * core that carries the traffic.
 *
 * Sharing lasts as long as the service: reconnecting or switching servers keeps the hotspot on,
 * with its devices waiting offline in between, and stopping Qanat turns it off.
 */
object HotspotSharing {

    val status: StateFlow<HotspotStatus>
        field = MutableStateFlow(HotspotStatus())

    /** Android 11 brought the interface this builds on; the helper checks the rest. */
    val mayBeSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val lock = Any()
    private var job: Job? = null

    @Volatile
    private var session: HotspotSession? = null

    /** Could not turn its hotspot off, so it keeps the hotspot's devices in a network without internet. */
    @Volatile
    private var leftover: HotspotSession? = null

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            status.value = HotspotStatus(problem = HotspotProblem.NotSupported)
            return
        }
        if (ServiceRegistry.baseService?.data?.state != ServiceState.Connected) {
            status.value = HotspotStatus(problem = HotspotProblem.NotConnected)
            return
        }
        synchronized(lock) {
            if (job?.isCompleted == false) return
            status.value = HotspotStatus(HotspotPhase.Starting)
            job = scope.launch { run() }
        }
    }

    fun stop() {
        synchronized(lock) {
            if (job?.isActive != true) return
            status.value = HotspotStatus(HotspotPhase.Stopping)
            job?.cancel()
        }
    }

    /** A new instance is running; it knows nothing yet of the devices the last one served. */
    fun onServiceConnected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) session?.attachToCore()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun run() {
        val current = HotspotSession(status)
        session = current
        var ending: HotspotException? = null
        try {
            current.share(leftover)
        } catch (_: CancellationException) {
            // Turned off.
        } catch (e: Exception) {
            Logs.w("hotspot sharing ended", e)
            ending = e as? HotspotException ?: HotspotException(HotspotProblem.Unknown, e.readableMessage)
        }
        withContext(NonCancellable) {
            status.value = HotspotStatus(HotspotPhase.Stopping)
            val isHotspotOff = current.turnHotspotOff()
            session = null
            if (isHotspotOff) current.release() else keepUntilHotspotIsOff(current)
            val problem = if (isHotspotOff) ending?.problem else HotspotProblem.HotspotLeftOn
            status.value = HotspotStatus(HotspotPhase.Off, problem, ending?.message)
            if (problem == HotspotProblem.HotspotLeftOn) HotspotNotifier.post(problem)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun keepUntilHotspotIsOff(abandoned: HotspotSession) {
        leftover = abandoned
        scope.launch {
            abandoned.awaitHotspotOff()
            abandoned.release()
        }
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private class HotspotSession(private val status: MutableStateFlow<HotspotStatus>) {

    private companion object {
        val NETWORK_TIMEOUT = 10.seconds
        val ROUTE_TIMEOUT = 15.seconds
        val POLL_INTERVAL = 200.milliseconds
    }

    private val repository = resolveAndroidRepository()
    private val connectivity = repository.connectivity
    private val monitor = TetheringMonitor(repository.context)
    private val helperGone = CompletableDeferred<Unit>()
    private val helper = HotspotHelperClient(onHelperGone = { helperGone.complete(Unit) })

    /** The network that tethered devices use belongs to whoever holds this, so to this process. */
    private val owner = Binder()
    private val keepAlive = ConnectivityManager.NetworkCallback()
    private var isKeptAlive = false

    @Volatile
    var isReleased = false
        private set

    private val attachFailure = CompletableDeferred<HotspotException>()

    private var isHelperConnected = false

    @Volatile
    private var tun: ParcelFileDescriptor? = null

    /**
     * Returns only by throwing: [HotspotException] when sharing had to end, or on cancellation.
     *
     * [leftover] is an earlier session whose hotspot may still be on.
     */
    suspend fun share(leftover: HotspotSession?): Unit = coroutineScope {
        val tethering = monitor.states.stateIn(this)

        helper.connect()
        isHelperConnected = true
        if (leftover?.isReleased == false) {
            helper.close(tethering.value.tetheredTypes)
            leftover.release()
        }
        val opened = helper.open(owner)
        tun = opened.tun
        val sharedNetwork = awaitNetwork(opened.tunName)
        // Before any device can connect, so that none is ever routed into a dead end.
        attachToCore()

        startHotspot(tethering)
        val routes = tethering.map { it.routeVia(sharedNetwork) }.distinctUntilChanged()
        withTimeoutOrNull(ROUTE_TIMEOUT) { routes.first { it == HotspotRoute.ThroughQanat } }
            ?: throw tethering.value.let { state ->
                // Some phones say that the hotspot started and then fail to bring it up.
                val isHotspotOff = state.tetheredTypes.isEmpty()
                HotspotException(
                    if (isHotspotOff) HotspotProblem.HotspotNotStarted else HotspotProblem.NotRouted,
                    "$state",
                )
            }

        status.value = HotspotStatus(HotspotPhase.On)
        launch {
            helperGone.await()
            Logs.w("Shizuku stopped while sharing over the hotspot")
            status.update { it.copy(problem = HotspotProblem.ShizukuStopped) }
            HotspotNotifier.post(HotspotProblem.ShizukuStopped)
        }
        launch { throw attachFailure.await() }
        routes.collectLatest { route ->
            delay(route.patience)
            throw HotspotException(
                if (route == HotspotRoute.NoHotspot) HotspotProblem.HotspotTurnedOff else HotspotProblem.NotRouted,
                "$route",
            )
        }
    }

    private suspend fun startHotspot(tethering: StateFlow<TetheringState>) {
        try {
            helper.startHotspot(runningTypes = tethering.value.tetheredTypes)
        } catch (e: RemoteException) {
            // On some phones the hotspot takes Wi-Fi down, and with it a Shizuku that was started
            // over wireless debugging. The hotspot may well be up; whether its devices go through
            // Qanat is checked next, and that needs no helper.
            Logs.w("lost the helper while the hotspot started", e)
        }
    }

    private suspend fun awaitNetwork(tunName: String): Long {
        runCatching {
            connectivity.requestNetwork(testNetworkRequest(), keepAlive)
            isKeptAlive = true
        }.onFailure {
            // The helper asks for the network as well, so it lasts at least as long as Shizuku.
            Logs.w("keep the hotspot network", it)
        }
        return withTimeoutOrNull(NETWORK_TIMEOUT) {
            var found = connectivity.findNetwork(tunName)
            while (found == null) {
                delay(POLL_INTERVAL)
                found = connectivity.findNetwork(tunName)
            }
            found.networkHandle
        } ?: throw HotspotException(HotspotProblem.NotSupported, "the network of $tunName never came up")
    }

    fun attachToCore() {
        val tun = tun ?: return
        try {
            checkNotNull(repository.boxService) { "no core in this process" }
                .attachHotspot(
                    tun.fd,
                    HotspotNetwork.MTU,
                    listOf("${HotspotNetwork.ADDRESS}/${HotspotNetwork.PREFIX_LENGTH}"),
                    listOf(HotspotNetwork.DNS_SERVER),
                )
        } catch (e: Exception) {
            Logs.e("attach the hotspot to the core", e)
            attachFailure.complete(HotspotException(HotspotProblem.Unknown, e.readableMessage))
        }
    }

    /**
     * Returns false when the hotspot may still be on. Until [release], its devices are then stuck in
     * a network that leads nowhere instead of moving to the phone's own connection.
     */
    suspend fun turnHotspotOff(): Boolean {
        val isHotspotOff = !isHelperConnected || closeTethering()
        val _ = runCatching { repository.boxService?.detachHotspot() }
        return isHotspotOff
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun awaitHotspotOff() {
        monitor.states
            .map { it.tetheredTypes.isEmpty() }
            .distinctUntilChanged()
            .mapLatest { isOff ->
                if (isOff) delay(HotspotRoute.NoHotspot.patience)
                isOff
            }
            .first { it }
    }

    @Synchronized
    fun release() {
        if (isReleased) return
        isReleased = true
        val _ = runCatching { tun?.close() }
        tun = null
        if (isKeptAlive) {
            val _ = runCatching { connectivity.unregisterNetworkCallback(keepAlive) }
        }
        helper.disconnect()
    }

    private suspend fun closeTethering(): Boolean {
        val runningTypes = withTimeoutOrNull(NETWORK_TIMEOUT) { monitor.states.first() }?.tetheredTypes.orEmpty()
        if (tryClose(helper, runningTypes)) return true
        if (runningTypes.isEmpty()) return true
        // Shizuku may be back by now, and any helper can turn tethering off.
        val replacement = HotspotHelperClient(onHelperGone = {})
        return try {
            replacement.connect()
            tryClose(replacement, runningTypes)
        } catch (e: Exception) {
            Logs.w("no helper to turn the hotspot off", e)
            false
        } finally {
            replacement.disconnect()
        }
    }

    private suspend fun tryClose(client: HotspotHelperClient, runningTypes: Set<Int>): Boolean = try {
        client.close(runningTypes)
        true
    } catch (e: Exception) {
        Logs.w("turn the hotspot off", e)
        false
    }
}
