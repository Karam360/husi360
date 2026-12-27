package fr.husi.bg

import fr.husi.core.CoreClient
import fr.husi.database.DataStore
import fr.husi.database.ProxyEntity
import fr.husi.database.SagerDatabase
import fr.husi.fmt.buildConfig
import fr.husi.ktx.Logs
import fr.husi.ktx.readableMessage
import fr.husi.ktx.showToast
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
 * next connections in the same list are tested on the side, and the service reconnects through the
 * first one that answers. It runs once per connect, never in the background, and a connection
 * reached by falling back is not tested again, so two connections cannot bounce back and forth.
 *
 * When none of them answers, the user's choice stays: the phone itself is offline then, for
 * example right after boot or with mobile data off. Android's own "has internet" flag can't tell
 * that apart, because its check asks Google, which a bundle for a few apps blocks as well.
 */
object ConnectFallback {
    private const val TEST_ATTEMPTS = 2
    private val RETRY_DELAY = 2.seconds
    private val FALLBACK_GRACE = 60.seconds
    private const val MAX_CANDIDATES = 3

    private var fellBackAt: TimeSource.Monotonic.ValueTimeMark? = null

    suspend fun checkAfterConnect(service: BaseService.Interface, profile: ProxyEntity) {
        val previousFallback = fellBackAt
        fellBackAt = null
        if (previousFallback != null && previousFallback.elapsedNow() < FALLBACK_GRACE) {
            // This connection is itself the fallback: keep it, whatever it does.
            return
        }
        if (connectionWorks()) return
        val fallback = nextProfilesInGroup(profile).firstOrNull { answersOnItsOwn(it) }
        if (fallback == null) {
            Logs.i("Qanat: no other connection answered either; keeping ${profile.displayName()}")
            return
        }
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

    /** Tests [profile] in a throwaway core instance, next to the running connection. */
    private suspend fun answersOnItsOwn(profile: ProxyEntity): Boolean = try {
        val config = buildConfig(profile, forTest = true)
        if (config.metadata.externalIndex.any { it.chain.isNotEmpty() }) {
            Logs.i("Qanat: ${profile.displayName()} needs a plugin, so it is no fallback")
            false
        } else {
            val _ = GlobalContext.get().get<CoreClient>().standaloneUrlTest(
                config = config.configJson,
                tag = "",
                link = DataStore.connectionTestURL.get(),
                timeoutMs = DataStore.connectionTestTimeout.get(),
            )
            true
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logs.i("Qanat: ${profile.displayName()} does not answer either: ${e.readableMessage}")
        false
    }

    /** The connections after [profile] in its list, wrapping around at the end. */
    private suspend fun nextProfilesInGroup(profile: ProxyEntity): List<ProxyEntity> {
        val profiles = SagerDatabase.proxyDao.getByGroup(profile.groupId).first()
        val index = profiles.indexOfFirst { it.id == profile.id }
        return (profiles.drop(index + 1) + profiles.take(index.coerceAtLeast(0))).take(MAX_CANDIDATES)
    }
}
