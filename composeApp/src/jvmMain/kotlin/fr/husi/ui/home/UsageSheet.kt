package fr.husi.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.husi.compose.theme.LocalAccentColors
import fr.husi.database.DailyUsage
import fr.husi.database.QanatUsage
import fr.husi.database.UsageBytes
import fr.husi.ktx.DisplayTime
import fr.husi.ktx.formatBytes
import fr.husi.ktx.formatMemoryBytes
import fr.husi.resources.Res
import fr.husi.resources.cancel
import fr.husi.resources.qanat_core_memory
import fr.husi.resources.qanat_plan
import fr.husi.resources.reset
import fr.husi.resources.subscription_expire
import fr.husi.resources.subscription_traffic
import fr.husi.resources.subscription_used
import fr.husi.resources.usage_alert_limit
import fr.husi.resources.usage_last_30_days
import fr.husi.resources.usage_last_month
import fr.husi.resources.usage_reset_message
import fr.husi.resources.usage_reset_title
import fr.husi.resources.usage_session
import fr.husi.resources.usage_this_month
import fr.husi.resources.usage_title
import fr.husi.resources.usage_total
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

private const val CHART_DAYS = 30

/** All usage numbers: totals, the plan, a 30-day bar chart and the monthly alert limit. */
@Composable
internal fun UsageSheet(
    usage: HomeUsage,
    onDismiss: () -> Unit,
) {
    var showResetDialog by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.usage_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { showResetDialog = true }) {
                    Text(stringResource(Res.string.reset))
                }
            }
            Spacer(Modifier.height(8.dp))
            if (usage.session != null) {
                UsageRow(stringResource(Res.string.usage_session), usage.session)
            }
            MonthRows(usage)
            UsageRow(stringResource(Res.string.usage_total), usage.total)
            if (usage.plan != null) {
                PlanSection(usage.plan)
            }
            SectionTitle(stringResource(Res.string.usage_last_30_days))
            DailyBars(rememberLastDays(usage))
            Spacer(Modifier.height(16.dp))
            AlertLimitField()
            if (usage.engineMemory != null) {
                Text(
                    text = stringResource(
                        Res.string.qanat_core_memory,
                        usage.engineMemory.formatMemoryBytes(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (showResetDialog) {
        ResetTotalDialog(
            notYetStored = usage.notYetStored,
            onDismiss = { showResetDialog = false },
        )
    }
}

@Composable
private fun ResetTotalDialog(notYetStored: UsageBytes, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.usage_reset_title)) },
        text = { Text(stringResource(Res.string.usage_reset_message)) },
        confirmButton = {
            TextButton(
                onClick = {
                    scope.launch {
                        QanatUsage.resetTotal(notYetStored)
                        onDismiss()
                    }
                },
            ) { Text(stringResource(Res.string.reset)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

@Composable
private fun MonthRows(usage: HomeUsage) {
    val lastMonth = remember(usage.history) {
        QanatUsage.monthOf(usage.history, QanatUsage.currentDate().yearMonth.minusMonth())
    }
    UsageRow(stringResource(Res.string.usage_this_month), usage.thisMonth)
    UsageRow(stringResource(Res.string.usage_last_month), lastMonth)
}

@Composable
private fun PlanSection(plan: QanatPlan) {
    val remaining = plan.remaining
    SectionTitle(stringResource(Res.string.qanat_plan))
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
            color = plan.color(),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
    }
    val daysText = plan.daysText() ?: return
    Text(
        text = stringResource(
            Res.string.subscription_expire,
            DisplayTime.date(Instant.fromEpochSeconds(plan.expiry)),
        ) + " · " + daysText,
        style = MaterialTheme.typography.bodyMedium,
        color = if (plan.isRunningOut()) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

@Composable
private fun rememberLastDays(usage: HomeUsage): List<DailyUsage> =
    remember(usage.history, usage.notYetStored) {
        val today = QanatUsage.currentDate()
        val byDate = usage.history.associate { it.date to it.bytes }
        (CHART_DAYS - 1 downTo 0).map { offset ->
            val date = today.minus(offset, DateTimeUnit.DAY)
            val stored = byDate[date] ?: UsageBytes()
            DailyUsage(date, if (date == today) stored + usage.notYetStored else stored)
        }
    }

@Composable
private fun AlertLimitField() {
    val scope = rememberCoroutineScope()
    var limitText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        limitText = QanatUsage.alertLimitGb.get().takeIf { it > 0 }?.toString().orEmpty()
    }
    OutlinedTextField(
        value = limitText,
        onValueChange = { input ->
            val digits = input.filter(Char::isDigit).take(5)
            limitText = digits
            scope.launch { QanatUsage.alertLimitGb.set(digits.toIntOrNull() ?: 0) }
        },
        label = { Text(stringResource(Res.string.usage_alert_limit)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun UsageRow(label: String, bytes: UsageBytes) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(bytes.total.formatBytes(), style = MaterialTheme.typography.titleMedium)
            Text(
                text = "↑ ${bytes.upload.formatBytes()}   ↓ ${bytes.download.formatBytes()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DailyBars(days: List<DailyUsage>) {
    val peak = days.maxOfOrNull { it.bytes.total }?.takeIf { it > 0L } ?: 1L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (day in days) {
            val fraction = (day.bytes.total.toFloat() / peak).coerceIn(0.02f, 1f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(fraction)
                    .background(LocalAccentColors.current.accent, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)),
            )
        }
    }
}
