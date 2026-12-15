package dev.letsmoe.drift.playback

private const val MILLIS_PER_SECOND = 1000L

/**
 * Where the queue's current entry was left by the last run. It applies once, to that entry only:
 * any other entry starts from its beginning, and so does the same entry played a second time.
 */
class RestoredPosition {
    private var entryId: Long? = null
    private var positionMs = 0L

    fun remember(restoredEntryId: Long, seconds: Int) {
        entryId = restoredEntryId
        positionMs = seconds.coerceAtLeast(0) * MILLIS_PER_SECOND
    }

    /** The start position for [startingEntryId]; the position is used up by the entry it belongs to. */
    fun take(startingEntryId: Long): Long {
        if (entryId != startingEntryId) {
            return 0L
        }
        entryId = null
        return positionMs
    }
}

/** A position worth keeping: the entry the player really holds and its whole seconds. */
data class PositionToSave(val entryId: Long, val seconds: Int)

/** Null while the player holds no entry, so a song that is still loading never saves the previous one's position. */
fun positionToSave(playerEntryId: Long?, positionMs: Long): PositionToSave? {
    if (playerEntryId == null) {
        return null
    }
    val seconds = (positionMs / MILLIS_PER_SECOND).toInt().coerceAtLeast(0)
    return PositionToSave(playerEntryId, seconds)
}
