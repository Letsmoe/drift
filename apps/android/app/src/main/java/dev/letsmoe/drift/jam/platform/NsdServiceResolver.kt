package dev.letsmoe.drift.jam.platform

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.annotation.RequiresApi
import dev.letsmoe.drift.jam.NearbyJamListener
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor

private const val ATTRIBUTE_HOST_NAME = "name"

/** Tells [listener] about a resolved jam: its host name from the announcement and its IPv4 address and port. */
internal fun reportResolvedJam(info: NsdServiceInfo, addresses: List<InetAddress>, listener: NearbyJamListener) {
    val address = addresses.filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress
    if (address == null || info.port == 0) {
        return
    }
    val hostName = info.attributes[ATTRIBUTE_HOST_NAME]?.toString(Charsets.UTF_8).orEmpty()
    listener.found(info.serviceName, hostName.ifEmpty { info.serviceName }, "$address:${info.port}")
}

/** Turns the services NSD found into addresses; how it does that depends on the Android version. */
internal interface ServiceResolver {
    fun resolve(info: NsdServiceInfo, listener: NearbyJamListener)

    /** The service went away. */
    fun forget(serviceName: String)

    fun forgetAll()
}

internal fun createServiceResolver(nsdManager: NsdManager, executor: Executor): ServiceResolver {
    if (Build.VERSION.SDK_INT >= ANDROID_14) {
        return callbackResolver(nsdManager, executor)
    }
    return LegacyServiceResolver(nsdManager)
}

private const val ANDROID_14 = 34

// Kept apart so that the Android 14 classes are only touched behind the version check.
@RequiresApi(ANDROID_14)
private fun callbackResolver(nsdManager: NsdManager, executor: Executor): ServiceResolver =
    CallbackServiceResolver(nsdManager, executor)

/**
 * Android 14's way to resolve a service: a callback per service that reports its address now and
 * again whenever it changes, and when the service is gone.
 */
@RequiresApi(ANDROID_14)
private class CallbackServiceResolver(
    private val nsdManager: NsdManager,
    private val executor: Executor,
) : ServiceResolver {
    private val callbacks = mutableMapOf<String, NsdManager.ServiceInfoCallback>()

    override fun resolve(info: NsdServiceInfo, listener: NearbyJamListener) {
        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit

            override fun onServiceUpdated(updated: NsdServiceInfo) {
                reportResolvedJam(updated, updated.hostAddresses, listener)
            }

            override fun onServiceLost() {
                listener.lost(info.serviceName)
            }

            override fun onServiceInfoCallbackUnregistered() = Unit
        }
        synchronized(callbacks) { callbacks[info.serviceName] = callback }
        nsdManager.registerServiceInfoCallback(info, executor, callback)
    }

    override fun forget(serviceName: String) {
        val callback = synchronized(callbacks) { callbacks.remove(serviceName) }
        if (callback != null) {
            runCatching { nsdManager.unregisterServiceInfoCallback(callback) }
        }
    }

    override fun forgetAll() {
        val names = synchronized(callbacks) { callbacks.keys.toList() }
        names.forEach(::forget)
    }
}

/** Before Android 14 a service is resolved by a lookup, and only one may run at a time. */
private class LegacyServiceResolver(private val nsdManager: NsdManager) : ServiceResolver {
    private val lock = Any()
    private val waiting = ArrayDeque<Pair<NsdServiceInfo, NearbyJamListener>>()
    private var isResolving = false

    override fun resolve(info: NsdServiceInfo, listener: NearbyJamListener) {
        synchronized(lock) { waiting.addLast(Pair(info, listener)) }
        resolveNext()
    }

    override fun forget(serviceName: String) = Unit

    override fun forgetAll() {
        synchronized(lock) { waiting.clear() }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val next = synchronized(lock) {
            if (isResolving || waiting.isEmpty()) {
                return
            }
            isResolving = true
            waiting.removeFirst()
        }
        val (info, listener) = next
        nsdManager.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(failed: NsdServiceInfo, errorCode: Int) = finished()

                override fun onServiceResolved(resolved: NsdServiceInfo) {
                    reportResolvedJam(resolved, listOfNotNull(resolved.host), listener)
                    finished()
                }
            },
        )
    }

    private fun finished() {
        synchronized(lock) { isResolving = false }
        resolveNext()
    }
}
