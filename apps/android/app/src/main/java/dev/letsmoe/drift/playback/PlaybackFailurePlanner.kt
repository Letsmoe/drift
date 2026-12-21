package dev.letsmoe.drift.playback

/** What to do when the player fails on a song. */
enum class FailureResponse {
    /** Show the error and pause. */
    Report,

    /** The song is region locked: say so and move on to the next one. */
    SkipUnavailable,

    /** The song is region locked, but too many in a row failed: stop with the reason shown. */
    StopUnavailable,
}

/** Decides how the driver answers a player error. No player types, so it can be unit tested. */
object PlaybackFailurePlanner {
    /** Unavailable songs skipped in a row before stopping, so a dead queue does not run through every entry. */
    const val MAXIMUM_SKIPS_IN_A_ROW = 5

    const val UNAVAILABLE_ERROR_MESSAGE = "Not available in your country."

    /**
     * A region lock does not pass, so there is nothing to retry: it is skipped at once. Any other
     * error is reported as it always was.
     */
    fun respond(isUnavailable: Boolean, skippedInARow: Int): FailureResponse {
        if (!isUnavailable) {
            return FailureResponse.Report
        }
        if (skippedInARow >= MAXIMUM_SKIPS_IN_A_ROW) {
            return FailureResponse.StopUnavailable
        }
        return FailureResponse.SkipUnavailable
    }

    /** The notice shown when a song is skipped; [title] is empty when the player did not know it. */
    fun skippedNotice(title: String): String {
        if (title.isEmpty()) {
            return "This song is not available in your country."
        }
        return "$title is not available in your country."
    }
}
