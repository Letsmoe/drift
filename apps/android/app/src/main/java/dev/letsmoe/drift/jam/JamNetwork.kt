package dev.letsmoe.drift.jam

/**
 * What a jam needs from the device's network, which the Go core cannot do on Android: the address
 * on the local network, and announcing and finding jams. Implemented per platform (NSD on Android);
 * a Bluetooth or Wi-Fi Direct transport for rooms without a shared network would be another
 * implementation of the core's transport, not of this.
 */
interface JamNetwork {
    /** The device's IPv4 address on the local network (Wi-Fi, hotspot, ethernet), or empty without one. */
    fun localAddress(): String

    /** Announces a jam until [stopAdvertising]. */
    fun advertise(instance: String, port: Int, hostName: String)

    fun stopAdvertising()

    /** Reports jams as they appear and disappear until [stopBrowsing]. */
    fun startBrowsing(listener: NearbyJamListener)

    fun stopBrowsing()
}

/** Hears the jams a [JamNetwork] finds, on any thread. */
interface NearbyJamListener {
    /** [address] is "ip:port". */
    fun found(instance: String, hostName: String, address: String)

    fun lost(instance: String)
}

/** The name a person goes by in jams; kept on the device. */
interface JamProfile {
    var name: String
}
