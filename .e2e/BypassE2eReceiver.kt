package fr.husi.bg

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import fr.husi.database.DataStore
import fr.husi.database.GroupManager
import fr.husi.database.ProfileManager
import fr.husi.database.ProxyGroup
import fr.husi.database.RuleEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.SingBoxOptions
import fr.husi.fmt.socks.SOCKSBean
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Emulator check only: does what a person would do in the app. Never part of the app itself. */
class BypassE2eReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val step = intent.getStringExtra("step")
        val pending = goAsync()
        scope.launch {
            runCatching {
                when (step) {
                    "server" -> server()
                    "apps" -> apps(intent)
                    "lan" -> DataStore.bypassLan.set(intent.getStringExtra("value") == "outside")
                    "strategy" -> DataStore.networkStrategy.set(intent.getStringExtra("value").orEmpty())
                    "autoadd" -> DataStore.updateProxyAppsWhenInstall.set(intent.getStringExtra("value") == "on")
                    "killswitch" -> DataStore.killSwitch.set(intent.getStringExtra("value") == "on")
                    "rule" -> rule(intent)
                    "norules" -> SagerDatabase.rulesDao.deleteRules(ProfileManager.getRules().first().filter { it.name == "e2e" })
                    "clip" -> context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("e2e", intent.getStringExtra("value").orEmpty()))
                    "connect" -> resolveAndroidRepository().startService()
                    "reload" -> resolveAndroidRepository().reloadService()
                    "disconnect" -> resolveAndroidRepository().stopService()
                    // What a crashed plugin does.
                    "fail" -> checkNotNull(ServiceRegistry.baseService).stopRunner(false, "the test broke it")
                }
                Log.i(
                    TAG,
                    "after $step: on=${DataStore.proxyApps.get()} skip=${DataStore.bypassMode.get()} " +
                            "apps=${DataStore.packages.get().sorted()}",
                )
            }.onFailure { Log.e(TAG, "step $step failed", it) }
            pending.finish()
        }
    }

    private suspend fun server() {
        val group = SagerDatabase.groupDao.ungroupedId() ?: GroupManager.createGroup(ProxyGroup(ungrouped = true)).id
        val profile = ProfileManager.createProfile(
            group,
            SOCKSBean().apply {
                serverAddress = "10.0.2.2"
                serverPort = 1080
                name = "runner"
            },
        )
        DataStore.securityAdvisory.set(false)
        DataStore.selectedProxy.set(profile.id)
    }

    /** mode: off, only (these use Qanat) or skip (all but these use Qanat). */
    private suspend fun apps(intent: Intent) {
        val mode = intent.getStringExtra("mode")
        DataStore.packages.set(intent.getStringExtra("apps").orEmpty().split(",").filter { it.isNotEmpty() }.toSet())
        DataStore.bypassMode.set(mode != "only")
        DataStore.proxyApps.set(mode != "off")
    }

    private suspend fun rule(intent: Intent) {
        ProfileManager.createRule(
            RuleEntity(
                enabled = true,
                name = "e2e",
                action = intent.getStringExtra("action") ?: SingBoxOptions.ACTION_ROUTE,
                packages = intent.getStringExtra("app")?.let { setOf(it) }.orEmpty(),
                domains = intent.getStringExtra("domain").orEmpty(),
                outbound = if (intent.getStringExtra("to") == "direct") {
                    RuleEntity.OUTBOUND_DIRECT
                } else {
                    RuleEntity.OUTBOUND_PROXY
                },
            ),
        )
    }

    private companion object {
        const val TAG = "QanatE2e"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
