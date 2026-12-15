package dev.letsmoe.drift.home

import dev.letsmoe.drift.core.model.Daypart
import java.time.LocalTime

private const val MORNING_START_HOUR = 5
private const val DAY_START_HOUR = 11
private const val EVENING_START_HOUR = 17
private const val NIGHT_START_HOUR = 22

/**
 * A mood chip on Home. [themes] are the colour themes the core names for the phrase
 * (see `vibeColors`), so the chip is tinted before the core has read anything.
 */
data class HomeMood(
    val phrase: String,
    val themes: List<String>,
    val dayparts: Set<Daypart>,
)

private val AllDayparts = Daypart.entries.toSet()

private val Moods = listOf(
    HomeMood("rainy sunday", listOf("rain", "calm"), setOf(Daypart.Day, Daypart.Evening, Daypart.Night)),
    HomeMood("late night drive", listOf("night", "drive"), setOf(Daypart.Evening, Daypart.Night)),
    HomeMood("focus", listOf("focus"), setOf(Daypart.Morning, Daypart.Day)),
    HomeMood("sunny morning", listOf("morning"), setOf(Daypart.Morning)),
    HomeMood("workout", listOf("workout"), setOf(Daypart.Morning, Daypart.Day, Daypart.Evening)),
    HomeMood("happy", listOf("happy"), setOf(Daypart.Morning, Daypart.Day)),
    HomeMood("sunset drive", listOf("sunset", "drive"), setOf(Daypart.Evening)),
    HomeMood("cozy autumn", listOf("autumn"), setOf(Daypart.Day, Daypart.Evening)),
    HomeMood("dreamy", listOf("dream"), setOf(Daypart.Night)),
    HomeMood("romantic", listOf("love"), setOf(Daypart.Evening, Daypart.Night)),
    HomeMood("party", listOf("party"), setOf(Daypart.Evening, Daypart.Night)),
    HomeMood("sad", listOf("sad"), setOf(Daypart.Evening, Daypart.Night)),
    HomeMood("nostalgic", listOf("nostalgia"), AllDayparts),
)

/** The moods for the part of the day, the ones that fit it first and the rest after, in a stable order. */
fun homeMoods(daypart: Daypart): List<HomeMood> {
    val fitting = Moods.filter { mood -> daypart in mood.dayparts }
    val others = Moods.filter { mood -> daypart !in mood.dayparts }
    return fitting + others
}

/** The part of the local day an hour belongs to; the same boundaries as the core's `DaypartAt`. */
fun daypartOf(time: LocalTime): Daypart {
    val hour = time.hour
    if (hour >= NIGHT_START_HOUR || hour < MORNING_START_HOUR) {
        return Daypart.Night
    }
    if (hour < DAY_START_HOUR) {
        return Daypart.Morning
    }
    if (hour < EVENING_START_HOUR) {
        return Daypart.Day
    }
    return Daypart.Evening
}
