package dev.letsmoe.drift.playback.party

import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.PartyDirective
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.jam.isPlayingParty
import dev.letsmoe.drift.playback.QueuePlaybackDriver
import dev.letsmoe.drift.settings.SettingsStore
import dev.letsmoe.drift.sound.TrackGains
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val STEP_MS = 100L
private const val OUTPUT_REFRESH_MS = 5_000L
private const val MILLIS_PER_SECOND = 1000.0

// Previous restarts the song past this many seconds, like the ordinary player does.
private const val RESTART_THRESHOLD_SECONDS = 3.0

/**
 * Plays the jam's party speaker through the app's own player: while it is on, the host's schedule
 * drives the ExoPlayer instead of the queue (see QueuePlaybackDriver), on the host's phone and on the
 * guests', so the notification, the media session and audio focus work as they do for any song.
 *
 * The core decides what the player should do (core/jam's controller); this class asks it every
 * tenth of a second with what the player does, carries out the answer through [PartyPlayerPort], and,
 * on the host, turns the queue's changes and the user's buttons into schedules.
 */
class PartyPlayback(
    player: ExoPlayer,
    private val core: DriftCore,
    private val driver: QueuePlaybackDriver,
    private val settings: SettingsStore,
    private val output: OutputProbe,
    gains: TrackGains,
    private val scope: CoroutineScope,
) {
    private val port = PartyPlayerPort(player, core, ::findEntry, gains, scope)
    private val ticks = TickPlayer(core, ::extraDelayNow, scope)
    private val hostPlans = HostPlans(core, player, scope)

    private var runJob: Job? = null
    private var lastDirective = PartyDirective()

    /** True while the schedule, not the queue, drives the player. */
    var isActive = false
        private set

    private var isHost = false

    fun start() {
        scope.launch { core.jamState.collect(::onJamState) }
        scope.launch { settings.partyOffsetMillis.collect { pushOutput() } }
        scope.launch { core.jamState.collect { state -> playTick(state) } }
    }

    fun release() {
        runJob?.cancel()
        ticks.stop()
    }

    private fun onJamState(state: JamState) {
        isHost = state.role == JamRole.Host
        val shouldRun = state.isPlayingParty
        if (shouldRun && !isActive) {
            enter()
        }
        if (!shouldRun && isActive) {
            leave()
        }
    }

    private fun enter() {
        isActive = true
        driver.suspendForParty()
        port.attach()
        if (!isHost) {
            port.clear()
        }
        runJob = scope.launch { run() }
    }

    private fun leave() {
        isActive = false
        runJob?.cancel()
        val keepPlaying = keepPlayingEntryId()
        port.detach()
        hostPlans.reset()
        driver.resumeAfterParty(keepPlaying)
    }

    // A host's song carries on under the queue; a guest's party song is the host's, not theirs, and goes.
    private fun keepPlayingEntryId(): Long? {
        if (!isHost) {
            return null
        }
        return port.currentEntryId()
    }

    private suspend fun run() {
        var sinceOutput = OUTPUT_REFRESH_MS
        while (true) {
            if (sinceOutput >= OUTPUT_REFRESH_MS) {
                pushOutput()
                sinceOutput = 0
            }
            step()
            delay(STEP_MS)
            sinceOutput += STEP_MS
        }
    }

    private suspend fun step() {
        try {
            val observation = port.observe()
            val directive = core.jamPartyStep(observation)
            lastDirective = directive
            port.apply(directive)
            if (isHost) {
                hostPlans.conduct(directive, observation, core.jamState.value)
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // A missed step is made up for by the next one, a tenth of a second later.
        }
    }

    private suspend fun pushOutput() {
        val extra = extraDelayNow()
        try {
            core.jamPartySetOutput(output.hardwareLatencyMillis(), extra)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // The core keeps the figures it had.
        }
    }

    private fun extraDelayNow(): Double = extraDelayMillis(output.route(), settings.partyOffsetMillis.value)

    private fun playTick(state: JamState) {
        val tick = state.party.tick
        if (tick != null && state.party.enabled) {
            ticks.play(tick)
        }
    }

    private fun findEntry(entryId: Long): QueueEntry? {
        val hostEntry = core.queueState.value.entries.firstOrNull { entry -> entry.id == entryId }
        if (hostEntry != null) {
            return hostEntry
        }
        return core.jamState.value.queue?.entries?.firstOrNull { entry -> entry.id == entryId }
    }

    // Transport, from the notification, headset buttons and the app's own controls.

    /** Play was pressed: a host resumes everyone, a guest rejoins. */
    fun play() {
        if (!isHost) {
            port.unhold()
            return
        }
        hostPlans.resumeOrStart()
    }

    /** Pause was pressed: a host pauses everyone, a guest only itself. */
    fun pause() {
        if (!isHost) {
            port.hold()
            return
        }
        hostPlans.pause()
    }

    fun seekTo(positionMs: Long) {
        if (isHost) {
            hostPlans.seek(positionMs / MILLIS_PER_SECOND)
        }
    }

    fun skipToNext() {
        if (isHost) {
            driver.skipToNext()
        }
    }

    fun skipToPrevious() {
        if (!isHost) {
            return
        }
        if (lastDirective.expectedSeconds > RESTART_THRESHOLD_SECONDS) {
            hostPlans.seek(0.0)
            return
        }
        driver.skipToPrevious()
    }
}
