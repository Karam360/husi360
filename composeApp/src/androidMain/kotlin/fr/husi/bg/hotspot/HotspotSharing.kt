@file:OptIn(ExperimentalStdlibApi::class)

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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Shares Qanat's connection over the phone's hotspot and its USB cable. Lives in the service process, next to the
 * core that carries the traffic.
 *
 * Sharing lasts as long as the service: reconnecting or switching servers keeps it on, with the
 * devices waiting offline in between, and stopping Qanat turns it off.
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

    fun start(method: SharingMethod) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            status.value = HotspotStatus(problem = HotspotProblem.NotSupported)
            return
        }
        if (ServiceRegistry.baseService?.data?.state != ServiceState.Connected) {
            status.value = HotspotStatus(problem = HotspotProblem.NotConnected)
            return
        }
        if (method == SharingMethod.Usb && !resolveAndroidRepository().context.isUsbConnected()) {
            status.update { it.copy(problem = HotspotProblem.UsbNotConnected, detail = null) }
            return
        }
        synchronized(lock) {
            if (job?.isCompleted == false) {
                if (job?.isActive == true && status.value[method] == HotspotPhase.Off) {
                    session?.request(method, HotspotPhase.Starting)
                }
                return
            }
            status.value = HotspotStatus().with(HotspotPhase.Starting, method)
            val created = HotspotSession(status)
            session = created
            job = scope.launch { run(created, method) }
        }
    }

    /** Stops one method. Without [method], or when it is the last one, sharing ends. */
    fun stop(method: SharingMethod? = null) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        synchronized(lock) {
            if (job?.isActive != true) return
            if (method != null) {
                if (!status.value[method].isActive) return
                if (status.value.activeMethods.size > 1) {
                    session?.request(method, HotspotPhase.Stopping)
                    return
                }
            }
            status.update { it.stoppingAll() }
            job?.cancel()
        }
    }

    /** A new instance is running; it knows nothing yet of the devices the last one served. */
    fun onServiceConnected() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) session?.attachToCore()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun run(current: HotspotSession, method: SharingMethod) {
        var ending: HotspotException? = null
        try {
            current.share(method, leftover)
        } catch (_: CancellationException) {
            // Turned off.
        } catch (e: Exception) {
            Logs.w("hotspot sharing ended", e)
            ending = e as? HotspotException ?: HotspotException(HotspotProblem.Unknown, e.readableMessage)
        }
        withContext(NonCancellable) {
            status.update { it.stoppingAll() }
            val isHotspotOff = current.turnHotspotOff()
            session = null
            if (isHotspotOff) current.release() else keepUntilHotspotIsOff(current)
            val problem = if (isHotspotOff) ending?.problem else HotspotProblem.HotspotLeftOn
            status.value = HotspotStatus(problem = problem, detail = ending?.message)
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

    private fun HotspotStatus.stoppingAll() =
        with(HotspotPhase.Stopping, *activeMethods.toTypedArray()).copy(problem = null, detail = null)
}

@RequiresApi(Build.VERSION_CODES.R)
private class HotspotSession(private val status: MutableStateFlow<HotspotStatus>) {

    private companion object {
        val NETWORK_TIMEOUT = 10.seconds
        val ROUTE_TIMEOUT = 15.seconds
        val STOP_TIMEOUT = 10.seconds
        val RESTART_PATIENCE = 5.seconds
        val POLL_INTERVAL = 200.milliseconds
    }

    private val repository = resolveAndroidRepository()
    private val connectivity = repository.connectivity
    private val monitor = TetheringMonitor(repository.context)
    private val requests = Channel<Pair<SharingMethod, HotspotPhase>>(Channel.UNLIMITED)

    private val helpers = MutableStateFlow(HotspotHelperClient())
    private val helper get() = helpers.value

    /** The network that tethered devices use belongs to whoever holds this, so to this process. */
    private val owner = Binder()
    private val keepAlive = ConnectivityManager.NetworkCallback()
    private var isKeptAlive = false

    @Volatile
    var isReleased = false
        private set

    private val attachFailure = CompletableDeferred<HotspotException>()

    private var isHelperConnected = false

    /** Also the ones that Android may not report as running yet. */
    private val startedTypes = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var tun: ParcelFileDescriptor? = null

    /**
     * Returns only by throwing: [HotspotException] when sharing had to end, or on cancellation.
     *
     * [leftover] is an earlier session whose hotspot may still be on.
     */
    suspend fun share(method: SharingMethod, leftover: HotspotSession?): Unit = coroutineScope {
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

        startFirst(method, tethering)
        val routes = tethering.map { it.routeVia(sharedNetwork) }.distinctUntilChanged()
        var route = firstRoute(routes)
        if (route == HotspotRoute.Elsewhere) {
            // Tethering picks its upstream once, and now and then before it has heard of a network
            // this new. By now it has.
            Logs.w("the hotspot missed Qanat's network, starting it again")
            startFirst(method, tethering)
            route = firstRoute(routes)
        }
        if (route != HotspotRoute.ThroughQanat) {
            // Some phones say that tethering started and then fail to bring it up.
            throw HotspotException(
                if (tethering.value.isRunning(method)) HotspotProblem.NotRouted else method.notStarted,
                "${tethering.value}",
            )
        }

        status.update { it.with(HotspotPhase.On, method) }
        launch {
            helpers.collectLatest {
                it.gone.await()
                Logs.w("Shizuku stopped while sharing over the hotspot")
                status.update { current -> current.copy(problem = HotspotProblem.ShizukuStopped) }
                HotspotNotifier.post(HotspotProblem.ShizukuStopped)
            }
        }
        launch { throw attachFailure.await() }
        launch {
            for ([requested, phase] in requests) {
                if (phase == HotspotPhase.Starting) add(requested, tethering) else remove(requested, tethering)
            }
        }
        launch { watchMethods(tethering) }
        routes.collectLatest { route ->
            delay(route.patience)
            throw HotspotException(HotspotProblem.NotRouted, "$route")
        }
    }

    /** Null when Android does not route the devices anywhere in time. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun firstRoute(routes: Flow<HotspotRoute>): HotspotRoute? = withTimeoutOrNull(ROUTE_TIMEOUT) {
        routes
            .mapLatest { route ->
                if (route == HotspotRoute.Elsewhere) delay(route.patience)
                route
            }
            .first { it == HotspotRoute.ThroughQanat || it == HotspotRoute.Elsewhere }
    }

    fun request(method: SharingMethod, phase: HotspotPhase) {
        status.update { it.with(phase, method).copy(problem = null, detail = null) }
        val _ = requests.trySend(method to phase)
    }

    private suspend fun add(method: SharingMethod, tethering: StateFlow<TetheringState>) {
        val failure = try {
            // Already on when the user turned it on in Android's settings, and then routed here too.
            if (!tethering.value.isRunning(method)) {
                startedTypes.add(method.type)
                liveHelper().start(owner, method, typesToStop = emptySet())
            }
            val running = withTimeoutOrNull(ROUTE_TIMEOUT) { tethering.first { it.isRunning(method) } }
            ifOrNull(running == null) { HotspotException(method.notStarted, "${tethering.value}") }
        } catch (e: HotspotException) {
            e
        } catch (e: RemoteException) {
            HotspotException(HotspotProblem.ShizukuNotReady, e.readableMessage)
        }
        status.update {
            it.with(if (failure == null) HotspotPhase.On else HotspotPhase.Off, method)
                .copy(problem = failure?.problem, detail = failure?.message)
        }
    }

    private suspend fun remove(method: SharingMethod, tethering: StateFlow<TetheringState>) {
        try {
            val runningTypes = method.reportedTypes.intersect(tethering.value.tetheredTypes)
            (runningTypes + method.type).forEach { liveHelper().stop(it) }
            val stopped = withTimeoutOrNull(STOP_TIMEOUT) { tethering.first { !it.isRunning(method) } }
            if (stopped == null) throw HotspotException(HotspotProblem.HotspotLeftOn, "${tethering.value}")
            startedTypes.remove(method.type)
            status.update { it.with(HotspotPhase.Off, method) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logs.w("stop sharing over $method", e)
            val problem = if (e is HotspotException) e.problem else HotspotProblem.ShizukuStopped
            status.update { it.with(HotspotPhase.On, method).copy(problem = problem, detail = e.message) }
        }
    }

    /** Notices methods that ended by themselves, like USB when the cable is pulled out. */
    private suspend fun watchMethods(tethering: StateFlow<TetheringState>) {
        combine(tethering, status) { state, current ->
            SharingMethod.entries.filter { current[it] == HotspotPhase.On && !state.isRunning(it) }
        }.distinctUntilChanged().collectLatest { missing ->
            if (missing.isEmpty()) return@collectLatest
            // Android restarts the hotspot by itself now and then.
            delay(RESTART_PATIENCE)
            val problem = missing.last().turnedOff
            if ((status.value.activeMethods - missing.toSet()).isEmpty()) {
                throw HotspotException(problem, "${tethering.value}")
            }
            status.update { it.with(HotspotPhase.Off, *missing.toTypedArray()).copy(problem = problem) }
        }
    }

    /** The helper, or a new one when it ended with Shizuku and Shizuku is back. */
    private suspend fun liveHelper(): HotspotHelperClient {
        val current = helper
        if (!current.gone.isCompleted) return current
        val replacement = HotspotHelperClient()
        try {
            replacement.connect()
        } catch (e: Exception) {
            replacement.disconnect()
            throw e
        }
        helpers.value = replacement
        current.disconnect()
        return replacement
    }

    private suspend fun startFirst(method: SharingMethod, tethering: StateFlow<TetheringState>) {
        startedTypes.add(method.type)
        try {
            helper.start(owner, method, typesToStop = tethering.value.tetheredTypes)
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
                if (isOff) delay(RESTART_PATIENCE)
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
        val replacement = HotspotHelperClient()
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

    /** The network goes last: without it, Android would move the devices to the phone's own connection. */
    private suspend fun tryClose(client: HotspotHelperClient, runningTypes: Set<Int>): Boolean = try {
        (runningTypes + startedTypes).forEach { client.stop(it) }
        val isOff = withTimeoutOrNull(STOP_TIMEOUT) { monitor.states.first { it.tetheredTypes.isEmpty() } } != null
        if (isOff) client.close(runningTypes = emptySet())
        isOff
    } catch (e: Exception) {
        Logs.w("turn the hotspot off", e)
        false
    }
}
