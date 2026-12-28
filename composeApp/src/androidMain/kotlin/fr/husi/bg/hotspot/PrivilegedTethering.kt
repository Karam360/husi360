/*
 * Adapted from Shizzi (https://github.com/carlelieser/shizzi).
 *
 * MIT License
 *
 * Copyright (c) 2026 Carlos Santos
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package fr.husi.bg.hotspot

import android.annotation.SuppressLint
import android.content.Context
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.annotation.RequiresApi
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private const val SHELL_PACKAGE = "com.android.shell"

/** Privileged calls are checked against the calling package, which has to match the shell's uid. */
@SuppressLint("DiscouragedPrivateApi", "PrivateApi", "SoonBlockedPrivateApi")
internal fun Context.asShell(): Context {
    val shell = createPackageContext(SHELL_PACKAGE, 0)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val field = shell.javaClass.getDeclaredField("mAttributionSource").apply { isAccessible = true }
        val source = checkNotNull(field.get(shell)) { "the shell context has no attribution source" }
        val attributed = source.javaClass
            .getMethod("withPackageName", String::class.java)
            .invoke(source, SHELL_PACKAGE)
        field.set(shell, attributed)
    } else {
        shell.javaClass.getDeclaredField("mOpPackageName")
            .apply { isAccessible = true }
            .set(shell, SHELL_PACKAGE)
    }
    return shell
}

/** Runs [block] and rethrows what the called method threw instead of reflection's wrapper. */
internal inline fun <T> unwrapReflection(block: () -> T): T = try {
    block()
} catch (e: InvocationTargetException) {
    throw e.targetException
}

internal class TestTun(val name: String, val descriptor: ParcelFileDescriptor)

/** `android.net.TestNetworkManager`, which makes a TUN device and registers it as a network. */
@RequiresApi(Build.VERSION_CODES.R)
@SuppressLint("WrongConstant", "PrivateApi", "SoonBlockedPrivateApi")
internal class TestNetworks(context: Context) {

    private val manager: Any = checkNotNull(context.getSystemService("test_network")) {
        "this phone has no test network service"
    }

    fun createTun(addresses: List<LinkAddress>): TestTun = unwrapReflection {
        val type = manager.javaClass
        val tun = try {
            type.getMethod("createTunInterface", Collection::class.java).invoke(manager, addresses)
        } catch (_: NoSuchMethodException) {
            type.getMethod("createTunInterface", Array<LinkAddress>::class.java)
                .invoke(manager, addresses.toTypedArray())
        }
        checkNotNull(tun) { "Android created no TUN device" }
        TestTun(
            name = tun.javaClass.getMethod("getInterfaceName").invoke(tun) as String,
            descriptor = tun.javaClass.getMethod("getFileDescriptor").invoke(tun) as ParcelFileDescriptor,
        )
    }

    /** Registers the TUN device as a network that lives until [owner] dies. */
    fun register(tunName: String, dnsServers: List<InetAddress>, owner: IBinder): Unit = unwrapReflection {
        val properties = LinkProperties().apply { interfaceName = tunName }
        val addDnsServer = LinkProperties::class.java.getMethod("addDnsServer", InetAddress::class.java)
        dnsServers.forEach { addDnsServer.invoke(properties, it) }
        val _ = manager.javaClass
            .getMethod(
                "setupTestNetwork",
                LinkProperties::class.java,
                Boolean::class.javaPrimitiveType,
                IBinder::class.java,
            )
            .invoke(manager, properties, true, owner)
    }

    fun unregister(network: Network): Unit = unwrapReflection {
        val _ = manager.javaClass.getMethod("teardownTestNetwork", Network::class.java).invoke(manager, network)
    }

    companion object {
        /** `NetworkCapabilities.TRANSPORT_TEST`. */
        const val TRANSPORT_TEST = 7

        fun linkAddress(address: InetAddress, prefixLength: Int): LinkAddress = unwrapReflection {
            LinkAddress::class.java
                .getDeclaredConstructor(InetAddress::class.java, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
                .newInstance(address, prefixLength)
        }
    }
}

/** The privileged half of `android.net.TetheringManager`. */
@RequiresApi(Build.VERSION_CODES.R)
@SuppressLint("WrongConstant", "PrivateApi")
internal class PrivilegedTethering(private val context: Context) {

    private companion object {
        const val MANAGER = "android.net.TetheringManager"
        const val REQUEST = $$"$$MANAGER$TetheringRequest"
        const val START_CALLBACK = $$"$$MANAGER$StartTetheringCallback"
        const val START_TIMEOUT_SECONDS = 15L
        const val BAND_2GHZ = 1
    }

    private val managerClass = Class.forName(MANAGER)

    private val manager: Any = checkNotNull(context.getSystemService("tethering")) {
        "this phone has no tethering service"
    }

