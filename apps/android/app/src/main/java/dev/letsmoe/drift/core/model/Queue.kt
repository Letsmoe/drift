package dev.letsmoe.drift.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class RepeatMode(val wireName: String) {
    @SerialName("off")
    Off("off"),

    @SerialName("all")
    All("all"),

    @SerialName("one")
    One("one"),
}

@Serializable
data class QueueEntry(
    val id: Long,
    val track: Track,
    val kind: ItemKind = ItemKind.Song,
    /** Added by autoplay rather than the user. */
    val autoplay: Boolean = false,
    /** Name of the jam guest who queued the entry; empty for the queue's owner and outside a jam. */
    val addedBy: String = "",
    /** The song or its artist is hidden: the queue steps over it unless the user picks it. */
    val hidden: Boolean = false,
    /** YouTube refuses to play the song here (a region lock): the queue steps over it unless the user picks it. */
    val unavailable: Boolean = false,
) {
    /** Whether the queue passes over this entry when it moves on by itself. */
    val isSkipped: Boolean
        get() = hidden || unavailable
}

@Serializable
data class QueueState(
    /** Play order: history, current entry, upcoming. */
    val entries: List<QueueEntry> = emptyList(),
    /** Current entry, or -1 when the queue is empty. */
    val index: Int = -1,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.Off,
    val autoplay: Boolean = true,
    /** Where playback started, e.g. "album:MPREb_x" or "radio". */
    val context: String = "",
) {
    val currentEntry: QueueEntry?
        get() = entries.getOrNull(index)

    val upcomingEntries: List<QueueEntry>
        get() {
            if (index < 0) {
                return emptyList()
            }
            return entries.drop(index + 1)
        }

    companion object {
        val Empty = QueueState()
    }
}

/** Result of restoreQueue; [positionSeconds] is where the restored current entry was left. */
@Serializable
data class RestoredQueue(
    val state: QueueState = QueueState.Empty,
    val restored: Boolean = false,
    val positionSeconds: Int = 0,
)

/** Result of queueNext / queueAdvance; [moved] is false when the queue had nowhere to go. */
@Serializable
data class QueueStep(
    val state: QueueState,
    val moved: Boolean = false,
)
