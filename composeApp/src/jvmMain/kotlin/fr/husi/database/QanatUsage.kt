package fr.husi.database

import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import fr.husi.database.preference.int
import fr.husi.database.preference.long
import fr.husi.database.preference.string
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import kotlin.time.Clock

/** Upload and download bytes. */
data class UsageBytes(val upload: Long = 0L, val download: Long = 0L) {
    val total: Long get() = upload + download

    operator fun plus(other: UsageBytes) = UsageBytes(upload + other.upload, download + other.download)

    fun coerceAtLeastZero() = UsageBytes(upload.coerceAtLeast(0L), download.coerceAtLeast(0L))
}

/** One day of proxied traffic. */
data class DailyUsage(val date: LocalDate, val bytes: UsageBytes)

/**
 * Qanat's persistent data usage counter.
 *
 * The lifetime total survives reconnects and app restarts and is cleared only by
 * [resetTotal]. The daily history feeds the monthly view and the monthly alert, and is
 * kept for [HISTORY_DAYS] days whatever the user resets.
 *
 * Dates use kotlinx-datetime, not java.time: java.time needs API 26 on Android, and only
 * lint notices that in jvmMain (see the `lint` block in composeApp/build.gradle.kts).
 *
 * Both processes use it: `:bg` adds traffic, the UI reads and resets. The configuration
 * store is a multi-process DataStore, so every write is atomic across processes.
 */
object QanatUsage {

    private const val KEY_TOTAL_UPLOAD = "qanatUsageTotalUpload"
    private const val KEY_TOTAL_DOWNLOAD = "qanatUsageTotalDownload"
    private const val KEY_TOTAL_SINCE = "qanatUsageTotalSince"
    private const val KEY_DAILY = "qanatUsageDaily"
    private const val KEY_ALERT_LIMIT_GB = "qanatUsageAlertLimitGb"
    private const val KEY_ALERT_SENT_MONTH = "qanatUsageAlertSentMonth"
    private const val KEY_SESSION_STORED_UPLOAD = "qanatUsageSessionStoredUpload"
    private const val KEY_SESSION_STORED_DOWNLOAD = "qanatUsageSessionStoredDownload"

    /** About 13 months, enough to compare a month with the same month last year. */
    private const val HISTORY_DAYS = 400
    private const val BYTES_PER_GB = 1_000_000_000L

    private const val DAY_SEPARATOR = ';'
    private const val DATE_SEPARATOR = '='
    private const val VALUE_SEPARATOR = ':'

    private val store get() = DataStore.configurationStore

    private val totalUpload = store.long(KEY_TOTAL_UPLOAD)
    private val totalDownload = store.long(KEY_TOTAL_DOWNLOAD)

    /** Epoch milliseconds of the last reset, 0 when never reset. */
    val totalSince = store.long(KEY_TOTAL_SINCE)

    private val daily = store.string(KEY_DAILY)

    /** Monthly alert threshold in GB; 0 turns the alert off. */
    val alertLimitGb = store.int(KEY_ALERT_LIMIT_GB)

    /** The month (yyyy-MM) an alert was last shown for, so it fires once a month. */
    private val alertSentMonth = store.string(KEY_ALERT_SENT_MONTH)

    /**
     * The core's session totals that `:bg` has already added to storage. The UI adds the
     * rest of the running session on top, so the card counts live without `:bg` waking up.
     */
    private val sessionStoredUpload = store.long(KEY_SESSION_STORED_UPLOAD)
    private val sessionStoredDownload = store.long(KEY_SESSION_STORED_DOWNLOAD)

    /** Today in the phone's time zone, the day that traffic is counted towards. */
    fun currentDate(): LocalDate = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

    fun totalFlow(): Flow<UsageBytes> = combine(totalUpload.flow(), totalDownload.flow()) { upload, download ->
        UsageBytes(upload, download)
    }

    fun sessionStoredFlow(): Flow<UsageBytes> = combine(
        sessionStoredUpload.flow(),
        sessionStoredDownload.flow(),
    ) { upload, download ->
        UsageBytes(upload, download)
    }

    /** Remembers how much of the core's current session is already in storage. */
    suspend fun setSessionStored(bytes: UsageBytes) {
        sessionStoredUpload.set(bytes.upload)
        sessionStoredDownload.set(bytes.download)
    }

    /**
     * The traffic of a running session that is not in storage yet.
     *
     * [sessionTotal] is the core's running total and [stored] the part of it already added.
     * A total smaller than [stored] means the core restarted its counters, so all of it is new.
     */
    fun notYetStored(sessionTotal: UsageBytes, stored: UsageBytes): UsageBytes = UsageBytes(
        upload = notYetStored(sessionTotal.upload, stored.upload),
        download = notYetStored(sessionTotal.download, stored.download),
    )

