package dev.letsmoe.drift.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumePlannerTest {
    @Test
    fun afterPartyKeepsTheSongThatIsPlayingUnderTheQueue() {
        assertEquals(AfterPartyAction.KeepPlaying, ResumePlanner.afterParty(currentEntryId = 4, playingEntryId = 4))
    }

    @Test
    fun afterPartyLoadsTheCurrentEntryWhenThePlayerHoldsAnotherOrNothing() {
        assertEquals(AfterPartyAction.LoadPaused, ResumePlanner.afterParty(currentEntryId = 4, playingEntryId = 9))
        assertEquals(AfterPartyAction.LoadPaused, ResumePlanner.afterParty(currentEntryId = 4, playingEntryId = null))
    }

    @Test
    fun afterPartyEmptiesThePlayerWhenTheQueueHasNoCurrentEntry() {
        assertEquals(AfterPartyAction.ClearPlayer, ResumePlanner.afterParty(currentEntryId = null, playingEntryId = null))
        assertEquals(AfterPartyAction.ClearPlayer, ResumePlanner.afterParty(currentEntryId = null, playingEntryId = 9))
    }

    @Test
    fun playLoadsAnEntryThePlayerWasNeverGiven() {
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = 3))
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = null))
    }

    @Test
    fun playLoadsARestingEntryAndAfterAnError() {
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = 4, restingEntryId = 4))
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = 4, hasError = true))
    }

    @Test
    fun playStartsAnEntryLoadedPausedWithoutLoadingItAgain() {
        assertEquals(PlayAction.StartLoadedEntry, play(entryId = 4, loadedEntryId = 4, pausedEntryId = 4))
    }

    @Test
    fun playJustResumesAnEntryThePlayerHolds() {
        assertEquals(PlayAction.ResumePlayer, play(entryId = 4, loadedEntryId = 4))
    }

    // After a party, the entry the driver rests on used to count as loaded with an empty player.
    @Test
    fun anEntryOnlyMarkedLoadedByAPartyEndIsNotResumedOnAnEmptyPlayer() {
        val action = ResumePlanner.afterParty(currentEntryId = 4, playingEntryId = null)
        assertEquals(AfterPartyAction.LoadPaused, action)
        assertEquals(PlayAction.StartLoadedEntry, play(entryId = 4, loadedEntryId = 4, pausedEntryId = 4))
    }

    private fun play(
        entryId: Long,
        loadedEntryId: Long?,
        restingEntryId: Long? = null,
        pausedEntryId: Long? = null,
        hasError: Boolean = false,
    ): PlayAction = ResumePlanner.playAction(entryId, loadedEntryId, restingEntryId, pausedEntryId, hasError)
}
