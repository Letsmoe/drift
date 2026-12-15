package dev.letsmoe.drift.importing

import dev.letsmoe.drift.core.model.ImportOptions
import dev.letsmoe.drift.core.model.ImportProgress
import dev.letsmoe.drift.core.model.ImportResult
import dev.letsmoe.drift.core.model.ImportSourceKind
import dev.letsmoe.drift.core.model.ImportSummary
import dev.letsmoe.drift.core.model.YouTubeAccountStatus

/** The steps in the order the flow normally visits them; the screens animate by that order. */
enum class ImportStep {
    Source,
    SignIn,
    Loading,
    Preview,
    Running,
    Done,
}

/** Everything the import screens show. */
data class ImportState(
    val step: ImportStep = ImportStep.Source,
    val sourceKind: ImportSourceKind = ImportSourceKind.Url,
    val summary: ImportSummary? = null,
    val includeLiked: Boolean = false,
    val includeAlbums: Boolean = false,
    val includeArtists: Boolean = false,
    val includeShows: Boolean = false,
    val includePlays: Boolean = false,
    /** How many of the most played songs of the history to match; 0 means all of them. */
    val playTrackLimit: Int = 0,
    val selectedPlaylistKeys: Set<String> = emptySet(),
    val progress: ImportProgress? = null,
    val result: ImportResult? = null,
    val errorMessage: String = "",
    val wasCancelled: Boolean = false,
    /** The stored YouTube Music sign-in; null until the first read. */
    val account: YouTubeAccountStatus? = null,
    /** Shown on the sign-in step while the core checks the cookies the browser collected. */
    val isCheckingSignIn: Boolean = false,
    val signInErrorMessage: String = "",
) {
    val isSignedIn: Boolean
        get() = account?.signedIn == true

    /** True when the last error says the stored session no longer works. */
    val sessionExpired: Boolean
        get() = isAccountSource && errorMessage.contains(SESSION_EXPIRED_HINT)

    /** True while an import runs or its summary has not been read yet. */
    val hasBackgroundStatus: Boolean
        get() = step == ImportStep.Running || step == ImportStep.Done

    val isAccountSource: Boolean
        get() = sourceKind == ImportSourceKind.YouTubeAccount

    val selectedItemCount: Int
        get() {
            val loadedSummary = summary ?: return 0
            var count = selectedPlaylistKeys.size
            count += flagCount(includeLiked, loadedSummary.liked)
            count += flagCount(includeAlbums, loadedSummary.albums)
            count += flagCount(includeArtists, loadedSummary.artists)
            count += flagCount(includeShows, loadedSummary.shows)
            count += flagCount(includePlays, loadedSummary.plays)
            return count
        }

    /** The limits offered for the history, fewest songs first, with 0 (all songs) last; only those that cut something. */
    val playLimitChoices: List<Int>
        get() {
            val songs = summary?.playTracks ?: return emptyList()
            return PLAY_LIMITS.filter { limit -> limit < songs } + 0
        }

    /** How many songs the history import matches with the chosen limit. */
    val playSongsToMatch: Int
        get() {
            val songs = summary?.playTracks ?: return 0
            if (playTrackLimit <= 0) {
                return songs
            }
            return minOf(songs, playTrackLimit)
        }

    val canStart: Boolean
        get() = selectedItemCount > 0

    /** 0 to 1 share of the items handled so far. */
    val progressFraction: Float
        get() {
            val current = progress ?: return 0f
            if (current.total == 0) {
                return 0f
            }
            return current.done.toFloat() / current.total
        }

    /** What the running import does right now, e.g. "Matching songs". */
    val phaseLabel: String
        get() {
            val current = progress ?: return "Starting"
            var labels = MATCHING_LABELS
            if (isAccountSource) {
                labels = READING_LABELS
            }
            return labels[current.phase] ?: current.phase
        }

    fun toOptions(): ImportOptions =
        ImportOptions(
            liked = includeLiked,
            playlists = selectedPlaylistKeys.toList(),
            albums = includeAlbums,
            artists = includeArtists,
            shows = includeShows,
            plays = includePlays,
            playTrackLimit = playTrackLimit,
        )

    private fun flagCount(included: Boolean, count: Int): Int {
        if (included && count > 0) {
            return 1
        }
        return 0
    }

    companion object {
        private const val SESSION_EXPIRED_HINT = "sign in again"

        /** The song counts the history can be cut down to. Searching a song takes about a fifth of a second. */
        val PLAY_LIMITS = listOf(250, 1000, 5000)
        const val DEFAULT_PLAY_LIMIT = 1000
        private const val SECONDS_PER_MATCHED_SONG = 0.2

        /** The limit a fresh preview starts with: the default, or all songs when the history is shorter. */
        fun initialPlayLimit(playTracks: Int): Int {
            if (playTracks <= DEFAULT_PLAY_LIMIT) {
                return 0
            }
            return DEFAULT_PLAY_LIMIT
        }

        /** A rough time to match [songs] songs, in whole minutes; 0 when it is under a minute. */
        fun estimatedMatchMinutes(songs: Int): Int = (songs * SECONDS_PER_MATCHED_SONG / 60).toInt()

        private val MATCHING_LABELS = mapOf(
            "tracks" to "Matching songs",
            "albums" to "Matching albums",
            "artists" to "Matching artists",
            "shows" to "Matching podcasts",
            "saving" to "Saving to your library",
        )
        private val READING_LABELS = mapOf(
            "tracks" to "Reading songs and playlists",
            "albums" to "Reading albums",
            "artists" to "Reading artists",
            "shows" to "Reading podcasts",
            "saving" to "Saving to your library",
        )
    }
}
