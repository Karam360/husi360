package fr.husi.bg.hotspot

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import fr.husi.BuildConfig
import fr.husi.repository.resolveAndroidRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

internal class HotspotException(val problem: HotspotProblem, message: String?) : Exception(message)

internal val SharingMethod.notStarted: HotspotProblem
    get() = when (this) {
        SharingMethod.Hotspot -> HotspotProblem.HotspotNotStarted
        SharingMethod.Usb -> HotspotProblem.UsbNotStarted
    }

internal val SharingMethod.turnedOff: HotspotProblem
    get() = when (this) {
        SharingMethod.Hotspot -> HotspotProblem.HotspotTurnedOff
        SharingMethod.Usb -> HotspotProblem.UsbTurnedOff
    }

internal class OpenedNetwork(val tunName: String, val tun: ParcelFileDescriptor)

/** Starts [HotspotHelper] through Shizuku and calls it. One client uses one helper process. */
@RequiresApi(Build.VERSION_CODES.R)
internal class HotspotHelperClient {

    private companion object {
        /** The first version whose helpers get a Context. */
        const val MIN_SHIZUKU_VERSION = 13
        val SHIZUKU_TIMEOUT = 5.seconds
        val HELPER_TIMEOUT = 20.seconds
    }

    private val context = resolveAndroidRepository().context

    private val arguments = Shizuku.UserServiceArgs(
        ComponentName(context.packageName, HotspotHelper::class.java.name),
    )
        .daemon(false)
        // Shizuku tells helpers apart by this, and an old client must not end a new one's helper.
        .tag("hotspot-${UUID.randomUUID()}")
        .processNameSuffix("hotspot")
        .version(BuildConfig.VERSION_CODE)

    private val helper = CompletableDeferred<IBinder>()

    /** Completes when the helper process has ended, which it does together with Shizuku. */
    val gone = CompletableDeferred<Unit>()

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            helper.complete(binder)
        }

        override fun onServiceDisconnected(name: ComponentName) {
            gone.complete(Unit)
        }
    }

    suspend fun connect() {
        awaitShizuku()
        withContext(Dispatchers.Main) { Shizuku.bindUserService(arguments, connection) }
        withTimeoutOrNull(HELPER_TIMEOUT) { helper.await() }
            ?: throw HotspotException(HotspotProblem.ShizukuNotReady, "Shizuku did not start the helper")
    }

    /** Shizuku only talks to the app's main process by itself; this process has to ask that one. */
    private suspend fun awaitShizuku() {
        if (!Shizuku.pingBinder()) {
            val received = CompletableDeferred<Unit>()
            val listener = Shizuku.OnBinderReceivedListener { received.complete(Unit) }
            Shizuku.addBinderReceivedListener(listener)
            try {
                withContext(Dispatchers.IO) { ShizukuProvider.requestBinderForNonProviderProcess(context) }
                withTimeoutOrNull(SHIZUKU_TIMEOUT) { received.await() }
                    ?: throw HotspotException(HotspotProblem.ShizukuNotReady, "Shizuku is not running")
            } finally {
                Shizuku.removeBinderReceivedListener(listener)
            }
        }
        if (Shizuku.isPreV11() || Shizuku.getVersion() < MIN_SHIZUKU_VERSION) {
            throw HotspotException(HotspotProblem.ShizukuTooOld, null)
        }
    }

    /** Makes the network to share. It exists for as long as [owner]'s process does. */
    suspend fun open(owner: Binder): OpenedNetwork = call(
        code = HotspotProtocol.OPEN,
        failure = HotspotProblem.Unknown,
        writeArguments = { writeStrongBinder(owner) },
        readResult = {
            OpenedNetwork(
                tunName = checkNotNull(readString()),
                tun = ParcelFileDescriptor.CREATOR.createFromParcel(this),
            )
        },
    )

    /** Turns [method] on, after turning off [typesToStop]. */
    suspend fun start(owner: Binder, method: SharingMethod, typesToStop: Set<Int>): Unit = call(
        code = HotspotProtocol.START,
        failure = method.notStarted,
        writeArguments = {
            writeStrongBinder(owner)
            writeInt(method.type)
            writeIntArray(typesToStop.toIntArray())
        },
        readResult = {},
    )

    suspend fun stop(type: Int): Unit = call(
        code = HotspotProtocol.STOP,
        failure = HotspotProblem.HotspotLeftOn,
        writeArguments = { writeInt(type) },
        readResult = {},
    )

    /** Turns all tethering off and then removes the network. */
    suspend fun close(runningTypes: Set<Int>): Unit = call(
        code = HotspotProtocol.CLOSE,
        failure = HotspotProblem.HotspotLeftOn,
        writeArguments = { writeIntArray(runningTypes.toIntArray()) },
        readResult = {},
    )

    fun disconnect() {
        val _ = runCatching { Shizuku.unbindUserService(arguments, connection, true) }
    }

    private suspend fun <T> call(
        code: Int,
        failure: HotspotProblem,
        writeArguments: Parcel.() -> Unit,
        readResult: Parcel.() -> T,
    ): T {
        val binder = helper.await()
        // Not cancellable halfway: the answer may carry a file descriptor that has to be closed.
        return withContext(NonCancellable + Dispatchers.IO) {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(HotspotProtocol.DESCRIPTOR)
                data.writeArguments()
                val _ = binder.transact(code, data, reply, 0)
                when (reply.readInt()) {
                    HotspotProtocol.RESULT_OK -> reply.readResult()
                    HotspotProtocol.RESULT_NOT_SUPPORTED ->
                        throw HotspotException(HotspotProblem.NotSupported, reply.readString())

                    else -> throw HotspotException(failure, reply.readString())
                }
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    }
}
