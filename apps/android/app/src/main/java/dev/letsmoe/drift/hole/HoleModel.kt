package dev.letsmoe.drift.hole

import dev.letsmoe.drift.core.model.Hole
import dev.letsmoe.drift.core.model.HoleStep
import dev.letsmoe.drift.core.model.Item

/** How many steps the screen asks for each time the user scrolls near the end of the chain. */
const val HOLE_EXTENSION_STEPS = 3

// The chain grows when the user can see one of the last few steps.
private const val EXTEND_WHEN_STEPS_LEFT = 2

private const val REVEAL_STAGGER_MS = 220
private const val MAX_REVEAL_DELAY_MS = 900

/** Another artist a step could have gone to, with its index in [HoleStep.candidates]. */
data class BranchChoice(val candidateIndex: Int, val artist: Item)

/** The candidates a step did not take. The seed step offers none: it is where the user started. */
fun branchChoices(step: HoleStep): List<BranchChoice> {
    if (step.candidates.size < 2) {
        return emptyList()
    }
    val choices = mutableListOf<BranchChoice>()
    for ((candidateIndex, artist) in step.candidates.withIndex()) {
        if (candidateIndex != step.chosen) {
            choices.add(BranchChoice(candidateIndex, artist))
        }
    }
    return choices
}

/** The step whose songs include [videoId], or -1 when none does. */
fun stepIndexOf(hole: Hole, videoId: String?): Int {
    if (videoId == null) {
        return -1
    }
    return hole.steps.indexOfFirst { step -> step.tracks.any { track -> track.videoId == videoId } }
}

/** True while the queue was started from this hole, so its current song says where in the chain the user is. */
fun isHoleQueue(queueContext: String, hole: Hole): Boolean = hole.id.isNotEmpty() && queueContext == hole.queueContext

/**
 * True when tapping the song [tappedVideoId] should pause or resume instead of starting it: the
 * queue still plays this hole as the user last started it and that song is the current one.
 */
fun togglesInsteadOfPlaying(
    hole: Hole,
    queueContext: String,
    currentVideoId: String?,
    tappedVideoId: String,
    hasChangedSincePlay: Boolean,
): Boolean {
    if (hasChangedSincePlay || !isHoleQueue(queueContext, hole)) {
        return false
    }
    return currentVideoId == tappedVideoId
}

/** Whether to ask for more steps: the user sees one of the last ones and nothing is loading already. */
fun shouldExtend(lastVisibleStep: Int, hole: Hole, isBusy: Boolean): Boolean {
    if (hole.ended || isBusy || hole.steps.isEmpty()) {
        return false
    }
    return lastVisibleStep >= hole.steps.size - 1 - EXTEND_WHEN_STEPS_LEFT
}

/**
 * The hole to show after the core reported [remote], which autoplay extends while the queue plays
 * it. Only a longer version of the same hole replaces [local]; anything else would undo the user's
 * latest choice or belong to another hole.
 */
fun adoptRemote(local: Hole, remote: Hole?): Hole {
    if (remote == null || remote.id != local.id) {
        return local
    }
    if (remote.steps.size <= local.steps.size) {
        return local
    }
    return remote
}

/** Delay before a node grows in: nodes that arrive together appear one after another. */
fun revealDelayMillis(stepIndex: Int, firstNewStep: Int): Int {
    val position = (stepIndex - firstNewStep).coerceAtLeast(0)
    return (position * REVEAL_STAGGER_MS).coerceAtMost(MAX_REVEAL_DELAY_MS)
}

/** The line above a node is lit once playback reached that node. */
fun isLinePassed(stepIndex: Int, currentStep: Int): Boolean = currentStep >= stepIndex && currentStep >= 0

/**
 * The vertical line through a node, as two segments split at the artist photo's center: the one
 * above joins the node to the previous one, the one below leads to the next. Ends are positions
 * from the node's top; a segment with end <= start is not drawn.
 */
data class RailSegments(val upperStart: Float, val upperEnd: Float, val lowerStart: Float, val lowerEnd: Float)

/**
 * Where the line of a node is drawn while it draws itself from top to bottom: [progress] 0 is
 * nothing and 1 is complete. The first node starts at its photo, and the last one stops there
 * unless the chain goes on ([hasLineBelow]).
 */
fun railSegments(height: Float, centerY: Float, isFirst: Boolean, hasLineBelow: Boolean, progress: Float): RailSegments {
    var top = 0f
    if (isFirst) {
        top = centerY
    }
    var bottom = centerY
    if (hasLineBelow) {
        bottom = height
    }
    val reached = top + (bottom - top) * progress.coerceIn(0f, 1f)
    return RailSegments(
        upperStart = top,
        upperEnd = minOf(reached, centerY),
        lowerStart = centerY,
        lowerEnd = maxOf(reached, centerY),
    )
}

/** Identifies a step across reloads; a step whose artist changed is a different node. */
fun stepKey(stepIndex: Int, step: HoleStep): String = "$stepIndex:${step.artist.id}"

/** The first step that has not grown in yet, or the step count when all have. */
fun firstUnrevealedStep(hole: Hole, revealedKeys: Set<String>): Int {
    val index = hole.steps.indices.firstOrNull { stepIndex -> stepKey(stepIndex, hole.steps[stepIndex]) !in revealedKeys }
    if (index == null) {
        return hole.steps.size
    }
    return index
}
