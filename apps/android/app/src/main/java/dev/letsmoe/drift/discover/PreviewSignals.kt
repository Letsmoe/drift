package dev.letsmoe.drift.discover

/** A preview left within this many seconds is a quick swipe, a mild negative. */
const val SKIP_BELOW_SECONDS = 5.0

/** A preview heard for this many seconds counts as interest, a positive. */
const val LISTEN_AT_SECONDS = 15.0

/**
 * What a preview's watch time says about the song. The thresholds mirror the core's
 * (core/recommend/weights.go), which stays the authority for what is stored; this copy only lets
 * the screen decide whether a view is worth reporting again.
 */
enum class PreviewOutcome {
    /** Swiped away at once. */
    Skipped,

    /** Heard for a while, without a verdict either way. */
    Seen,

    /** Heard long enough to count as interest. */
    Listened,
}

fun previewOutcomeOf(watchedSeconds: Double): PreviewOutcome {
    if (watchedSeconds < SKIP_BELOW_SECONDS) {
        return PreviewOutcome.Skipped
    }
    if (watchedSeconds >= LISTEN_AT_SECONDS) {
        return PreviewOutcome.Listened
    }
    return PreviewOutcome.Seen
}

/**
 * Whether a view that ended with [outcome] has to be reported, given what was reported for the
 * same song before ([reported], null when nothing was). Coming back to a song and hearing more of
 * it raises the verdict; hearing the same or less never reports it twice.
 */
fun shouldReportView(reported: PreviewOutcome?, outcome: PreviewOutcome): Boolean {
    if (reported == null) {
        return true
    }
    return outcome.ordinal > reported.ordinal
}
