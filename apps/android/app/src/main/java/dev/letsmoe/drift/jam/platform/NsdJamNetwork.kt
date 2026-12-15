package dev.letsmoe.drift.jam.platform

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import dev.letsmoe.drift.jam.JamNetwork
import dev.letsmoe.drift.jam.NearbyJamListener
import dev.letsmoe.drift.jam.isLocalNetworkInterface
import dev.letsmoe.drift.jam.pickLocalAddress
import java.net.Inet4Address
import java.net.NetworkInterface

private const val TAG = "DriftJam"
private const val SERVICE_TYPE = "_driftjam._tcp"
private const val ATTRIBUTE_HOST_NAME = "name"
private const val MULTICAST_LOCK_TAG = "drift-jam"

/**
 * Finds and announces jams with Android's NsdManager (DNS-SD over mDNS), the way the Go core's
 * discovery does on desktop. Android only delivers multicast packets to apps that hold a multicast
 * lock, so one is held while a jam is announced or searched for. A found jam is resolved to an
 * address: with a callback per service since Android 14, one lookup at a time before.
 */
class NsdJamNetwork(context: Context) : JamNetwork {
    private val applicationContext = context.applicationContext
    private val nsdManager = applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val lock = Any()

    private val multicastLock: WifiManager.MulticastLock =
        wifiManager.createMulticastLock(MULTICAST_LOCK_TAG).apply { setReferenceCounted(false) }

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var registeredName = ""
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolver = createServiceResolver(nsdManager, ContextCompat.getMainExecutor(applicationContext))

    override fun localAddress(): String {
        val candidates = mutableListOf<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
        for (networkInterface in interfaces) {
            if (networkInterface.isUp && isLocalNetworkInterface(networkInterface.name)) {
                candidates.addAll(ipv4AddressesOf(networkInterface))
            }
        }
        val picked = pickLocalAddress(candidates)
        if (picked == null) {
            return ""
        }
        return picked
    }

    private fun ipv4AddressesOf(networkInterface: NetworkInterface): List<String> =
        networkInterface.inetAddresses.toList()
            .filterIsInstance<Inet4Address>()
            .mapNotNull { address -> address.hostAddress }

    override fun advertise(instance: String, port: Int, hostName: String) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = instance
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute(ATTRIBUTE_HOST_NAME, hostName)
        }
        val listener = AdvertisingListener()
        synchronized(lock) {
            registeredName = instance
            registrationListener = listener
        }
        multicastLock.acquire()
        nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    override fun stopAdvertising() {
        val listener: NsdManager.RegistrationListener?
        synchronized(lock) {
            listener = registrationListener
            registrationListener = null
            registeredName = ""
        }
        if (listener != null) {
            runCatching { nsdManager.unregisterService(listener) }
        }
        releaseMulticastLockWhenIdle()
    }

    override fun startBrowsing(listener: NearbyJamListener) {
        stopBrowsing()
        val discovery = BrowsingListener(listener)
        synchronized(lock) { discoveryListener = discovery }
        multicastLock.acquire()
        nsdManager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discovery)
    }

    override fun stopBrowsing() {
        val discovery: NsdManager.DiscoveryListener?
        synchronized(lock) {
            discovery = discoveryListener
            discoveryListener = null
        }
        resolver.forgetAll()
        if (discovery != null) {
            runCatching { nsdManager.stopServiceDiscovery(discovery) }
        }
        releaseMulticastLockWhenIdle()
    }

    private fun releaseMulticastLockWhenIdle() {
        val idle = synchronized(lock) { registrationListener == null && discoveryListener == null }
        if (idle && multicastLock.isHeld) {
            multicastLock.release()
        }
    }

    private fun isOwnService(serviceName: String): Boolean =
        synchronized(lock) { serviceName == registeredName }

    private inner class AdvertisingListener : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) {
            // NSD renames a service when its name is taken; remember the name it ended up with.
            synchronized(lock) { registeredName = info.serviceName }
        }

        override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {
            Log.w(TAG, "jam not announced: error $errorCode")
        }

        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit

        override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
    }

    private inner class BrowsingListener(private val listener: NearbyJamListener) : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            if (isOwnService(info.serviceName)) {
                return
            }
            resolver.resolve(info, listener)
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            resolver.forget(info.serviceName)
            listener.lost(info.serviceName)
        }

        override fun onDiscoveryStarted(serviceType: String) = Unit

        override fun onDiscoveryStopped(serviceType: String) = Unit

        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            Log.w(TAG, "jam search failed: error $errorCode")
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
    }
}
