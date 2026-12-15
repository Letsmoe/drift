package dev.letsmoe.drift.playback.party

import androidx.media3.exoplayer.ExoPlayer
import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.PartyDirective
import dev.letsmoe.drift.core.model.PartyObservation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val MILLIS_PER_SECOND = 1000.0

/**
 * What the host's phone tells the party speaker: it follows the queue's current entry, hands a song
 * over to the next shortly before it ends, and turns the play, pause and seek buttons into schedules.
 * The guests never do any of this; they only follow.
 */
class HostPlans(
    private val core: DriftCore,
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
) {
    private var advancedSequence = 0L
    private var busy = false

    fun reset() {
        advancedSequence = 0
        busy = false
    }

    /** Looks at the queue and the schedule and, when they disagree or a song is ending, acts on it. */
    fun conduct(directive: PartyDirective, observation: PartyObservation, state: JamState) {
        if (busy) {
            return
        }
        val queueEntry = core.queueState.value.currentEntry
        var hostEntry: HostQueueEntry? = null
        if (queueEntry != null) {
            hostEntry = HostQueueEntry(queueEntry.id, queueEntry.track.videoId)
        }
        val schedule = state.party.schedule
        val move = planHostMove(
            HostPlanInput(
                queueEntry = hostEntry,
                schedule = schedule,
                expectedSeconds = directive.expectedSeconds,
                durationSeconds = durationOf(observation, schedule?.entryId),
                handoverSeconds = state.party.entryLeadMillis / MILLIS_PER_SECOND,
                advancedSequence = advancedSequence,
                playerPositionSeconds = player.currentPosition / MILLIS_PER_SECOND + state.party.entryLeadMillis / MILLIS_PER_SECOND,
                playerWasPlaying = player.isPlaying,
            ),
        )
        run(move)
    }

    // The length is only the song's while the player holds the song the schedule is about.
    private fun durationOf(observation: PartyObservation, scheduledEntryId: Long?): Double {
        if (scheduledEntryId == null || observation.entryId != scheduledEntryId) {
            return 0.0
        }
        return observation.durationSeconds
    }

    private fun run(move: HostMove) {
        when (move) {
            HostMove.Stay -> Unit
            is HostMove.PlayEntry -> launchMove { core.jamPartyPlay(move.entryId, move.videoId, move.positionSeconds) }
            is HostMove.AdvanceQueue -> launchMove { advanceQueue(move.endingSequence) }
            HostMove.PauseAll -> launchMove { core.jamPartyPause() }
        }
    }

    // The queue moves on; the next conduct sees a new current entry and schedules it. Repeat-one keeps the
    // entry, so it is scheduled from the start here, and the end of the queue stops everyone.
    private suspend fun advanceQueue(endingSequence: Long) {
        advancedSequence = endingSequence
        val before = core.queueState.value.currentEntry
        val step = core.queueAdvance()
        val entry = step.state.currentEntry
        if (!step.moved || entry == null) {
            core.jamPartyPause()
            return
        }
        if (entry.id == before?.id) {
            core.jamPartyPlay(entry.id, entry.track.videoId, 0.0)
        }
    }

    /** Play was pressed on the host: continue what is paused, or start the queue's current entry. */
    fun resumeOrStart() {
        val state = core.jamState.value
        val schedule = state.party.schedule
        val entry = core.queueState.value.currentEntry
        if (schedule != null && schedule.playing) {
            return
        }
        if (schedule != null) {
            launchMove { core.jamPartyResume() }
            return
        }
        if (entry != null) {
            val position = player.currentPosition / MILLIS_PER_SECOND
            launchMove { core.jamPartyPlay(entry.id, entry.track.videoId, position) }
        }
    }

    fun pause() {
        launchMove { core.jamPartyPause() }
    }

    fun seek(seconds: Double) {
        launchMove { core.jamPartySeek(seconds) }
    }

    private fun launchMove(move: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                move()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // The next look at the queue and the schedule tries again.
            } finally {
                busy = false
            }
        }
    }
}
