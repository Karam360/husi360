package fr.husi.database

import fr.husi.database.preference.reset
import fr.husi.test.HusiKoinTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class QanatUsageTest : HusiKoinTest() {

    override suspend fun postStartKoin() {
        DataStore.configurationStore.reset()
    }

    @Test
    fun `daily history written by earlier versions still parses`() {
        val stored = "2026-11-30=10:20;2026-12-01=1:2;2026-12-17=3:4"

        val days = QanatUsage.parseDaily(stored)

        assertEquals(
            listOf(
                DailyUsage(LocalDate(2026, 11, 30), UsageBytes(10, 20)),
                DailyUsage(LocalDate(2026, 12, 1), UsageBytes(1, 2)),
                DailyUsage(LocalDate(2026, 12, 17), UsageBytes(3, 4)),
            ),
            days,
        )
    }

    @Test
    fun `encoding then parsing keeps every day`() {
        val days = mapOf(
            LocalDate(2026, 12, 17) to UsageBytes(3, 4),
            LocalDate(2026, 1, 2) to UsageBytes(5, 6),
        )

        val encoded = QanatUsage.encodeDaily(days)

        assertEquals("2026-01-02=5:6;2026-12-17=3:4", encoded)
        assertEquals(days, QanatUsage.parseDaily(encoded).associate { it.date to it.bytes })
    }

    @Test
    fun `broken entries are skipped`() {
        val days = QanatUsage.parseDaily("2026-12-17=3:4;not-a-date=1:2;2026-12-18=x:2;")

        assertEquals(listOf(DailyUsage(LocalDate(2026, 12, 17), UsageBytes(3, 4))), days)
    }

    @Test
    fun `month sums only the days of that month`() {
        val history = QanatUsage.parseDaily("2026-11-30=10:20;2026-12-01=1:2;2026-12-17=3:4")

        assertEquals(UsageBytes(4, 6), QanatUsage.monthOf(history, YearMonth(2026, 12)))
        assertEquals(UsageBytes(10, 20), QanatUsage.monthOf(history, YearMonth(2026, 11)))
    }

    @Test
    fun `traffic on the same day adds up and old days are dropped`() = runTest {
        val today = LocalDate(2026, 12, 17)
        QanatUsage.add(UsageBytes(1, 2), LocalDate(2025, 11, 1))
        QanatUsage.add(UsageBytes(1, 2), today)
        QanatUsage.add(UsageBytes(3, 4), today)

        assertEquals(listOf(DailyUsage(today, UsageBytes(4, 6))), QanatUsage.history())
        assertEquals(UsageBytes(5, 8), QanatUsage.total())
    }

    @Test
    fun `monthly alert fires once a month after the limit`() = runTest {
        val today = LocalDate(2026, 12, 17)
        QanatUsage.alertLimitGb.set(1)
        QanatUsage.add(UsageBytes(0, 999_999_999), today)
        assertNull(QanatUsage.takeMonthlyAlert(today))

        QanatUsage.add(UsageBytes(1, 0), today)
        assertNotNull(QanatUsage.takeMonthlyAlert(today))
        assertNull(QanatUsage.takeMonthlyAlert(today))
    }

    @Test
    fun notYetStoredIsTheRestOfTheSession() {
        val rest = QanatUsage.notYetStored(
            sessionTotal = UsageBytes(upload = 100, download = 500),
            stored = UsageBytes(upload = 40, download = 200),
        )
        assertEquals(UsageBytes(upload = 60, download = 300), rest)
    }

    @Test
    fun notYetStoredCountsEverythingAfterCoreRestart() {
        val rest = QanatUsage.notYetStored(
            sessionTotal = UsageBytes(upload = 10, download = 20),
            stored = UsageBytes(upload = 40, download = 200),
        )
        assertEquals(UsageBytes(upload = 10, download = 20), rest)
    }

    @Test
    fun `adding traffic remembers what is stored of the session`() = runTest {
        val today = LocalDate(2026, 12, 17)

        QanatUsage.add(UsageBytes(1, 2), today, sessionStored = UsageBytes(10, 20))

        assertEquals(UsageBytes(1, 2), QanatUsage.total())
        assertEquals(UsageBytes(10, 20), QanatUsage.sessionStoredFlow().first())
    }

    @Test
    fun `reset during a connection leaves nothing behind`() = runTest {
        val today = LocalDate(2026, 12, 17)
        val notYetStored = UsageBytes(5, 6)
        QanatUsage.add(UsageBytes(100, 200), today)

        QanatUsage.resetTotal(notYetStored)
        assertEquals(UsageBytes(), QanatUsage.total() + notYetStored)

        QanatUsage.add(notYetStored, today)
        assertEquals(UsageBytes(), QanatUsage.total())
        assertEquals(UsageBytes(105, 206), QanatUsage.month(YearMonth(2026, 12)))
    }
}
