package fr.husi.bg.proto

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import fr.husi.Key
import fr.husi.bg.BaseService
import fr.husi.bg.UsageAlertNotifier
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.fmt.ConfigBuildResult
import fr.husi.ktx.Logs
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class ProxyInstance(profile: ProxyEntity, var service: BaseService.Interface? = null) :
    BoxInstance(profile) {

    var displayProfileName = profile.displayNameForService()

    var trafficLooper: TrafficLooper? = null

    /** Owns the traffic looper, cancelled in [close] so nothing outlives this instance. */
    private val looperScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    override suspend fun buildConfig(): ConfigBuildResult = super.buildConfig().also {
        Logs.d(it.configJson)
        if (DataStore.advancedFeature(Key.ADVANCED_DEBUG) != null) {
            Logs.d("trafficProfiles: " + it.metadata.trafficProfiles.toString())
        }
    }

    override suspend fun init() {
        super.init()
        pluginConfigs.forEach { [_, plugin] ->
            (val content) = plugin
            Logs.d(content)
        }
    }

    override suspend fun launch() {
        super.launch() // start box
        looperScope.launch {
            if (service?.data == null) return@launch
            trafficLooper = TrafficLooper(
                coreClient = GlobalContext.get().get<CoreClient>(),
                metadata = metadata,
                scope = looperScope,
                onMonthlyAlert = UsageAlertNotifier::post,
            ).also {
                it.onScreenChanged(resolveAndroidRepository().power.isInteractive)
                it.start()
            }
            registerScreenReceiver()
        }
    }

    /** Tells the traffic looper when the display turns on or off; see [TrafficLooper]. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            trafficLooper?.onScreenChanged(intent.action == Intent.ACTION_SCREEN_ON)
        }
    }
    private var screenReceiverRegistered = false

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            resolveAndroidRepository().context,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screenReceiverRegistered = true
    }

    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) return
        screenReceiverRegistered = false
        val _ = runCatching { resolveAndroidRepository().context.unregisterReceiver(screenReceiver) }
    }

    suspend fun shutdown() {
        unregisterScreenReceiver()
        try {
            // Read the core's totals while it still runs, then stop it.
            trafficLooper?.stop()
        } finally {
            trafficLooper = null
            looperScope.cancel()
            super.close()
        }
    }

    override fun close() {
        unregisterScreenReceiver()
        super.close()
        trafficLooper = null
        looperScope.cancel()
    }
}
