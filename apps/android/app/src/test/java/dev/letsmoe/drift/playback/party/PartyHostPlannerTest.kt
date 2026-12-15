package dev.letsmoe.drift.playback.party

import dev.letsmoe.drift.core.model.JamPartySchedule
import org.junit.Assert.assertEquals
import org.junit.Test

private val Current = HostQueueEntry(entryId = 4, videoId = "four")

private fun schedule(entryId: Long = 4, playing: Boolean = true, sequence: Long = 7) =
    JamPartySchedule(sequence = sequence, entryId = entryId, videoId = "v$entryId", playing = playing)

private fun input(
    queueEntry: HostQueueEntry? = Current,
    schedule: JamPartySchedule? = schedule(),
    expectedSeconds: Double = 30.0,
    durationSeconds: Double = 200.0,
    advancedSequence: Long = 0,
    playerPositionSeconds: Double = 12.0,
    playerWasPlaying: Boolean = false,
) = HostPlanInput(
    queueEntry = queueEntry,
    schedule = schedule,
    expectedSeconds = expectedSeconds,
    durationSeconds = durationSeconds,
    handoverSeconds = 1.5,
    advancedSequence = advancedSequence,
    playerPositionSeconds = playerPositionSeconds,
    playerWasPlaying = playerWasPlaying,
)

class PartyHostPlannerTest {
    @Test
    fun staysWhileTheScheduleFollowsTheQueue() {
        assertEquals(HostMove.Stay, planHostMove(input()))
    }

    @Test
    fun aNewCurrentEntryIsScheduledFromTheStart() {
        val move = planHostMove(input(queueEntry = HostQueueEntry(9, "nine")))
        assertEquals(HostMove.PlayEntry(9, "nine", 0.0), move)
    }

    @Test
    fun aSongHandsOverShortlyBeforeItEnds() {
        val move = planHostMove(input(expectedSeconds = 199.0))
        assertEquals(HostMove.AdvanceQueue(endingSequence = 7), move)
    }

    @Test
    fun aSongHandsOverOnlyOncePerSchedule() {
        val move = planHostMove(input(expectedSeconds = 199.5, advancedSequence = 7))
        assertEquals(HostMove.Stay, move)
    }

    @Test
    fun aPausedSongNeverHandsOver() {
        val move = planHostMove(input(schedule = schedule(playing = false), expectedSeconds = 199.9))
        assertEquals(HostMove.Stay, move)
    }

    @Test
    fun aSongWithoutALengthIsNotHandedOver() {
        assertEquals(HostMove.Stay, planHostMove(input(durationSeconds = 0.0, expectedSeconds = 500.0)))
    }

    @Test
    fun turningThePartyOnUnderAPlayingSongCarriesItOn() {
        val move = planHostMove(input(schedule = null, playerWasPlaying = true, playerPositionSeconds = 12.5))
        assertEquals(HostMove.PlayEntry(4, "four", 12.5), move)
    }

    @Test
    fun turningThePartyOnWhilePausedWaitsForPlay() {
        assertEquals(HostMove.Stay, planHostMove(input(schedule = null, playerWasPlaying = false)))
    }

    @Test
    fun anEmptyQueueStopsEveryonePlaying() {
        assertEquals(HostMove.PauseAll, planHostMove(input(queueEntry = null)))
    }

    @Test
    fun anEmptyQueueLeavesAPausedPartyAlone() {
        assertEquals(HostMove.Stay, planHostMove(input(queueEntry = null, schedule = schedule(playing = false))))
    }
}
