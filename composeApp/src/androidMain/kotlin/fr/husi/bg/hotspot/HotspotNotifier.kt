package fr.husi.bg.hotspot

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import fr.husi.lib.R
import fr.husi.repository.resolveAndroidRepository
import fr.husi.resources.Res
import fr.husi.resources.hotspot_sharing

const val HOTSPOT_CHANNEL_ID = "qanat-hotspot"

/** Tells the user when the hotspot is theirs to turn off, which they can't see from its state. */
internal object HotspotNotifier {

    private const val NOTIFICATION_ID = 42

    @SuppressLint("MissingPermission")
    suspend fun post(problem: HotspotProblem) {
        val repository = resolveAndroidRepository()
        val context = repository.context
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        val openSettings = PendingIntent.getActivity(
            context,
            0,
            Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = repository.getString(problem.message)
        val notification = NotificationCompat.Builder(context, HOTSPOT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_service_active)
            .setContentTitle(repository.getString(Res.string.hotspot_sharing))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openSettings)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }
}
