package fr.husi.ui.home

import fr.husi.database.SubscriptionBean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

        assertTrue(plan.hasLimit)
        assertEquals(0.3f, plan.usedFraction, 0.0001f)
        assertNull(plan.daysLeft(nowEpochSeconds = 0L))
    }

    @Test
    fun `unlimited plan with only usage has no limit`() {
        val plan = bean(used = 5L).toQanatPlan()!!

        assertFalse(plan.hasLimit)
        assertEquals(0f, plan.usedFraction)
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
