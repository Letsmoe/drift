package dev.letsmoe.drift.playback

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
    fun playAction(
        entryId: Long,
        loadedEntryId: Long?,
        pausedEntryId: Long?,
        hasError: Boolean,
    ): PlayAction {
        if (entryId != loadedEntryId || hasError) {
            return PlayAction.LoadAndPlay
        }
        if (entryId == pausedEntryId) {
            return PlayAction.StartLoadedEntry
        }
        return PlayAction.ResumePlayer
    }
}
