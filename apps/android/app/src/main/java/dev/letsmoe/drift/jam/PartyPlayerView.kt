package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.QueueEntry
import dev.letsmoe.drift.core.model.QueueState

/** What the in-app player (mini player, Now Playing) shows as the current song and where it comes from. */
data class PlayerView(val entry: QueueEntry?, val context: String)

/** A guest that plays the party speaker: its player holds the host's song, not one from its own queue. */
val JamState.isGuestInParty: Boolean
    get() = role == JamRole.Guest && isPlayingParty

/**
 * The view of the player for the song it plays. Normally that is the current entry of the phone's
 * own queue. A party speaker guest plays the host's song instead, so the view comes from the host's
 * queue as the guest last received it: the entry matching [playingVideoId], the song the player
 * holds, or the host's current entry while the player has not loaded anything yet. A guest that has
 * no host queue yet shows nothing rather than a song of its own queue.
 */
fun playerViewOf(own: QueueState, jam: JamState, playingVideoId: String?): PlayerView {
    if (!jam.isGuestInParty) {
        return PlayerView(own.currentEntry, own.context)
    }
    val hostQueue = jam.queue
    if (hostQueue == null) {
        return PlayerView(null, "")
    }
    return PlayerView(partyEntryOf(hostQueue, playingVideoId), hostQueue.context)
}

/** The queue the queue sheet shows; [isHostQueue] means this phone may look at it but not change it. */
data class QueueView(val state: QueueState, val isHostQueue: Boolean)

/**
 * A party speaker guest plays the host's queue, so that is the one its queue sheet shows, read-only
 * (the host owns it). Everyone else sees and edits the queue of their own phone. A guest that has
 * not received the host's queue yet sees an empty one rather than its own.
 */
fun queueViewOf(own: QueueState, jam: JamState): QueueView {
    if (!jam.isGuestInParty) {
        return QueueView(own, isHostQueue = false)
    }
    val hostQueue = jam.queue
    if (hostQueue == null) {
        return QueueView(QueueState.Empty, isHostQueue = true)
    }
    return QueueView(hostQueue, isHostQueue = true)
}

private fun partyEntryOf(hostQueue: QueueState, playingVideoId: String?): QueueEntry? {
    val current = hostQueue.currentEntry
    if (playingVideoId.isNullOrEmpty() || current?.track?.videoId == playingVideoId) {
        return current
    }
    // The player may already be on the next song, or the host stepped back.
    val upcoming = hostQueue.upcomingEntries.firstOrNull { entry -> entry.track.videoId == playingVideoId }
    if (upcoming != null) {
        return upcoming
    }
    val played = hostQueue.entries.lastOrNull { entry -> entry.track.videoId == playingVideoId }
    if (played != null) {
        return played
    }
    return current
}
