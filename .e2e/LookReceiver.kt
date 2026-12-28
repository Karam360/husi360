package fr.husi.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import fr.husi.GroupType
import fr.husi.database.DataStore
import fr.husi.database.GroupManager
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyEntity
import fr.husi.database.ProxyGroup
import fr.husi.database.QanatUsage
import fr.husi.database.SubscriptionBean
import fr.husi.database.UsageBytes
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus

/** Emulator pictures only: fills the app with sample data. Never part of the app itself. */
class LookReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val step = intent.getStringExtra("step")
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            runCatching {
                when (step) {
                    "seed" -> seed()
                    "blocked" -> DataStore.isInternetBlocked.set(true)
                    "connect" -> resolveAndroidRepository().startService()
                    "disconnect" -> resolveAndroidRepository().stopService()
                }
            }.onFailure { Log.e("QanatLook", "step $step failed", it) }
            Log.i("QanatLook", "step $step done")
            pending.finish()
        }
    }

    private suspend fun seed() {
        val gigabyte = 1_000_000_000L
        val group = GroupManager.createGroup(
            ProxyGroup(
                name = "Sample plan",
                type = GroupType.SUBSCRIPTION,
                subscription = SubscriptionBean().apply {
                    link = "https://example.com/sub"
                    bytesUsed = 18 * gigabyte
                    bytesRemaining = 32 * gigabyte
                    expiryDate = System.currentTimeMillis() / 1000 + 12 * 24 * 3600
                },
            ),
        )
        val names = listOf("Snap", "Waze", "Backup server", "Family", "Old phone", "العمل", "Travel", "A connection with quite a long name")
        val ids = names.map { sample ->
            ProfileManager.createProfile(
                group.id,
                SOCKSBean().apply {
                    serverAddress = "10.0.2.2"
                    serverPort = 1080
                    name = sample
                },
            ).id
        }
        // Test results and traffic, so that the rows are as full as they get.
        ids.zip(listOf(148, 212, 96, 305)).forEach { [id, ping] ->
            ProfileManager.getProfile(id)?.let {
                it.status = ProxyEntity.STATUS_AVAILABLE
                it.ping = ping
                it.tx = 458_000_000L
                it.rx = 9_200_000_000L
                ProfileManager.updateProfile(it)
            }
        }
        // The sample server is plain SOCKS, which the app rightly warns about on every row.
        DataStore.securityAdvisory.set(false)
        DataStore.selectedProxy.set(ids.first())
        DataStore.selectedGroup.set(group.id)
        val today = QanatUsage.currentDate()
        for (day in 0..29) {
            QanatUsage.add(
                UsageBytes(40_000_000L + day * 1_000_000L, 200_000_000L + (day * 37 % 11) * 60_000_000L),
                today.minus(day, DateTimeUnit.DAY),
            )
        }
    }
}