    private val preferTestNetworks by lazy {
        managerClass.getMethod("setPreferTestNetworks", Boolean::class.javaPrimitiveType)
    }

    /** False when this phone's tethering cannot be pointed at a network of our own. */
    fun canUseTestNetworks(): Boolean = runCatching { preferTestNetworks }.isSuccess

    fun setPreferTestNetworks(prefer: Boolean): Unit = unwrapReflection {
        val _ = preferTestNetworks.invoke(manager, prefer)
    }

    fun stop(type: Int): Unit = unwrapReflection {
        val _ = managerClass.getMethod("stopTethering", Int::class.javaPrimitiveType).invoke(manager, type)
    }

    /** Turns on the user's own hotspot, trying the ways different phones accept one after another. */
    fun startHotspot() {
        val attempts = listOf(
            "hotspot" to { start(isExemptFromEntitlement = true, configuration = null) },
            // Some builds refuse a request that asks to skip the carrier's check.
            "with carrier check" to { start(isExemptFromEntitlement = false, configuration = null) },
            "with 2.4 GHz" to {
                start(isExemptFromEntitlement = true, configuration = savedConfigurationWith2GHz())
            },
            "wifi service" to ::startThroughWifiService,
        )
        val failures = attempts.map { [name, attempt] ->
            val failure = runCatching(attempt).exceptionOrNull() ?: return
            "$name: ${failure.message ?: failure}"
        }
        error(failures.joinToString("; "))
    }

    private fun start(isExemptFromEntitlement: Boolean, configuration: Any?): Unit = unwrapReflection {
        val started = CompletableFuture<Unit>()
        val callbackClass = Class.forName(START_CALLBACK)
        val callback = Proxy.newProxyInstance(callbackClass.classLoader, arrayOf(callbackClass)) { self, method, args ->
            when (method.name) {
                "onTetheringStarted" -> started.complete(Unit)
                "onTetheringFailed" -> started.completeExceptionally(
                    IllegalStateException("Android refused with tethering error ${args?.firstOrNull()}"),
                )

                "hashCode" -> return@newProxyInstance System.identityHashCode(self)
                "equals" -> return@newProxyInstance self === args?.firstOrNull()
                "toString" -> return@newProxyInstance "StartTetheringCallback"
            }
            null
        }
        val _ = managerClass
            .getMethod("startTethering", Class.forName(REQUEST), Executor::class.java, callbackClass)
            .invoke(manager, request(isExemptFromEntitlement, configuration), Executor(Runnable::run), callback)
        awaitStart(started)
    }

    private fun awaitStart(started: CompletableFuture<Unit>) {
        try {
            started.get(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (_: TimeoutException) {
            error("Android did not answer within $START_TIMEOUT_SECONDS seconds")
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private fun request(isExemptFromEntitlement: Boolean, configuration: Any?): Any {
        val builderClass = Class.forName($$"$$REQUEST$Builder")
        val builder = builderClass.getConstructor(Int::class.javaPrimitiveType).newInstance(TetheringType.WIFI)
        if (isExemptFromEntitlement) {
            builderClass.getMethod("setExemptFromEntitlementCheck", Boolean::class.javaPrimitiveType)
                .invoke(builder, true)
        }
        if (configuration != null) {
            builderClass.getMethod("setSoftApConfiguration", configuration.javaClass)
                .invoke(builder, configuration)
        }
        return checkNotNull(builderClass.getMethod("build").invoke(builder))
    }

    /** The saved hotspot, allowed on 2.4 GHz too, for phones that refuse a 5 GHz-only hotspot. */
    private fun savedConfigurationWith2GHz(): Any {
        val wifi = checkNotNull(context.getSystemService(Context.WIFI_SERVICE))
        val saved = checkNotNull(wifi.javaClass.getMethod("getSoftApConfiguration").invoke(wifi))
        val band = saved.javaClass.getMethod("getBand").invoke(saved) as Int
        check(band and BAND_2GHZ == 0) { "the saved hotspot already allows 2.4 GHz" }
        val builderClass = Class.forName($$"android.net.wifi.SoftApConfiguration$Builder")
        val builder = builderClass.getConstructor(saved.javaClass).newInstance(saved)
        builderClass.getMethod("setBand", Int::class.javaPrimitiveType).invoke(builder, band or BAND_2GHZ)
        return checkNotNull(builderClass.getMethod("build").invoke(builder))
    }

    private fun startThroughWifiService(): Unit = unwrapReflection {
        val wifi = checkNotNull(context.getSystemService(Context.WIFI_SERVICE))
        val configurationClass = Class.forName("android.net.wifi.SoftApConfiguration")
        val accepted = wifi.javaClass.getMethod("startTetheredHotspot", configurationClass)
            .invoke(wifi, null) as Boolean
        check(accepted) { "refused" }
    }
}
