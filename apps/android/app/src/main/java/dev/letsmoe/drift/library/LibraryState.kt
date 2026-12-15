package dev.letsmoe.drift.library

import dev.letsmoe.drift.core.DriftCore
import dev.letsmoe.drift.core.model.Item
import dev.letsmoe.drift.core.model.ItemKind
import dev.letsmoe.drift.core.model.LibraryPlaylist
import dev.letsmoe.drift.core.model.PlaylistSummary
import dev.letsmoe.drift.core.model.SavedItem
import dev.letsmoe.drift.core.model.SmartPlaylist
import dev.letsmoe.drift.core.model.SmartPlaylistSummary
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val LIKED = 1
private const val NOT_RATED = 0

/** The user's local library: ratings, playlists and saved items, kept in sync with the core. */
class LibraryState(
    private val core: DriftCore,
    private val scope: CoroutineScope,
) {
    private val mutableRatings = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val requestedRatingIds = mutableSetOf<String>()

    /** Ratings looked up so far: 1 liked, -1 disliked, 0 none. */
    val ratings: StateFlow<Map<String, Int>> = mutableRatings.asStateFlow()

    val likedVideoIds: StateFlow<Set<String>> =
        ratings
            .map { ratings -> ratings.filterValues { rating -> rating == LIKED }.keys }
            .stateIn(scope, SharingStarted.Eagerly, emptySet())

    private val mutablePlaylists = MutableStateFlow<List<PlaylistSummary>>(emptyList())
    val playlists: StateFlow<List<PlaylistSummary>> = mutablePlaylists.asStateFlow()

    private val mutableSmartPlaylists = MutableStateFlow<List<SmartPlaylistSummary>>(emptyList())

    /** Smart playlists with how many songs their rules select as of the last refresh. */
    val smartPlaylists: StateFlow<List<SmartPlaylistSummary>> = mutableSmartPlaylists.asStateFlow()

    private val mutableSmartPlaylistRevision = MutableStateFlow(0)

    /** Counts up whenever a smart playlist's rules change, so an open page knows to read it again. */
    val smartPlaylistRevision: StateFlow<Int> = mutableSmartPlaylistRevision.asStateFlow()

    private val mutableMembership = MutableStateFlow(PlaylistMembership())
    private val membershipLock = Mutex()
    private var isMembershipLoaded = false

    /** Which songs each playlist holds; empty until [preloadMembership] has finished. */
    val membership: StateFlow<PlaylistMembership> = mutableMembership.asStateFlow()

    private val mutableSavedItems = MutableStateFlow<List<SavedItem>>(emptyList())
    val savedItems: StateFlow<List<SavedItem>> = mutableSavedItems.asStateFlow()

    private val mutableErrorMessage = MutableStateFlow("")
    val errorMessage: StateFlow<String> = mutableErrorMessage.asStateFlow()

    /** Loads playlists and saved items; call once at startup. */
    fun load() {
        refreshPlaylists()
        refreshSmartPlaylists()
        refreshSavedItems()
    }

    /** Picks up what an import wrote: playlists, saved items and liked songs. */
    suspend fun refreshAfterImport() {
        refreshPlaylists()
        refreshSavedItems()
        invalidateMembership()
        try {
            val likedIds = core.likedTracks().map { track -> track.videoId }
            mutableRatings.value = mutableRatings.value + likedIds.associateWith { LIKED }
            requestedRatingIds.addAll(likedIds)
        } catch (error: Exception) {
            reportError(error)
        }
    }

    /** Loads the ratings of [videoIds] that have not been looked up yet. */
    fun ensureRatings(videoIds: List<String>) {
        val missingIds = videoIds.filter { videoId -> videoId !in requestedRatingIds }.distinct()
        if (missingIds.isEmpty()) {
            return
        }
        requestedRatingIds.addAll(missingIds)
        scope.launch { lookUpRatings(missingIds) }
    }

    private suspend fun lookUpRatings(videoIds: List<String>) {
        try {
            val found = core.ratings(videoIds)
            storeLookedUpRatings(videoIds, found)
        } catch (error: Exception) {
            requestedRatingIds.removeAll(videoIds.toSet())
            reportError(error)
        }
    }

    // A rating set while the lookup was in flight is newer than the lookup.
    private fun storeLookedUpRatings(videoIds: List<String>, found: Map<String, Int>) {
        val current = mutableRatings.value
        val merged = current.toMutableMap()
        for (videoId in videoIds) {
            if (videoId !in current) {
                merged[videoId] = found[videoId] ?: NOT_RATED
            }
        }
        mutableRatings.value = merged
    }

    fun rating(videoId: String): Int = mutableRatings.value[videoId] ?: NOT_RATED

    fun isLiked(videoId: String): Boolean = rating(videoId) == LIKED

    fun toggleLike(track: Track, kind: ItemKind = ItemKind.Song) {
        if (isLiked(track.videoId)) {
            rate(track, kind, NOT_RATED)
            return
        }
        rate(track, kind, LIKED)
    }

    // Optimistic: the heart reacts at once and rolls back if the core rejects the rating.
    private fun rate(track: Track, kind: ItemKind, newRating: Int) {
        val previousRating = rating(track.videoId)
        mutableRatings.value = mutableRatings.value + (track.videoId to newRating)
        scope.launch {
            try {
                core.setRating(track, kind, newRating)
            } catch (error: Exception) {
                mutableRatings.value = mutableRatings.value + (track.videoId to previousRating)
                reportError(error)
            }
        }
    }

    fun refreshPlaylists() {
        scope.launch {
            try {
                mutablePlaylists.value = core.playlists()
            } catch (error: Exception) {
                reportError(error)
            }
        }
    }

    fun refreshSmartPlaylists() {
        scope.launch {
            try {
                mutableSmartPlaylists.value = core.smartPlaylists()
            } catch (error: Exception) {
                reportError(error)
            }
        }
    }

    suspend fun createSmartPlaylist(name: String, rules: SmartRules): SmartPlaylist {
        val created = core.createSmartPlaylist(name, rules)
        refreshSmartPlaylists()
        return created
    }

    suspend fun addSmartPreset(presetId: String): SmartPlaylist {
        val created = core.addSmartPlaylistPreset(presetId)
        refreshSmartPlaylists()
        return created
    }

    suspend fun updateSmartPlaylist(id: String, name: String, rules: SmartRules) {
        core.updateSmartPlaylist(id, name, rules)
        mutableSmartPlaylistRevision.value += 1
        refreshSmartPlaylists()
    }

    suspend fun deleteSmartPlaylist(id: String) {
        core.deleteSmartPlaylist(id)
        refreshSmartPlaylists()
    }

    /** Loads which songs each playlist holds, once; later changes keep it current. Errors are reported, not thrown. */
    fun preloadMembership() {
        scope.launch {
            try {
                ensureMembership()
            } catch (error: Exception) {
                reportError(error)
            }
        }
    }

    private suspend fun ensureMembership() {
        membershipLock.withLock {
            if (isMembershipLoaded) {
                return
            }
            mutableMembership.value = readMembership()
            isMembershipLoaded = true
        }
    }

    private suspend fun readMembership(): PlaylistMembership {
        val videoIdsByPlaylist = mutableMapOf<String, Set<String>>()
        for (summary in core.playlists()) {
            val playlist = core.libraryPlaylist(summary.id)
            videoIdsByPlaylist[summary.id] = playlist.entries.map { entry -> entry.track.videoId }.toSet()
        }
        return PlaylistMembership(videoIdsByPlaylist)
    }

    // The playlist changed in a way that does not say which songs: read it all again, if it was ever read.
    private fun invalidateMembership() {
        if (!isMembershipLoaded) {
            return
        }
        isMembershipLoaded = false
        preloadMembership()
    }

    suspend fun createPlaylist(name: String): LibraryPlaylist {
        val created = core.createPlaylist(name)
        refreshPlaylists()
        return created
    }

    suspend fun addToPlaylist(playlistId: String, tracks: List<Track>) {
        core.addToPlaylist(playlistId, tracks)
        mutableMembership.value = mutableMembership.value.withAdded(playlistId, tracks.map { track -> track.videoId })
        refreshPlaylists()
    }

    /**
     * Adds the [tracks] the playlist does not hold yet and returns them. The membership changes
     * before the core answers and is put back if the core fails.
     */
    suspend fun addMissingTracks(playlistId: String, tracks: List<Track>): List<Track> {
        ensureMembership()
        val missingIds = mutableMembership.value.missingFrom(playlistId, tracks.map { track -> track.videoId })
        val missing = tracks.distinctBy { track -> track.videoId }.filter { track -> track.videoId in missingIds }
        if (missing.isEmpty()) {
            return missing
        }
        mutableMembership.value = mutableMembership.value.withAdded(playlistId, missingIds)
        try {
            core.addToPlaylist(playlistId, missing)
        } catch (error: Exception) {
            mutableMembership.value = mutableMembership.value.withRemoved(playlistId, missingIds)
            throw error
        }
        refreshPlaylists()
        return missing
    }

    /** Puts [tracks] into the playlist at [index] in one step. */
    suspend fun insertIntoPlaylist(playlistId: String, tracks: List<Track>, index: Int) {
        core.insertIntoPlaylist(playlistId, tracks, index)
        mutableMembership.value = mutableMembership.value.withAdded(playlistId, tracks.map { track -> track.videoId })
        refreshPlaylists()
    }

    /**
     * Removes every entry of [tracks] from the playlist and returns what was removed with its
     * positions; the membership changes first and is restored on failure.
     */
    suspend fun removeTracks(playlistId: String, tracks: List<Track>): List<RemovedTrack> {
        ensureMembership()
        val videoIds = tracks.map { track -> track.videoId }.toSet()
        mutableMembership.value = mutableMembership.value.withRemoved(playlistId, videoIds)
        val removed: List<RemovedTrack>
        try {
            val playlist = core.libraryPlaylist(playlistId)
            removed = RemovedTracks.taking(playlist.entries, videoIds)
            for (entry in playlist.entries.filter { entry -> entry.track.videoId in videoIds }) {
                core.removeFromPlaylist(playlistId, entry.id)
            }
        } catch (error: Exception) {
            mutableMembership.value = mutableMembership.value.withAdded(playlistId, videoIds)
            throw error
        }
        refreshPlaylists()
        return removed
    }

    /** Undoes [removeTracks]: every song goes back to the position it was removed from. */
    suspend fun restoreTracks(playlistId: String, removed: List<RemovedTrack>) {
        ensureMembership()
        val holdsAgain = { track: Track -> mutableMembership.value.contains(playlistId, track.videoId) }
        for (removedTrack in RemovedTracks.toRestore(removed, holdsAgain)) {
            insertIntoPlaylist(playlistId, listOf(removedTrack.track), removedTrack.position)
        }
    }

    suspend fun removeFromPlaylist(playlistId: String, entryId: Long) {
        core.removeFromPlaylist(playlistId, entryId)
        invalidateMembership()
        refreshPlaylists()
    }

    /** Renames a playlist, keeping its description unless a new one is given. */
    suspend fun renamePlaylist(playlistId: String, name: String, description: String? = null) {
        val newDescription = description ?: descriptionOf(playlistId)
        core.renamePlaylist(playlistId, name, newDescription)
        refreshPlaylists()
    }

    suspend fun deletePlaylist(playlistId: String) {
        core.deletePlaylist(playlistId)
        mutableMembership.value = mutableMembership.value.withoutPlaylist(playlistId)
        refreshPlaylists()
    }

    private fun descriptionOf(playlistId: String): String =
        mutablePlaylists.value.firstOrNull { summary -> summary.id == playlistId }?.description ?: ""

    fun refreshSavedItems() {
        scope.launch {
            try {
                mutableSavedItems.value = core.savedItems()
            } catch (error: Exception) {
                reportError(error)
            }
        }
    }

    fun isSaved(kind: ItemKind, id: String): Boolean =
        mutableSavedItems.value.any { saved -> saved.item.kind == kind && saved.item.id == id }

    suspend fun toggleSaved(item: Item) {
        if (isSaved(item.kind, item.id)) {
            core.unsave(item.kind, item.id)
        } else {
            core.save(item)
        }
        refreshSavedItems()
    }

    private fun reportError(error: Exception) {
        mutableErrorMessage.value = error.message ?: error.javaClass.simpleName
    }
}
