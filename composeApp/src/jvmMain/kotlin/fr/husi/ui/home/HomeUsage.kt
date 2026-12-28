package fr.husi.ui.home

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.core.CoreClient
import fr.husi.database.DailyUsage
import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.QanatUsage
import fr.husi.database.UsageBytes
import fr.husi.ktx.formatBytes
import fr.husi.ktx.isolateLeftToRight
import fr.husi.proto.daemon.Status
import fr.husi.resources.Res
import fr.husi.resources.qanat_plan_days_left
import fr.husi.resources.qanat_plan_expired
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.GlobalContext

/** The numbers that the home page and its usage sheet show. */
@Immutable
internal data class HomeUsage(
    val total: UsageBytes,
    val thisMonth: UsageBytes,
    val history: List<DailyUsage>,
    /** Traffic of the running connection that the service has not stored yet. */
    val notYetStored: UsageBytes,
    /** Traffic of the running connection, or null while disconnected. */
    val session: UsageBytes?,
    /** Bytes per second, or null while disconnected. */
    val speed: UsageBytes?,
    val engineMemory: Long?,
    /** Plan data from the subscription server, or null when it sends none. */
    val plan: QanatPlan?,
)

internal fun Long.bytesText(): String = formatBytes().isolateLeftToRight()

@Composable
internal fun rememberHomeUsage(isConnected: Boolean): HomeUsage {
    // Live numbers come straight from the core, and only while this screen is
    // visible and connected: collectAsStateWithLifecycle stops the stream otherwise.
    val liveFlow = remember(isConnected) { liveStatusFlow(isConnected) }
    val live by liveFlow.collectAsStateWithLifecycle(initialValue = null)
    val status = live.takeIf { isConnected }

    val total by remember { QanatUsage.totalFlow() }.collectAsStateWithLifecycle(UsageBytes())
    val history by remember { QanatUsage.dailyFlow() }.collectAsStateWithLifecycle(emptyList())
    val thisMonth = remember(history) {
        QanatUsage.monthOf(history, QanatUsage.currentDate().yearMonth)
    }
    val sessionStored by remember { QanatUsage.sessionStoredFlow() }
        .collectAsStateWithLifecycle(UsageBytes())
    val session = status?.let { UsageBytes(it.uplinkTotal, it.downlinkTotal) }
    // The service stores traffic only every few minutes, so add what it has not stored yet.
    val notYetStored = session?.let { QanatUsage.notYetStored(it, sessionStored) } ?: UsageBytes()
    val plan by remember { qanatPlanFlow() }.collectAsStateWithLifecycle(null)

    return HomeUsage(
        total = (total + notYetStored).coerceAtLeastZero(),
        thisMonth = thisMonth + notYetStored,
        history = history,
        notYetStored = notYetStored,
        session = session,
        speed = status?.let { UsageBytes(it.uplink, it.downlink) },
        engineMemory = status?.memory?.takeIf { it > 0L },
        plan = plan,
    )
}

private fun liveStatusFlow(connected: Boolean): Flow<Status?> {
    if (!connected) return flowOf(null)
    val coreClient = GlobalContext.get().get<CoreClient>()
    return coreClient.subscribeStatus(1.seconds)
        .map<Status, Status?> { it }
        .catch { emit(null) }
}

/** Name of the connection that the connect button will use, or null when there is none. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun selectedConnectionNameFlow(): Flow<String?> = DataStore.selectedProxy.flow()
    .mapLatest { id -> ProfileManager.getProfile(id)?.displayName() }
    .catch { emit(null) }

/** Warn from 90% of the data used, or 3 days before the plan ends. */
private const val PLAN_WARN_FRACTION = 0.9f
private const val PLAN_WARN_DAYS = 3L

internal fun QanatPlan.isRunningOut(): Boolean {
    val daysLeft = daysLeft(Clock.System.now().epochSeconds)
    return usedFraction >= PLAN_WARN_FRACTION || (daysLeft != null && daysLeft <= PLAN_WARN_DAYS)
}

@Composable
internal fun QanatPlan.color(): Color =
    if (isRunningOut()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

/** "5 days left", or null for a plan that never expires. */
@Composable
internal fun QanatPlan.daysText(): String? {
    val daysLeft = daysLeft(Clock.System.now().epochSeconds) ?: return null
    if (daysLeft == 0L) return stringResource(Res.string.qanat_plan_expired)
    return pluralStringResource(Res.plurals.qanat_plan_days_left, daysLeft.toInt(), daysLeft.toInt())
}
