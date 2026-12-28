package fr.husi.bg.hotspot

import android.annotation.SuppressLint
import android.content.Context
import android.net.Network
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.Proxy
import java.util.concurrent.Executor

/**
 * Follows `android.net.TetheringManager` from the app itself. An app may listen to it, only not
 * control it, so this goes on working after Shizuku has stopped.
 */
@RequiresApi(Build.VERSION_CODES.R)
@SuppressLint("WrongConstant", "PrivateApi")
internal class TetheringMonitor(private val context: Context) {

    private companion object {
        const val CALLBACK = $$"android.net.TetheringManager$TetheringEventCallback"

        val exempted by lazy { HiddenApiBypass.addHiddenApiExemptions("Landroid/net/") }
    }

    val states: Flow<TetheringState> = callbackFlow {
        check(exempted) { "the tethering API could not be unlocked" }
        val manager = checkNotNull(context.getSystemService("tethering")) { "this phone has no tethering service" }
        val callbackClass = Class.forName(CALLBACK)

        val lock = Any()
        var state = TetheringState()
        // Android first reports the upstream and then what is tethered. Half of that would read as
        // "no hotspot".
        var isComplete = false
        fun update(completes: Boolean = false, change: TetheringState.() -> TetheringState) = synchronized(lock) {
            state = state.change()
            isComplete = isComplete || completes
            if (isComplete) {
                val _ = trySend(state)
            }
        }

        val callback = Proxy.newProxyInstance(callbackClass.classLoader, arrayOf(callbackClass)) { self, method, args ->
            val argument = args?.firstOrNull()
            when (method.name) {
                "onUpstreamChanged" -> update { copy(upstream = (argument as Network?)?.networkHandle) }
                "onTetheredInterfacesChanged" -> update(completes = true) {
                    copy(tetheredTypes = typesOf(argument as Collection<*>))
                }

                "hashCode" -> return@newProxyInstance System.identityHashCode(self)
                "equals" -> return@newProxyInstance self === argument
                "toString" -> return@newProxyInstance "TetheringEventCallback"
            }
            null
        }
        val _ = manager.javaClass
            .getMethod("registerTetheringEventCallback", Executor::class.java, callbackClass)
            .invoke(manager, Executor(Runnable::run), callback)
        awaitClose {
            val _ = runCatching {
                manager.javaClass
                    .getMethod("unregisterTetheringEventCallback", callbackClass)
                    .invoke(manager, callback)
            }
        }
    }.conflate()

    /** Newer tethering modules report `TetheringInterface` objects, older ones just names. */
    private fun typesOf(interfaces: Collection<*>): Set<Int> = interfaces.mapNotNullTo(HashSet()) { tethered ->
        when (tethered) {
            null -> null
            is String -> TetheringType.ofInterface(tethered)
            else -> tethered.javaClass.getMethod("getType").invoke(tethered) as Int
        }
    }
}
