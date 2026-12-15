package dev.letsmoe.drift.playback

/** What the driver does with the player when a party speaker ends. */
enum class AfterPartyAction {
    /** The song the player holds is the queue's current one and carries on. */
    KeepPlaying,

    /** The queue's current entry is loaded into the player, paused at its start. */
    LoadPaused,

    /** The queue has no current entry; the player is emptied. */
    ClearPlayer,
}

/** What a play request has to do, given what the player holds. */
enum class PlayAction {
    /** The player does not hold the entry (or failed on it); load it and start. */
    LoadAndPlay,

    /** The entry is loaded and paused with no play started; start the play and the player. */
    StartLoadedEntry,

    /** The player holds the entry; just play. */
    ResumePlayer,
}

/** The driver's decisions about what the player holds, with no player types so they can be unit tested. */
object ResumePlanner {
    fun afterParty(currentEntryId: Long?, playingEntryId: Long?): AfterPartyAction {
        if (currentEntryId == null) {
            return AfterPartyAction.ClearPlayer
        }
        if (currentEntryId == playingEntryId) {
            return AfterPartyAction.KeepPlaying
        }
        return AfterPartyAction.LoadPaused
    }

    fun playAction(
        entryId: Long,
        loadedEntryId: Long?,
        restingEntryId: Long?,
        pausedEntryId: Long?,
        hasError: Boolean,
    ): PlayAction {
        if (entryId != loadedEntryId || entryId == restingEntryId || hasError) {
            return PlayAction.LoadAndPlay
        }
        if (entryId == pausedEntryId) {
            return PlayAction.StartLoadedEntry
        }
        return PlayAction.ResumePlayer
    }
}
