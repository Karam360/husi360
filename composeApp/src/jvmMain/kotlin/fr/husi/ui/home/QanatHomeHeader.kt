package fr.husi.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.husi.bg.BackendState
import fr.husi.bg.ServiceState
import fr.husi.compose.LocalSnackbarEmitter
import fr.husi.compose.collectAsStateWithLifecycle
import fr.husi.compose.rememberVpnServiceLauncher
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.QanatUsage
import fr.husi.database.UsageBytes
import fr.husi.ktx.DisplayTime
import fr.husi.ktx.formatBytes
import fr.husi.ktx.formatMemoryBytes
import fr.husi.proto.daemon.Status
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.ic_service_active
import fr.husi.resources.qanat_blocked
import fr.husi.resources.qanat_blocked_text
import fr.husi.resources.qanat_connected_via
import fr.husi.resources.qanat_connecting
import fr.husi.resources.qanat_core_memory
import fr.husi.resources.qanat_disconnected
import fr.husi.resources.qanat_plan
import fr.husi.resources.qanat_plan_days_left
import fr.husi.resources.qanat_plan_expired
import fr.husi.resources.qanat_speed
import fr.husi.resources.qanat_tap_to_connect
import fr.husi.resources.qanat_unblock
import fr.husi.resources.reset
import fr.husi.resources.subscription_expire
import fr.husi.resources.subscription_traffic
import fr.husi.resources.subscription_used
import fr.husi.resources.usage_reset_message
import fr.husi.resources.usage_reset_title
import fr.husi.resources.usage_session
import fr.husi.resources.usage_this_month
import fr.husi.resources.usage_title
import fr.husi.resources.usage_total
import fr.husi.resources.vpn_permission_denied
import fr.husi.ui.StringOrRes
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.core.context.GlobalContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Sand colour of the Qanat mark, used for the connected state. */
private val QanatAmber = Color(0xFFF5A524)
private val QanatNight = Color(0xFF1B2440)

/**
 * Qanat's home header: the big connect button, live speed, and the usage card.
 * It sits above the connection list, where one tap switches connection.
 */
