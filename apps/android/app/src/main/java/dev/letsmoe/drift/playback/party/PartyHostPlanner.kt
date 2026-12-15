package dev.letsmoe.drift.playback.party

import dev.letsmoe.drift.core.model.JamPartySchedule

/** What the host's phone does next to keep the party speaker following its queue. */
sealed interface HostMove {
    /** Nothing to do. */
    data object Stay : HostMove

    /** Schedule an entry from a position on every phone. */
    data class PlayEntry(val entryId: Long, val videoId: String, val positionSeconds: Double) : HostMove

    /** The song is about to end: the queue moves on, and the next song is scheduled to follow. */
    data class AdvanceQueue(val endingSequence: Long) : HostMove

    /** Nothing is left to play: stop everyone. */
    data object PauseAll : HostMove
}

/** The queue's current entry, as far as the planner needs it. */
data class HostQueueEntry(val entryId: Long, val videoId: String)

/** What the planner looks at. */
data class HostPlanInput(
    val queueEntry: HostQueueEntry?,
    val schedule: JamPartySchedule?,
    /** Where the schedule in force says the song is now. */
    val expectedSeconds: Double,
    /** The playing song's length in seconds; 0 when the player does not know it yet. */
    val durationSeconds: Double,
    /** How far ahead of its end a song hands over to the next one. */
    val handoverSeconds: Double,
    /** The schedule whose end the host already asked the queue to follow, so it asks once. */
    val advancedSequence: Long,
    /** Where the host's player is, used when the party speaker starts under a song that is already playing. */
    val playerPositionSeconds: Double,
    val playerWasPlaying: Boolean,
)

/**
 * The host's queue is the truth: whatever it holds as the current entry is what the party plays. A
 * change of entry (skip, jump, a new queue) is scheduled from the start, and a song that is about to
 * end hands over to the next one early enough for the phones to have it loaded.
 */
fun planHostMove(input: HostPlanInput): HostMove {
    val entry = input.queueEntry
    val schedule = input.schedule
    if (entry == null) {
        return pauseIfPlaying(schedule)
    }
    if (schedule == null) {
        return startUnderPlayingSong(entry, input)
    }
    if (schedule.entryId != entry.entryId) {
        return HostMove.PlayEntry(entry.entryId, entry.videoId, 0.0)
    }
    if (isEnding(input, schedule)) {
        return HostMove.AdvanceQueue(schedule.sequence)
    }
    return HostMove.Stay
}

private fun pauseIfPlaying(schedule: JamPartySchedule?): HostMove {
    if (schedule != null && schedule.playing) {
        return HostMove.PauseAll
    }
    return HostMove.Stay
}

// Turning the party speaker on while a song plays carries that song on from where it is; a paused host waits for play.
private fun startUnderPlayingSong(entry: HostQueueEntry, input: HostPlanInput): HostMove {
    if (!input.playerWasPlaying) {
        return HostMove.Stay
    }
    return HostMove.PlayEntry(entry.entryId, entry.videoId, input.playerPositionSeconds)
}

private fun isEnding(input: HostPlanInput, schedule: JamPartySchedule): Boolean {
    if (!schedule.playing || input.durationSeconds <= 0.0) {
        return false
    }
    if (schedule.sequence == input.advancedSequence) {
        return false
    }
    return input.expectedSeconds >= input.durationSeconds - input.handoverSeconds
}
