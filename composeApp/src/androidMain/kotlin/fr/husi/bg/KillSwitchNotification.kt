package fr.husi.bg

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import androidx.core.app.NotificationCompat
import fr.husi.Action
import fr.husi.ktx.Logs
import fr.husi.lib.R
import fr.husi.repository.resolveAndroidRepository
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.qanat_blocked
import fr.husi.resources.qanat_blocked_text
import fr.husi.resources.qanat_reconnect
import fr.husi.resources.qanat_unblock

const val KILL_SWITCH_CHANNEL_ID = "qanat-kill-switch"

/** Says why nothing gets online any more, and offers both ways out. */
class KillSwitchNotification(service: BaseService.Interface) : ServiceNotifier {

    private val service = service as Service

    suspend fun show(reason: String) {
        val repository = resolveRepository()
        val text = listOf(repository.getString(Res.string.qanat_blocked_text), reason)
            .filter(String::isNotBlank)
            .joinToString("\n")
        val notification = NotificationCompat.Builder(service, KILL_SWITCH_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_service_active)
            .setContentTitle(repository.getString(Res.string.qanat_blocked))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(resolveAndroidRepository().configureIntent(service))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .addAction(0, repository.getString(Res.string.qanat_reconnect), broadcast(Action.RELOAD))
            .addAction(0, repository.getString(Res.string.qanat_unblock), broadcast(Action.CLOSE))
            .build()
        try {
            service.startForeground(ServiceNotification.NOTIFICATION_ID, notification)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException. The block itself does not depend on it.
            Logs.w("show that the internet is blocked", e)
        }
    }

    private fun broadcast(action: String): PendingIntent = PendingIntent.getBroadcast(
        service,
        0,
        Intent(action).setPackage(service.packageName),
        PendingIntent.FLAG_IMMUTABLE,
    )

    override fun destroy() = service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
}
