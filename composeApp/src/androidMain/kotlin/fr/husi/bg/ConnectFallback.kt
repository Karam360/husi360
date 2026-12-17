package fr.husi.bg

import android.annotation.SuppressLint
import android.net.NetworkCapabilities
import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.database.SagerDatabase
import fr.husi.ktx.Logs
import fr.husi.ktx.readableMessage
import fr.husi.ktx.showToast
import fr.husi.repository.resolveAndroidRepository
import fr.husi.repository.resolveRepository
import fr.husi.resources.Res
import fr.husi.resources.qanat_fallback_switched
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Qanat's connect-time fallback (for example Snap → Waze when the bundle stops passing Snap).
 *
 * Right after a connection starts, one test request goes through it. When that fails twice, the
 * next connection in the same list is selected and the service reconnects. It runs once per
 * connect, never in the background, and a connection reached by falling back is not tested again,
 * so two dead connections cannot bounce back and forth.
 *
 * A failed test only counts when the phone's own network (Wi-Fi or mobile data) has internet.
 * Otherwise, for example right after boot or with mobile data off, every connection would fail
 * the same way, and switching would only lose the user's choice.
 */
object ConnectFallback {
    private const val TEST_ATTEMPTS = 2
    private val RETRY_DELAY = 2.seconds
    private val FALLBACK_GRACE = 60.seconds

    private var fellBackAt: TimeSource.Monotonic.ValueTimeMark? = null

    suspend fun checkAfterConnect(service: BaseService.Interface, profile: ProxyEntity) {
        val previousFallback = fellBackAt
        fellBackAt = null
        if (previousFallback != null && previousFallback.elapsedNow() < FALLBACK_GRACE) {
            // This connection is itself the fallback: keep it, whatever it does.
            return
        }
        if (connectionWorks()) return
        if (!underlyingNetworkHasInternet()) {
            Logs.i("Qanat: test failed but the phone has no internet; keeping ${profile.displayName()}")
            return
        }

        val fallback = nextProfileInGroup(profile) ?: return
        if (service.data.state != ServiceState.Connected) return
        if (DataStore.selectedProxy.get() != profile.id) return // the user switched meanwhile

        Logs.w("Qanat: ${profile.displayName()} did not answer, falling back to ${fallback.displayName()}")
        fellBackAt = TimeSource.Monotonic.markNow()
        DataStore.selectedProxy.set(fallback.id)
        withContext(Dispatchers.Main) {
            showToast(
                resolveRepository().getString(
                    Res.string.qanat_fallback_switched,
                    profile.displayName(),
                    fallback.displayName(),
                ),
                long = true,
            )
        }
        service.reload()
    }

    private suspend fun connectionWorks(): Boolean {
        val coreClient = GlobalContext.get().get<CoreClient>()
        val testURL = DataStore.connectionTestURL.get()
        val timeoutMs = DataStore.connectionTestTimeout.get()
        repeat(TEST_ATTEMPTS) { attempt ->
            try {
                // An empty tag tests the default outbound, which is the selected connection.
                val _ = coreClient.urlTest("", testURL, timeoutMs)
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logs.i("Qanat: connect test ${attempt + 1} failed: ${e.readableMessage}")
            }
            delay(RETRY_DELAY)
        }
        return false
    }

    /** Android marks a network validated once its own internet check passes. */
    @SuppressLint("MissingPermission")
    private fun underlyingNetworkHasInternet(): Boolean {
        val network = DefaultNetworkMonitor.defaultNetwork ?: return false
        val capabilities = resolveAndroidRepository().connectivity.getNetworkCapabilities(network)
            ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private suspend fun nextProfileInGroup(profile: ProxyEntity): ProxyEntity? {
        val profiles = SagerDatabase.proxyDao.getByGroup(profile.groupId).first()
        if (profiles.size < 2) return null
        val index = profiles.indexOfFirst { it.id == profile.id }
        return profiles[(index + 1).mod(profiles.size)].takeIf { it.id != profile.id }
    }
}