    private fun notYetStored(sessionTotal: Long, stored: Long): Long =
        if (sessionTotal >= stored) sessionTotal - stored else sessionTotal

    fun dailyFlow(): Flow<List<DailyUsage>> = daily.flow().map(::parseDaily)

    suspend fun total(): UsageBytes = UsageBytes(totalUpload.get(), totalDownload.get())

    suspend fun history(): List<DailyUsage> = parseDaily(daily.get())

    suspend fun month(month: YearMonth): UsageBytes = monthOf(history(), month)

    /**
     * Adds proxied traffic to the lifetime total and to today's entry, and remembers
     * [sessionStored] like [setSessionStored]. All in one write, so the UI never sees half of it
     * and the file is rewritten once instead of five times.
     */
    suspend fun add(
        bytes: UsageBytes,
        today: LocalDate = currentDate(),
        sessionStored: UsageBytes? = null,
    ) {
        if (bytes.total <= 0L) return
        store.edit { preferences ->
            if (sessionStored != null) {
                preferences[longPreferencesKey(KEY_SESSION_STORED_UPLOAD)] = sessionStored.upload
                preferences[longPreferencesKey(KEY_SESSION_STORED_DOWNLOAD)] = sessionStored.download
            }

            val uploadKey = longPreferencesKey(KEY_TOTAL_UPLOAD)
            val downloadKey = longPreferencesKey(KEY_TOTAL_DOWNLOAD)
            preferences[uploadKey] = (preferences[uploadKey] ?: 0L) + bytes.upload
            preferences[downloadKey] = (preferences[downloadKey] ?: 0L) + bytes.download

            val dailyKey = stringPreferencesKey(KEY_DAILY)
            val days = parseDaily(preferences[dailyKey].orEmpty())
                .associateTo(LinkedHashMap()) { it.date to it.bytes }
            days[today] = (days[today] ?: UsageBytes()) + bytes
            val oldest = today.minus(HISTORY_DAYS, DateTimeUnit.DAY)
            preferences[dailyKey] = encodeDaily(days.filterKeys { it > oldest })
        }
    }

    /**
     * Sets the lifetime total back to zero.
     *
     * [notYetStored] is the running session's traffic that is still to be added to the total. It
     * is taken off in advance, or it would show up again right after the reset.
     */
    suspend fun resetTotal(
        notYetStored: UsageBytes = UsageBytes(),
        now: Long = System.currentTimeMillis(),
    ) {
        totalUpload.set(-notYetStored.upload)
        totalDownload.set(-notYetStored.download)
        totalSince.set(now)
    }

    /**
     * Returns this month's usage when it has just passed the alert limit and no alert
     * was shown for this month yet, and marks the alert as shown. Otherwise null.
     */
    suspend fun takeMonthlyAlert(today: LocalDate = currentDate()): UsageBytes? {
        val limitGb = alertLimitGb.get()
        if (limitGb <= 0) return null
        val month = today.yearMonth
        val used = month(month)
        if (used.total < limitGb * BYTES_PER_GB) return null
        val monthKey = month.toString()
        if (alertSentMonth.get() == monthKey) return null
        alertSentMonth.set(monthKey)
        return used
    }

    fun monthOf(history: List<DailyUsage>, month: YearMonth): UsageBytes = history
        .filter { it.date.yearMonth == month }
        .fold(UsageBytes()) { sum, day -> sum + day.bytes }

    internal fun parseDaily(encoded: String): List<DailyUsage> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(DAY_SEPARATOR).mapNotNull { entry ->
            val date = entry.substringBefore(DATE_SEPARATOR, "")
            val values = entry.substringAfter(DATE_SEPARATOR, "")
            val upload = values.substringBefore(VALUE_SEPARATOR, "").toLongOrNull()
            val download = values.substringAfter(VALUE_SEPARATOR, "").toLongOrNull()
            val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
            if (parsedDate == null || upload == null || download == null) {
                null
            } else {
                DailyUsage(parsedDate, UsageBytes(upload, download))
            }
        }.sortedBy { it.date }
    }

    internal fun encodeDaily(days: Map<LocalDate, UsageBytes>): String = days.entries
        .sortedBy { it.key }
        .joinToString(DAY_SEPARATOR.toString()) { (key, value) ->
            "$key$DATE_SEPARATOR${value.upload}$VALUE_SEPARATOR${value.download}"
        }
}
