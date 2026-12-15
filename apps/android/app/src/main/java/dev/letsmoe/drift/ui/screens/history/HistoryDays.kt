package dev.letsmoe.drift.ui.screens.history

import dev.letsmoe.drift.core.model.HistoryEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The history entries played on one calendar day, newest first. */
data class HistoryDay(val date: LocalDate, val entries: List<HistoryEntry>)

/** Days back from today that are named by their weekday; older days are named by their date. */
private const val WEEKDAY_NAMED_DAYS = 6L

/** The moment the entry's newest play began. */
fun playedInstant(entry: HistoryEntry): Instant = Instant.parse(entry.playedAt)

/**
 * Splits [entries], which are ordered newest first, into one group per local calendar day of
 * [zone]. Entries of the same day stay together even when they arrive in separate pages.
 */
fun groupHistoryByDay(entries: List<HistoryEntry>, zone: ZoneId): List<HistoryDay> {
    val days = mutableListOf<HistoryDay>()
    var currentDate: LocalDate? = null
    var currentEntries = mutableListOf<HistoryEntry>()
    for (entry in entries) {
        val date = playedInstant(entry).atZone(zone).toLocalDate()
        if (date != currentDate) {
            currentDate?.let { finished -> days.add(HistoryDay(finished, currentEntries)) }
            currentDate = date
            currentEntries = mutableListOf()
        }
        currentEntries.add(entry)
    }
    currentDate?.let { finished -> days.add(HistoryDay(finished, currentEntries)) }
    return days
}

/** "Today", "Yesterday", the weekday for the rest of the past week, then the full date. */
fun historyDayLabel(date: LocalDate, today: LocalDate, locale: Locale): String {
    val daysAgo = ChronoUnit.DAYS.between(date, today)
    if (daysAgo <= 0) {
        return "Today"
    }
    if (daysAgo == 1L) {
        return "Yesterday"
    }
    if (daysAgo <= WEEKDAY_NAMED_DAYS) {
        return date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    }
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(date)
}

/** "Artist • 14:32", plus "• 3 plays" when the entry stands for repeated plays. */
fun historyEntrySubtitle(entry: HistoryEntry, zone: ZoneId, timeFormatter: DateTimeFormatter): String {
    val parts = mutableListOf<String>()
    if (entry.track.artistNames.isNotEmpty()) {
        parts.add(entry.track.artistNames)
    }
    parts.add(timeFormatter.format(playedInstant(entry).atZone(zone)))
    if (entry.playCount > 1) {
        parts.add("${entry.playCount} plays")
    }
    return parts.joinToString(" • ")
}
