package dev.letsmoe.drift.ui.screens.recap

import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.core.model.RecapTotals
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SECONDS_PER_MINUTE = 60
private const val SECONDS_PER_HOUR = 3600
private const val MINUTES_PER_HOUR = 60
private const val DECIMALS_BELOW_HUNDRED_HOURS = 1
private const val HUNDRED_HOURS = 100.0
private const val PERCENT = 100.0

/** Fewer plays than this and a recap would only show a handful of rows; the empty state is shown instead. */
const val MINIMUM_PLAYS_FOR_RECAP = 5

val RecapPeriod.title: String
    get() = when (this) {
        RecapPeriod.Week -> "Week"
        RecapPeriod.Month -> "Month"
        RecapPeriod.Year -> "Year"
    }

/** "this week", for sentences. */
val RecapPeriod.thisLabel: String
    get() = "this ${name.lowercase()}"

/** "last week", for the comparison. */
val RecapPeriod.lastLabel: String
    get() = "last ${name.lowercase()}"

/** The big number of the hero: hours, or minutes while less than an hour was listened to. */
data class HeroTime(val amount: Double, val unit: String, val decimals: Int)

fun heroTimeOf(listeningSeconds: Long): HeroTime {
    if (listeningSeconds < SECONDS_PER_HOUR) {
        val minutes = listeningSeconds.toDouble() / SECONDS_PER_MINUTE
        var unit = "minutes"
        if (minutes.roundToInt() == 1) {
            unit = "minute"
        }
        return HeroTime(amount = minutes, unit = unit, decimals = 0)
    }
    val hours = listeningSeconds.toDouble() / SECONDS_PER_HOUR
    var decimals = DECIMALS_BELOW_HUNDRED_HOURS
    if (hours >= HUNDRED_HOURS) {
        decimals = 0
    }
    return HeroTime(amount = hours, unit = "hours", decimals = decimals)
}

/** [amount] with the hero's decimals, e.g. "12.4" or "37". */
fun formatHeroAmount(amount: Double, decimals: Int, locale: Locale = Locale.getDefault()): String =
    String.format(locale, "%.${decimals}f", amount)

/** "42 min" or "2 hr 5 min"; "<1 min" for a few seconds and "0 min" for none. */
fun formatListeningDuration(listeningSeconds: Long): String {
    if (listeningSeconds <= 0) {
        return "0 min"
    }
    if (listeningSeconds < SECONDS_PER_MINUTE) {
        return "<1 min"
    }
    val totalMinutes = (listeningSeconds / SECONDS_PER_MINUTE).toInt()
    if (totalMinutes < MINUTES_PER_HOUR) {
        return "$totalMinutes min"
    }
    val hours = totalMinutes / MINUTES_PER_HOUR
    val minutes = totalMinutes % MINUTES_PER_HOUR
    if (minutes == 0) {
        return "$hours hr"
    }
    return "$hours hr $minutes min"
}

fun formatPlayCount(count: Int): String {
    if (count == 1) {
        return "1 play"
    }
    return "$count plays"
}

enum class ChangeDirection { Up, Down, Same, Unknown }

/** How this period compares to the one before: [direction] picks the icon and tone, [label] is the sentence. */
data class RecapChange(val direction: ChangeDirection, val label: String)

fun recapChange(current: Long, previous: Long, period: RecapPeriod): RecapChange {
    if (previous <= 0 && current <= 0) {
        return RecapChange(ChangeDirection.Unknown, "")
    }
    if (previous <= 0) {
        return RecapChange(ChangeDirection.Unknown, "No listening ${period.lastLabel} to compare to")
    }
    val percent = ((current - previous) * PERCENT / previous).roundToInt()
    if (percent == 0) {
        return RecapChange(ChangeDirection.Same, "Same as ${period.lastLabel}")
    }
    if (percent > 0) {
        return RecapChange(ChangeDirection.Up, "$percent% more than ${period.lastLabel}")
    }
    return RecapChange(ChangeDirection.Down, "${abs(percent)}% less than ${period.lastLabel}")
}

/** Rows of a top list shown before "Show more". */
const val COLLAPSED_ROW_COUNT = 5

/** How many of [total] rows a top list shows; all of them once [isExpanded]. */
fun visibleRowCount(total: Int, isExpanded: Boolean): Int {
    if (isExpanded) {
        return total
    }
    return minOf(total, COLLAPSED_ROW_COUNT)
}

/** True when there is enough to show; below that the empty state explains how to get a recap. */
fun hasEnoughListening(totals: RecapTotals): Boolean = totals.plays >= MINIMUM_PLAYS_FOR_RECAP

fun emptyRecapMessage(period: RecapPeriod, plays: Int): String {
    if (plays <= 0) {
        return "Nothing played ${period.thisLabel} yet. Listen to some music and your recap will build up here."
    }
    return "Only ${formatPlayCount(plays)} ${period.thisLabel} so far. " +
        "Listen to a few more songs and your recap will fill in."
}

/** The local date of an RFC 3339 timestamp, in the offset it was written with. */
fun recapLocalDate(timestamp: String): LocalDate = OffsetDateTime.parse(timestamp).toLocalDate()

/**
 * "9 – 15 Mar" for a week, "March 2026" for a month and "2026" for a year. [untilExclusive] is
 * the first day after the period, as the core reports it.
 */
fun recapRangeLabel(period: RecapPeriod, since: LocalDate, untilExclusive: LocalDate, locale: Locale): String {
    if (period == RecapPeriod.Year) {
        return since.year.toString()
    }
    if (period == RecapPeriod.Month) {
        return DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(since)
    }
    val last = untilExclusive.minusDays(1)
    if (since.year != last.year) {
        val withYear = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
        return "${withYear.format(since)} – ${withYear.format(last)}"
    }
    if (since.month != last.month) {
        val withMonth = DateTimeFormatter.ofPattern("d MMM", locale)
        return "${withMonth.format(since)} – ${withMonth.format(last)}"
    }
    return "${since.dayOfMonth} – ${DateTimeFormatter.ofPattern("d MMM", locale).format(last)}"
}

/** "Saturday 14 March" for the busiest day line. */
fun recapDayLabel(date: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(date)
