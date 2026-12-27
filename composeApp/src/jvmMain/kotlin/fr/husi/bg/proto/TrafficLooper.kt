package fr.husi.bg.proto

import fr.husi.bg.SpeedStats
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.QanatUsage
import fr.husi.database.UsageBytes
import fr.husi.fmt.ConfigMetadata
import fr.husi.ktx.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Folds the core's traffic counters into Qanat's persistent usage totals.
 *
 * Battery first: nothing here runs on a short timer. The core keeps counting every
 * byte in memory by itself, so its totals are read only
 * - when the screen turns on or off,
 * - every [SCREEN_ON_FOLD_INTERVAL] while the screen is on, so a crash loses little,
 * - and when the service stops.
 * While the screen is off nothing is scheduled at all, so the phone can sleep.
 *
 * Live speed is not computed here: the UI reads it from the core itself, and only
 * while a screen that shows it is visible.
 */
class TrafficLooper(
    private val coreClient: CoreClient,
    private val metadata: ConfigMetadata,
    private val scope: CoroutineScope,
    @Suppress("unused") private val onSpeedUpdate: (suspend (SpeedStats) -> Unit)? = null,
    /** Called once a month, when this month's usage passes the user's alert limit. */
    private val onMonthlyAlert: (suspend (UsageBytes) -> Unit)? = null,
) {

    private companion object {
        val SCREEN_ON_FOLD_INTERVAL = 5.minutes
        val STATUS_READ_TIMEOUT = 5.seconds

        /** The core sends its status right away; this only spaces any follow-up messages. */
        val STATUS_PROBE_INTERVAL = 1.seconds
    }

    private var job: Job? = null
    private val foldMutex = Mutex()
    private val screenOn = MutableStateFlow(true)

    /** Core totals already folded into storage during this service run. */
    private var foldedUpload = 0L
    private var foldedDownload = 0L

    /** The profile this session's traffic is counted towards. */
    private val countedProfile: ProxyEntity? = metadata.trafficProfiles.singleOrNull()
        ?: metadata.trafficProfiles.firstOrNull()

    fun start() {
        job = scope.launch {
            QanatUsage.setSessionStored(UsageBytes())
            screenOn.collectLatest { on ->
                fold()
                if (!on) return@collectLatest
                while (true) {
                    delay(SCREEN_ON_FOLD_INTERVAL)
                    fold()
                }
            }
        }
    }

    /** Called by the platform when the display turns on or off. */
    fun onScreenChanged(on: Boolean) {
        screenOn.value = on
    }

    suspend fun stop() {
        job?.cancel()
        job = null
        fold()
        Logs.d("traffic folded on stop")
    }

    /** Reads the core's running totals once and stores what is new since the last read. */
    suspend fun fold() = foldMutex.withLock {
        val status = withTimeoutOrNull(STATUS_READ_TIMEOUT) {
            coreClient.subscribeStatus(STATUS_PROBE_INTERVAL).firstOrNull()
        } ?: return@withLock
        if (!status.trafficAvailable) return@withLock

        // Once read, the numbers have to be stored completely: turning the screen off or stopping
        // cancels this coroutine, and traffic lost halfway through is never counted again.
        withContext(NonCancellable) {
            store(UsageBytes(status.uplinkTotal, status.downlinkTotal))
        }
    }

    private suspend fun store(sessionTotal: UsageBytes) {
        val (upload, download) = QanatUsage.notYetStored(
            sessionTotal,
            UsageBytes(foldedUpload, foldedDownload),
        )
        foldedUpload = sessionTotal.upload
        foldedDownload = sessionTotal.download
        if (upload <= 0L && download <= 0L) return

        QanatUsage.add(UsageBytes(upload, download), sessionStored = sessionTotal)
        QanatUsage.takeMonthlyAlert()?.let { onMonthlyAlert?.invoke(it) }
        val profile = countedProfile
        if (profile != null && DataStore.profileTrafficStatistics.get()) {
            profile.tx += upload
            profile.rx += download
            ProfileManager.updateTraffic(profile, profile.tx, profile.rx)
        }
    }
}
