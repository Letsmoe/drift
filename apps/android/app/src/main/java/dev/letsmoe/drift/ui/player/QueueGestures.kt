package dev.letsmoe.drift.ui.player

import dev.letsmoe.drift.core.model.QueueEntry

/** What the user can do to a queue entry with a gesture. */
enum class QueueGesture { Remove, PlayNext, Reorder }

/**
 * The gestures an entry accepts. [queuePosition] and [currentIndex] are indices into the whole
 * queue: played entries and the current one accept nothing, and the entry right after the current
 * one is already next, so swiping it to play next would do nothing. A [isReadOnly] queue (the host's,
 * seen by a party speaker guest) accepts none.
 */
fun gesturesFor(queuePosition: Int, currentIndex: Int, isReadOnly: Boolean = false): Set<QueueGesture> {
    if (isReadOnly || currentIndex < 0 || queuePosition <= currentIndex) {
        return emptySet()
    }
    if (queuePosition == currentIndex + 1) {
        return setOf(QueueGesture.Remove, QueueGesture.Reorder)
    }
    return setOf(QueueGesture.Remove, QueueGesture.PlayNext, QueueGesture.Reorder)
}

/**
 * Moves [draggedId] to where [targetId] is, as the reorder library reports it while the row is
 * dragged over another one. Like the core, a moved entry counts as chosen by the user. Unknown
 * ids (section headers) leave the list as it is.
 */
fun moveEntry(upcoming: List<QueueEntry>, draggedId: Long, targetId: Long): List<QueueEntry> {
    val draggedPosition = upcoming.indexOfFirst { entry -> entry.id == draggedId }
    val targetPosition = upcoming.indexOfFirst { entry -> entry.id == targetId }
    if (draggedPosition < 0 || targetPosition < 0 || draggedPosition == targetPosition) {
        return upcoming
    }
    val reordered = upcoming.toMutableList()
    val dragged = reordered.removeAt(draggedPosition)
    reordered.add(targetPosition, dragged.copy(autoplay = false))
    return reordered
}

/** Puts [entryId] first among the upcoming entries, which is what swiping it to play next does. */
fun moveToFront(upcoming: List<QueueEntry>, entryId: Long): List<QueueEntry> {
    val first = upcoming.firstOrNull() ?: return upcoming
    return moveEntry(upcoming, entryId, first.id)
}

/** Where the core should put [entryId] on drop: its place among the upcoming entries, after the current one. */
fun queueIndexAfterDrop(upcoming: List<QueueEntry>, entryId: Long, currentIndex: Int): Int? {
    val upcomingPosition = upcoming.indexOfFirst { entry -> entry.id == entryId }
    if (upcomingPosition < 0) {
        return null
    }
    return currentIndex + 1 + upcomingPosition
}

fun withoutEntry(upcoming: List<QueueEntry>, entryId: Long): List<QueueEntry> =
    upcoming.filter { entry -> entry.id != entryId }

/** [entry] back at [upcomingPosition], clamped to the list, as undoing a removal does. */
fun withEntryAt(upcoming: List<QueueEntry>, entry: QueueEntry, upcomingPosition: Int): List<QueueEntry> {
    val restored = upcoming.toMutableList()
    restored.add(upcomingPosition.coerceIn(0, restored.size), entry)
    return restored
}

/** True for the first autoplay entry of a list, which carries the "Autoplay" section label. */
fun startsAutoplaySection(upcoming: List<QueueEntry>, position: Int): Boolean {
    if (!upcoming[position].autoplay) {
        return false
    }
    return position == 0 || !upcoming[position - 1].autoplay
}
