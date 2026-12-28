package fr.husi.bg.hotspot

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val MESSAGE_START = 1
private const val MESSAGE_STOP = 2
private const val MESSAGE_FOLLOW = 3
private const val MESSAGE_STATUS = 4

private const val KEY_PHASE = "phase"
private const val KEY_PROBLEM = "problem"
private const val KEY_DETAIL = "detail"

/** Gives the UI process a hold on [HotspotSharing], which lives in the service process. */
class HotspotSharingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var followJob: Job? = null

    private val messenger = Messenger(
        Handler(Looper.getMainLooper()) { message ->
            when (message.what) {
                MESSAGE_START -> HotspotSharing.start()
                MESSAGE_STOP -> HotspotSharing.stop()
                MESSAGE_FOLLOW -> follow(message.replyTo)
                else -> return@Handler false
            }
            true
        },
    )

    override fun onBind(intent: Intent): IBinder = messenger.binder

    private fun follow(ui: Messenger) {
        followJob?.cancel()
        followJob = scope.launch {
            HotspotSharing.status.collect { status ->
                try {
                    ui.send(Message.obtain(null, MESSAGE_STATUS).apply { data = status.toBundle() })
                } catch (_: RemoteException) {
                    // The UI is gone.
                    followJob?.cancel()
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** The UI's end of [HotspotSharingService], for as long as a screen shows it. */
class HotspotSharingConnection(private val context: Context) : ServiceConnection {

    val status: StateFlow<HotspotStatus?>
        field = MutableStateFlow<HotspotStatus?>(null)

    private var service: Messenger? = null

    private val replies = Messenger(
        Handler(Looper.getMainLooper()) { message ->
            if (message.what != MESSAGE_STATUS) return@Handler false
            status.value = message.data.toHotspotStatus()
            true
        },
    )

    fun connect() {
        val _ = context.bindService(
            Intent(context, HotspotSharingService::class.java),
            this,
            Context.BIND_AUTO_CREATE,
        )
    }

    fun disconnect() {
        context.unbindService(this)
        service = null
        status.value = null
    }

    fun setSharing(enabled: Boolean) = send(if (enabled) MESSAGE_START else MESSAGE_STOP)

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        service = Messenger(binder)
        send(MESSAGE_FOLLOW)
    }

    /** The service process died, which turned the hotspot off. */
    override fun onServiceDisconnected(name: ComponentName) {
        service = null
        status.value = null
    }

    private fun send(what: Int) {
        try {
            service?.send(Message.obtain(null, what).apply { replyTo = replies })
        } catch (_: RemoteException) {
            // onServiceDisconnected follows.
        }
    }
}

private fun HotspotStatus.toBundle() = Bundle().apply {
    putString(KEY_PHASE, phase.name)
    putString(KEY_PROBLEM, problem?.name)
    putString(KEY_DETAIL, detail)
}

private fun Bundle.toHotspotStatus() = HotspotStatus(
    phase = HotspotPhase.valueOf(checkNotNull(getString(KEY_PHASE))),
    problem = getString(KEY_PROBLEM)?.let(HotspotProblem::valueOf),
    detail = getString(KEY_DETAIL),
)
