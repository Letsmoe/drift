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
    fun playLoadsAgainAfterAnError() {
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = 4, hasError = true))
        assertEquals(PlayAction.LoadAndPlay, play(entryId = 4, loadedEntryId = 4, pausedEntryId = 4, hasError = true))
    }

    // The entry an end-of-song stop or a party end rests on is already in the player, so play must not load it again.
    @Test
    fun playStartsAnEntryLoadedPausedWithoutLoadingItAgain() {
        assertEquals(PlayAction.StartLoadedEntry, play(entryId = 4, loadedEntryId = 4, pausedEntryId = 4))
    }

    @Test
    fun playJustResumesAnEntryThePlayerHolds() {
        assertEquals(PlayAction.ResumePlayer, play(entryId = 4, loadedEntryId = 4))
        assertEquals(PlayAction.ResumePlayer, play(entryId = 4, loadedEntryId = 4, pausedEntryId = 3))
    }

    private fun play(
        entryId: Long,
        loadedEntryId: Long?,
        pausedEntryId: Long? = null,
        hasError: Boolean = false,
    ): PlayAction = ResumePlanner.playAction(entryId, loadedEntryId, pausedEntryId, hasError)
}
