package fr.husi.bg.hotspot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import fr.husi.bg.ServiceRegistry
import fr.husi.database.DataStore
import fr.husi.database.GroupManager
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyGroup
import fr.husi.database.SagerDatabase
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Emulator check only: does what a person would do in the app. Never part of the app itself. */
class HotspotE2eReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val step = intent.getStringExtra("step")
        Log.i(TAG, "step $step")
        val pending = goAsync()
        scope.launch {
            runCatching {
                when (step) {
                    "connect" -> connect(intent)
                    "reload" -> resolveAndroidRepository().reloadService()
                    "disconnect" -> resolveAndroidRepository().stopService()
                    "share" -> {
                        follow()
                        HotspotSharing.start(method(intent))
                    }
                    "unshare" -> HotspotSharing.stop(method(intent))
                    "level" -> DataStore.logLevel.set(5)
                    "killswitch" -> DataStore.killSwitch.set(intent.getStringExtra("value") == "on")
                    // What a crashed plugin does.
                    "fail" -> checkNotNull(ServiceRegistry.baseService).stopRunner(false, "the test broke it")
                }
            }.onFailure { Log.e(TAG, "step $step failed", it) }
            pending.finish()
        }
    }

    private fun method(intent: Intent) = SharingMethod.valueOf(intent.getStringExtra("method") ?: "Hotspot")

    private suspend fun connect(intent: Intent) {
        val group = SagerDatabase.groupDao.ungroupedId() ?: GroupManager.createGroup(ProxyGroup(ungrouped = true)).id
        val profile = ProfileManager.createProfile(
            group,
            SOCKSBean().apply {
                serverAddress = intent.getStringExtra("server") ?: "10.0.2.2"
                serverPort = 1080
                name = "runner"
            },
        )
        DataStore.selectedProxy.set(profile.id)
        // Only Shizuku's app uses the VPN: the setting that breaks Shizzi with other VPN apps.
        DataStore.bypassLan.set(false)
        DataStore.proxyApps.set(true)
        DataStore.bypassMode.set(false)
        DataStore.packages.set(setOf("moe.shizuku.privileged.api"))
        resolveAndroidRepository().startService()
    }

    private fun follow() {
        if (following) return
        following = true
        scope.launch { HotspotSharing.status.collect { Log.i(TAG, "status $it") } }
    }

    private companion object {
        const val TAG = "QanatE2e"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var following = false
    }
}
