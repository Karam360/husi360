package fr.husi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import fr.husi.database.DataStore
import fr.husi.ktx.runOnDefaultDispatcher
import fr.husi.ktx.showToast
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.launcher_icon_restored

class SecretCodeReceiver : BroadcastReceiver() {

    private companion object {
        val SECRET_CODE_ACTIONS = setOf(
            "android.provider.Telephony.SECRET_CODE",
            "android.telephony.action.SECRET_CODE",
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        // Qanat: check the action too, not only the code, so an explicit broadcast with any
        // action can't bring the hidden icon back.
        if (intent.action !in SECRET_CODE_ACTIONS) return
        if (intent.data?.host != LauncherIcon.SECRET_CODE) return
        if (!LauncherIcon.hidden) return

        val pendingResult = goAsync()
        runOnDefaultDispatcher {
            try {
                LauncherIcon.hidden = false
                DataStore.hideLauncherIcon.set(false)
                showToast(resolveRepository().getString(Res.string.launcher_icon_restored), true)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
