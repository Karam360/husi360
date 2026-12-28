package fr.husi.bg

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import fr.husi.database.DataStore
import fr.husi.ktx.Logs
import fr.husi.ktx.runOnIoDispatcher
import fr.husi.repository.resolveRepository
import fr.husi.utils.AppScanner
import fr.husi.utils.PackageCache

class AppChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Logs.d("onReceive: ${intent.action}")
        // Keep the process alive until the scan finishes, which a bare coroutine cannot do.
        val pendingResult = goAsync()
        runOnIoDispatcher {
            try {
                checkUpdate(intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun checkUpdate(intent: Intent) {
        if (!DataStore.proxyApps.get()) {
            Logs.d("per app proxy disabled")
            return
        }
        if (!DataStore.updateProxyAppsWhenInstall.get()) {
            Logs.d("adding installed apps disabled")
            return
        }
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
            Logs.d("skip app update because of EXTRA_REPLACING")
            return
        }
        val packageName = intent.dataString?.substringAfter("package:")
        if (packageName.isNullOrBlank()) {
            Logs.d("missing package name in intent")
            return
        }
        val isChinaApp = AppScanner.isChinaApp(packageName, PackageCache.packageManager)
        Logs.d("scan china app result for $packageName: $isChinaApp")
        val isAlreadyListed = packageName in DataStore.packages.get()
        if (isChinaApp != DataStore.bypassMode.get() || isAlreadyListed) return
        DataStore.packages.update { it + packageName }
        // A running VPN keeps the apps that it started with.
        if (DataStore.serviceState.connected) resolveRepository().reloadService()
    }

}
