package fr.husi.bg

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import fr.husi.QuickToggleActivity
import fr.husi.database.DataStore
import fr.husi.lib.R

/**
 * Home-screen widget: one tap connects or disconnects. It runs in ":bg", where the service
 * state lives, and only redraws when that state changes (no periodic updates).
 */
class QanatWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val status = BackendState.status.value
        val state = if (status.state == ServiceState.Idle) DataStore.serviceState else status.state
        appWidgetManager.updateAppWidget(appWidgetIds, render(context, state, status.profileName))
    }

    companion object {
        private const val COLOR_CONNECTED = 0xFFF5A524.toInt()
        private const val COLOR_IDLE = 0x80F5E6C8.toInt()

        /** Redraws every Qanat widget; cheap no-op when none is placed. */
        fun refresh(context: Context, state: ServiceState, profileName: String?) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, QanatWidgetProvider::class.java))
            if (ids.isEmpty()) return
            manager.updateAppWidget(ids, render(context, state, profileName))
        }

        private fun render(context: Context, state: ServiceState, profileName: String?): RemoteViews {
            val status = when {
                state == ServiceState.Connected -> context.getString(
                    R.string.qanat_widget_connected,
                    profileName.orEmpty(),
                )

                state.started -> context.getString(R.string.qanat_widget_connecting)
                else -> context.getString(R.string.qanat_widget_disconnected)
            }
            val toggleIntent = Intent(context, QuickToggleActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                toggleIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, R.layout.qanat_widget).apply {
                setTextViewText(R.id.qanat_widget_status, status)
                setInt(
                    R.id.qanat_widget_icon,
                    "setColorFilter",
                    if (state == ServiceState.Connected) COLOR_CONNECTED else COLOR_IDLE,
                )
                setOnClickPendingIntent(R.id.qanat_widget_root, pendingIntent)
            }
        }
    }
}
