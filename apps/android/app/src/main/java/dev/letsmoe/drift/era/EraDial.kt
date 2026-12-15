package dev.letsmoe.drift.era

import kotlin.math.abs

/**
 * The index in [itemCenters] closest to [targetCenter]; null for an empty list. Ties go to the
 * earlier item.
 */
fun nearestItemIndex(itemCenters: List<Int>, targetCenter: Int): Int? {
    var nearestIndex: Int? = null
    var nearestDistance = Int.MAX_VALUE
    for ((index, center) in itemCenters.withIndex()) {
        val distance = abs(center - targetCenter)
        if (distance < nearestDistance) {
            nearestDistance = distance
            nearestIndex = index
        }
    }
    return nearestIndex
}

/**
 * How much a card is the chosen one, 1 when it sits exactly on [targetCenter] and 0 once it is a
 * full [stride] (card width plus gap) or more away.
 */
fun centerFraction(itemCenter: Int, targetCenter: Int, stride: Int): Float {
    if (stride <= 0) {
        return 0f
    }
    val distance = abs(itemCenter - targetCenter)
    return (1f - distance.toFloat() / stride).coerceIn(0f, 1f)
}
