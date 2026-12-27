@file:OptIn(ExperimentalStdlibApi::class)

package fr.husi.ui.home

import fr.husi.database.DataStore
import fr.husi.database.ProfileManager
import fr.husi.database.SagerDatabase
import fr.husi.database.SubscriptionBean
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest

/**
 * Plan data that a subscription server reports in its Subscription-Userinfo header
 * (3x-ui does this when a client has a traffic limit or an expiry date).
 *
 * @property used bytes used, upload plus download.
 * @property remaining bytes left, or 0 when the plan has no limit.
 * @property expiry expiry time in epoch seconds, or 0 when the plan never expires.
 */
data class QanatPlan(
    val used: Long,
    val remaining: Long,
    val expiry: Long,
) {
    val hasLimit: Boolean get() = remaining > 0L

    /** Share of the plan used, from 0 to 1; only meaningful when [hasLimit]. */
    val usedFraction: Float
        get() = if (hasLimit) (used.toDouble() / (used + remaining).toDouble()).toFloat() else 0f

    /** Whole days left before [expiry], counting a started day as left; null without an expiry. */
    fun daysLeft(nowEpochSeconds: Long): Long? {
        if (expiry <= 0L) return null
        val seconds = expiry - nowEpochSeconds
        if (seconds <= 0L) return 0L
        return (seconds + SECONDS_PER_DAY - 1) / SECONDS_PER_DAY
    }

    private companion object {
        const val SECONDS_PER_DAY = 24L * 60L * 60L
    }
}

/** Returns null when the server reported nothing, so the card shows no plan row. */
internal fun SubscriptionBean.toQanatPlan(): QanatPlan? {
    val used = bytesUsed.coerceAtLeast(0L)
    val remaining = bytesRemaining.coerceAtLeast(0L)
    val expiry = expiryDate.coerceAtLeast(0L)
    if (used == 0L && remaining == 0L && expiry == 0L) return null
    return QanatPlan(used = used, remaining = remaining, expiry = expiry)
}

/**
 * The plan of the subscription that holds the selected connection. It follows the selection
 * and the subscription's own updates, and costs nothing between them: both are database flows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun qanatPlanFlow(): Flow<QanatPlan?> = DataStore.selectedProxy.flow()
    .mapLatest { id -> ifOrNull(id > 0L) { ProfileManager.getProfile(id)?.groupId } }
    .distinctUntilChanged()
    .flatMapLatest { groupId ->
        if (groupId == null) {
            flowOf(null)
        } else {
            SagerDatabase.groupDao.getById(groupId).map { it?.subscription?.toQanatPlan() }
        }
    }
    .distinctUntilChanged()
    .catch { emit(null) }
