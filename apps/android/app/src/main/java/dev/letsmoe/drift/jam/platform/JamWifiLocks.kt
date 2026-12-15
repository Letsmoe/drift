package dev.letsmoe.drift.jam.platform

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build

private const val MULTICAST_LOCK_TAG = "drift-jam-open"
private const val WIFI_LOCK_TAG = "drift-jam-wifi"

/**
 * What keeps a jam reachable with the screen off: the multicast lock, so the phone still answers
 * mDNS queries from guests looking for it, and a Wi-Fi lock, so the radio is not put to sleep. Held
 * only from [acquire] to [release], which the jam's foreground service calls.
 */
class JamWifiLocks(context: Context) {
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val multicastLock: WifiManager.MulticastLock =
        wifiManager.createMulticastLock(MULTICAST_LOCK_TAG).apply { setReferenceCounted(false) }

    private val wifiLock: WifiManager.WifiLock =
        wifiManager.createWifiLock(wifiLockMode(), WIFI_LOCK_TAG).apply { setReferenceCounted(false) }

    fun acquire() {
        if (!multicastLock.isHeld) {
            multicastLock.acquire()
        }
        if (!wifiLock.isHeld) {
            wifiLock.acquire()
        }
    }

    fun release() {
        if (multicastLock.isHeld) {
            multicastLock.release()
        }
        if (wifiLock.isHeld) {
            wifiLock.release()
        }
    }

    // The low latency mode exists from Android 10; before it, the high performance mode keeps the radio awake.
    @Suppress("DEPRECATION")
    private fun wifiLockMode(): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        }
        return WifiManager.WIFI_MODE_FULL_HIGH_PERF
    }
}