@Composable
fun QanatHomeHeader(
    modifier: Modifier = Modifier,
    onOpenHotspotPage: () -> Unit,
) {
    val snackbar = LocalSnackbarEmitter.current
    val scope = rememberCoroutineScope()
    val status by BackendState.status.collectAsStateWithLifecycle()
    val state = status.state
    val isBlockedFlag by DataStore.isInternetBlocked.collectAsStateWithLifecycle()
    val isBlocked = isBlockedFlag && !state.started
    val connector = rememberVpnServiceLauncher {
        snackbar.show(StringOrRes.Res(Res.string.vpn_permission_denied))
    }

    // Live numbers come straight from the core, and only while this screen is
    // visible and connected: collectAsStateWithLifecycle stops the stream otherwise.
    val liveFlow = remember(state.connected) { liveStatusFlow(state.connected) }
    val live by liveFlow.collectAsStateWithLifecycle(initialValue = null)

    val total by remember { QanatUsage.totalFlow() }.collectAsStateWithLifecycle(UsageBytes())
    val history by remember { QanatUsage.dailyFlow() }.collectAsStateWithLifecycle(emptyList())
    val thisMonth = remember(history) {
        QanatUsage.monthOf(history, QanatUsage.currentDate().yearMonth)
    }
    val sessionStored by remember { QanatUsage.sessionStoredFlow() }
        .collectAsStateWithLifecycle(UsageBytes())
    val session = live?.let { UsageBytes(it.uplinkTotal, it.downlinkTotal) }
    // The service stores traffic only every few minutes, so add what it has not stored yet.
    val notYetStored = session?.let { QanatUsage.notYetStored(it, sessionStored) } ?: UsageBytes()
    // Plan data from the subscription server, shown only when it sends some.
    val plan by remember { qanatPlanFlow() }.collectAsStateWithLifecycle(null)

    var showResetDialog by remember { mutableStateOf(false) }
    var showMonthly by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ConnectButton(
            state = state,
            onClick = {
                if (state.canStop) {
                    resolveRepository().stopService()
                } else {
                    connector()
                }
            },
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                state == ServiceState.Connected -> stringResource(
                    Res.string.qanat_connected_via,
                    status.profileName.orEmpty(),
                )

                state.started -> stringResource(Res.string.qanat_connecting)
                isBlocked -> stringResource(Res.string.qanat_blocked)
                else -> stringResource(Res.string.qanat_tap_to_connect)
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        val liveStatus = live
        if (state == ServiceState.Connected && liveStatus != null) {
            Text(
                text = stringResource(
                    Res.string.qanat_speed,
                    liveStatus.uplink.formatBytes(),
                    liveStatus.downlink.formatBytes(),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (isBlocked) {
            Text(
                text = stringResource(Res.string.qanat_blocked_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            TextButton(onClick = { resolveRepository().stopService() }) {
                Text(stringResource(Res.string.qanat_unblock))
            }
        } else if (!state.started) {
            Text(
                text = stringResource(Res.string.qanat_disconnected),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        QanatHotspotButton(onOpenHotspotPage)
        Spacer(Modifier.height(8.dp))
        UsageCard(
            total = (total + notYetStored).coerceAtLeastZero(),
            thisMonth = thisMonth + notYetStored,
            session = session,
            plan = plan,
            engineMemory = liveStatus?.memory,
            onReset = { showResetDialog = true },
            onOpenMonthly = { showMonthly = true },
        )
        Spacer(Modifier.height(8.dp))
        QanatSystemShortcuts()
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(Res.string.usage_reset_title)) },
            text = { Text(stringResource(Res.string.usage_reset_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        scope.launch { QanatUsage.resetTotal(notYetStored) }
                    },
                ) { Text(stringResource(Res.string.reset)) }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }

    if (showMonthly) {
        MonthlyUsageSheet(
            history = history,
            notYetStored = notYetStored,
            onDismiss = { showMonthly = false },
        )
    }
}

private fun liveStatusFlow(connected: Boolean): Flow<Status?> {
    if (!connected) return flowOf(null)
    val coreClient = GlobalContext.get().get<CoreClient>()
    return coreClient.subscribeStatus(1.seconds)
        .map<Status, Status?> { it }
        .catch { emit(null) }
}

@Composable
private fun ConnectButton(state: ServiceState, onClick: () -> Unit) {
    val connected = state == ServiceState.Connected
    val container = when {
        connected -> QanatAmber
        state.started -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when {
        connected -> QanatNight
        state.started -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        enabled = state != ServiceState.Stopping,
        modifier = Modifier.size(136.dp),
        shape = CircleShape,
        color = container,
        contentColor = content,
        tonalElevation = 2.dp,
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = vectorResource(Res.drawable.ic_service_active),
                contentDescription = stringResource(Res.string.qanat_tap_to_connect),
                modifier = Modifier.size(72.dp),
            )
        }
    }
}

@Composable
private fun UsageCard(
    total: UsageBytes,
    thisMonth: UsageBytes,
    session: UsageBytes?,
    plan: QanatPlan?,
    engineMemory: Long?,
    onReset: () -> Unit,
    onOpenMonthly: () -> Unit,
) {
    OutlinedCard(
        onClick = onOpenMonthly,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.usage_title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReset) { Text(stringResource(Res.string.reset)) }
            }
            UsageRow(stringResource(Res.string.usage_total), total)
            UsageRow(stringResource(Res.string.usage_this_month), thisMonth)
            if (session != null) {
                UsageRow(stringResource(Res.string.usage_session), session)
            }
            if (plan != null) {
                PlanRows(plan)
            }
            if (engineMemory != null && engineMemory > 0L) {
                Text(
                    text = stringResource(Res.string.qanat_core_memory, engineMemory.formatMemoryBytes()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun PlanRows(plan: QanatPlan) {
    val daysLeft = plan.daysLeft(Clock.System.now().epochSeconds)
    val remaining = plan.remaining
    val running = plan.usedFraction >= PLAN_WARN_FRACTION ||
        (daysLeft != null && daysLeft <= PLAN_WARN_DAYS)
    val accent = if (running) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    Text(
        text = stringResource(Res.string.qanat_plan),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 8.dp),
    )
    Text(
        text = if (remaining != null) {
            stringResource(
                Res.string.subscription_traffic,
                plan.used.formatBytes(),
                remaining.formatBytes(),
            )
        } else {
            stringResource(Res.string.subscription_used, plan.used.formatBytes())
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    if (remaining != null) {
        LinearProgressIndicator(
            progress = { plan.usedFraction },
            color = accent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
        )
    }
    if (daysLeft != null) {
        Text(
            text = if (daysLeft == 0L) {
                stringResource(Res.string.qanat_plan_expired)
            } else {
                stringResource(
                    Res.string.subscription_expire,
                    DisplayTime.date(Instant.fromEpochSeconds(plan.expiry)),
                ) + " · " + pluralStringResource(Res.plurals.qanat_plan_days_left, daysLeft.toInt(), daysLeft.toInt())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (running) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Warn in red from 90% of the data used, or 3 days before the plan ends. */
private const val PLAN_WARN_FRACTION = 0.9f
private const val PLAN_WARN_DAYS = 3L

@Composable
private fun UsageRow(label: String, bytes: UsageBytes) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "↑ ${bytes.upload.formatBytes()}   ↓ ${bytes.download.formatBytes()}   = ${bytes.total.formatBytes()}",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
