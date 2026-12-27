package fr.husi.ui.home

import fr.husi.database.SubscriptionBean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QanatPlanTest {

    private fun bean(used: Long = 0L, remaining: Long = 0L, expiry: Long = 0L) =
        SubscriptionBean().apply {
            bytesUsed = used
            bytesRemaining = remaining
            expiryDate = expiry
        }

    @Test
    fun `no plan when the server reported nothing`() {
        assertNull(bean().toQanatPlan())
        // The group settings screen stores -1 when it clears the numbers.
        assertNull(bean(used = -1L, remaining = -1L, expiry = -1L).toQanatPlan())
    }

    @Test
    fun `limited plan reports the used share`() {
        val plan = bean(used = 30L, remaining = 70L).toQanatPlan()!!

        assertEquals(70L, plan.remaining)
        assertEquals(0.3f, plan.usedFraction, 0.0001f)
        assertNull(plan.daysLeft(nowEpochSeconds = 0L))
    }

    @Test
    fun `unlimited plan with only usage has no limit`() {
        // -1 is what an update stores; earlier versions stored the negative usage.
        for (remaining in listOf(-1L, -5L)) {
            val plan = bean(used = 5L, remaining = remaining).toQanatPlan()!!

            assertNull(plan.remaining)
            assertEquals(0f, plan.usedFraction)
        }
    }

    @Test
    fun `used up plan is full instead of unlimited`() {
        val plan = bean(used = 100L, remaining = 0L).toQanatPlan()!!

        assertEquals(0L, plan.remaining)
        assertEquals(1f, plan.usedFraction)
    }

    @Test
    fun `days left round a started day up and stop at zero`() {
        val day = 24L * 60L * 60L
        val plan = bean(expiry = 10 * day).toQanatPlan()!!

        assertEquals(10L, plan.daysLeft(nowEpochSeconds = 0L))
        assertEquals(1L, plan.daysLeft(nowEpochSeconds = 10 * day - 1))
        assertEquals(0L, plan.daysLeft(nowEpochSeconds = 10 * day))
        assertEquals(0L, plan.daysLeft(nowEpochSeconds = 11 * day))
    }
}
