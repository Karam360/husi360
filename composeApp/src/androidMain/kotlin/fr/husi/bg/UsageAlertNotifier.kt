package fr.husi.bg

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import fr.husi.database.UsageBytes
import fr.husi.ktx.formatBytes
import fr.husi.lib.R
import fr.husi.repository.resolveAndroidRepository
import fr.husi.resources.Res
import fr.husi.resources.usage_alert_text
import fr.husi.resources.usage_alert_title
import fr.husi.ui.MainActivity

const val USAGE_ALERT_CHANNEL_ID = "qanat-usage-alert"

/** Shows the once-a-month "data limit reached" notification. */
object UsageAlertNotifier {

    private const val NOTIFICATION_ID = 41

    @SuppressLint("MissingPermission")
    suspend fun post(used: UsageBytes) {
        val repo = resolveAndroidRepository()
        val context = repo.context
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, USAGE_ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_service_active)
            .setContentTitle(repo.getString(Res.string.usage_alert_title))
            .setContentText(repo.getString(Res.string.usage_alert_text, used.total.formatBytes()))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
