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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.husi.database.DailyUsage
import fr.husi.database.QanatUsage
import fr.husi.database.UsageBytes
import fr.husi.ktx.formatBytes
import fr.husi.resources.Res
import fr.husi.resources.usage_alert_limit
import fr.husi.resources.usage_last_30_days
import fr.husi.resources.usage_last_month
import fr.husi.resources.usage_monthly_title
import fr.husi.resources.usage_this_month
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.minusMonth
import kotlinx.datetime.yearMonth
import org.jetbrains.compose.resources.stringResource

private const val CHART_DAYS = 30
private val BarColor = Color(0xFFE0B872)

/** This month, last month, a 30-day bar chart and the monthly alert limit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyUsageSheet(
    history: List<DailyUsage>,
    /** Today's traffic that the service has not stored yet; shown on top of [history]. */
    notYetStored: UsageBytes,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val today = remember { QanatUsage.currentDate() }
    val thisMonth = remember(history, notYetStored) {
        QanatUsage.monthOf(history, today.yearMonth) + notYetStored
    }
    val lastMonth = remember(history) {
        QanatUsage.monthOf(history, today.yearMonth.minusMonth())
    }
    val lastDays = remember(history, notYetStored) {
        val byDate = history.associate { it.date to it.bytes }
        (CHART_DAYS - 1 downTo 0).map { offset ->
            val date = today.minus(offset, DateTimeUnit.DAY)
            val stored = byDate[date] ?: UsageBytes()
            DailyUsage(date, if (date == today) stored + notYetStored else stored)
        }
    }
    var limitText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        limitText = QanatUsage.alertLimitGb.get().takeIf { it > 0 }?.toString().orEmpty()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(Res.string.usage_monthly_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(12.dp))
            MonthRow(stringResource(Res.string.usage_this_month), thisMonth)
            MonthRow(stringResource(Res.string.usage_last_month), lastMonth)
            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(Res.string.usage_last_30_days),
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(8.dp))
            DailyBars(lastDays)
            Spacer(Modifier.height(16.dp))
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
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MonthRow(label: String, bytes: UsageBytes) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(bytes.total.formatBytes(), style = MaterialTheme.typography.bodyLarge)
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
                    .background(BarColor, RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp)),
            )
        }
    }
}
