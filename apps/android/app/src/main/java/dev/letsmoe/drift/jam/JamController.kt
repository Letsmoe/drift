package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.Track
import dev.letsmoe.drift.settings.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val HEARTBEAT_MS = 5_000L

/**
 * Starts, joins and leaves jams, and keeps what the jam screens need between visits: the user's
 * name, the songs they added in this jam and an invite from a scanned QR code. The core owns the
 * jam itself; its state arrives through [state].
 */
class JamController(
    private val core: DriftCore,
    network: JamNetwork,
    private val profile: JamProfile,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    val state: StateFlow<JamState> = core.jamState

    /** How much earlier (positive) or later (negative) this phone plays in a party speaker, in milliseconds. */
    val partyOffsetMillis: StateFlow<Int> = settings.partyOffsetMillis

    private val mutableName = MutableStateFlow(profile.name)
    val name: StateFlow<String> = mutableName.asStateFlow()

    private val mutableInvite = MutableStateFlow<String?>(null)

    /** A join code that arrived as a link (a scanned QR code); the jam screen takes it and joins. */
    val pendingInvite: StateFlow<String?> = mutableInvite.asStateFlow()

    private val mutableAdded = MutableStateFlow<Set<String>>(emptySet())

    /** Video IDs the user added in this jam, so search can show them as added. */
    val addedVideoIds: StateFlow<Set<String>> = mutableAdded.asStateFlow()

    private val mutableErrors = MutableSharedFlow<String>(extraBufferCapacity = ERROR_BUFFER)

    /** Messages to show the user, e.g. a code that did not work. */
    val errors: SharedFlow<String> = mutableErrors.asSharedFlow()

    init {
        core.useJamNetwork(network)
    }

    fun setName(newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) {
            return
        }
        profile.name = cleaned
        mutableName.value = cleaned
    }

    fun host() {
        launchReporting {
            mutableAdded.value = emptySet()
            core.jamHost(mutableName.value)
        }
    }

    fun join(code: String) {
        launchReporting {
            mutableAdded.value = emptySet()
            core.jamJoin(code, mutableName.value)
        }
    }

    fun joinNearby(nearbyId: String) {
        launchReporting {
            mutableAdded.value = emptySet()
            core.jamJoinNearby(nearbyId, mutableName.value)
        }
    }

    fun leave() {
        launchReporting {
            core.jamLeave()
            mutableAdded.value = emptySet()
        }
    }

    fun approve(requestId: String) {
        launchReporting { core.jamApprove(requestId) }
    }

    fun decline(requestId: String) {
        launchReporting { core.jamDecline(requestId) }
    }

    /** Queues [track] in the jam; without a connection it waits and is sent once the host is back. */
    fun add(track: Track) {
        mutableAdded.update { added -> added + track.videoId }
        launchReporting { core.jamAdd(listOf(track)) }
    }

    /** Turns the party speaker on or off for everyone in the jam; host only. */
    fun setParty(enabled: Boolean) {
        launchReporting { core.jamSetParty(enabled) }
    }

    /** Starts a tick test on every phone, so they can be lined up by ear. */
    fun requestTick() {
        launchReporting { core.jamRequestTick() }
    }

    /** Sets this phone's own offset in the party speaker; kept on the device. */
    fun setPartyOffset(millis: Int) {
        settings.setPartyOffsetMillis(millis)
    }

    fun startBrowsing() {
        launchReporting { core.jamStartBrowsing() }
    }

    fun stopBrowsing() {
        scope.launch { core.jamStopBrowsing() }
    }

    /** Remembers the code of a `drift-jam://` link until the jam screen takes it. */
    fun offerInvite(link: String) {
        val code = inviteCodeOf(link)
        if (code != null) {
            mutableInvite.value = code
        }
    }

    fun takeInvite(): String? {
        val code = mutableInvite.value
        mutableInvite.value = null
        return code
    }

    /**
     * Tells the guests what the host plays: at every change of song or play state, and every few
     * seconds while the jam is hosted, so late joiners and drifting phones catch up.
     */
    fun reportPlaybackOf(currentEntry: StateFlow<QueueEntry?>, isPlaying: StateFlow<Boolean>, positionMs: StateFlow<Long>) {
        scope.launch {
            while (true) {
                delay(HEARTBEAT_MS)
                reportNow(currentEntry, isPlaying, positionMs)
            }
        }
        scope.launch {
            currentEntry.collect { reportNow(currentEntry, isPlaying, positionMs) }
        }
        scope.launch {
            isPlaying.collect { reportNow(currentEntry, isPlaying, positionMs) }
        }
    }

    private suspend fun reportNow(
        currentEntry: StateFlow<QueueEntry?>,
        isPlaying: StateFlow<Boolean>,
        positionMs: StateFlow<Long>,
    ) {
        val entry = currentEntry.value
        if (!state.value.isHosting || entry == null) {
            return
        }
        try {
            core.jamReportPlayback(entry.id, !isPlaying.value, positionMs.value / MILLIS_PER_SECOND)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // A missed report is replaced by the next heartbeat.
        }
    }

    private fun launchReporting(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                mutableErrors.tryEmit(error.message ?: error.javaClass.simpleName)
            }
        }
    }
}

private const val ERROR_BUFFER = 4
private const val MILLIS_PER_SECOND = 1000.0
