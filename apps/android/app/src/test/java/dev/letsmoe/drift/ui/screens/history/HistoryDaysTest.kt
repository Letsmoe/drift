package dev.letsmoe.drift.ui.screens.history

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.HistoryEntry
import dev.letsmoe.drift.core.model.Track
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryDaysTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 3, 11)

    private fun entry(playedAt: String, videoId: String = "v", playCount: Int = 1) = HistoryEntry(
        playId = playedAt.hashCode().toLong(),
        track = Track(videoId = videoId, title = "Title", artists = listOf(Artist(name = "Ada"))),
        playedAt = playedAt,
        playCount = playCount,
    )

    @Test
    fun groupsEntriesByLocalDay() {
        val entries = listOf(
            entry("2026-03-11T10:00:00.000Z", "a"),
            entry("2026-03-11T06:00:00.000Z", "b"),
            entry("2026-03-10T20:00:00.000Z", "c"),
        )
        val days = groupHistoryByDay(entries, berlin)
        assertEquals(listOf(LocalDate.of(2026, 3, 11), LocalDate.of(2026, 3, 10)), days.map { day -> day.date })
        assertEquals(listOf("a", "b"), days[0].entries.map { it.track.videoId })
        assertEquals(listOf("c"), days[1].entries.map { it.track.videoId })
    }

    @Test
    fun theLocalZoneDecidesWhereMidnightFalls() {
        // 23:30 UTC is already the next day in Berlin (UTC+1 in March).
        val entries = listOf(entry("2026-03-10T23:30:00.000Z"))
        val days = groupHistoryByDay(entries, berlin)
        assertEquals(LocalDate.of(2026, 3, 11), days.single().date)
    }

    @Test
    fun noEntriesMeansNoDays() {
        assertEquals(emptyList<HistoryDay>(), groupHistoryByDay(emptyList(), berlin))
    }

    @Test
    fun namesTodayAndYesterday() {
        assertEquals("Today", historyDayLabel(today, today, Locale.US))
        assertEquals("Yesterday", historyDayLabel(today.minusDays(1), today, Locale.US))
    }

    @Test
    fun namesTheRestOfThePastWeekByWeekday() {
        // 2026-03-11 is a Wednesday.
        assertEquals("Monday", historyDayLabel(today.minusDays(2), today, Locale.US))
        assertEquals("Thursday", historyDayLabel(today.minusDays(6), today, Locale.US))
    }

    @Test
    fun namesOlderDaysByDate() {
        assertEquals("March 4, 2026", historyDayLabel(today.minusDays(7), today, Locale.US))
        assertEquals("December 31, 2025", historyDayLabel(LocalDate.of(2025, 12, 31), today, Locale.US))
    }

    @Test
    fun aDayAheadOfTodayReadsAsToday() {
        assertEquals("Today", historyDayLabel(today.plusDays(1), today, Locale.US))
    }

    @Test
    fun subtitleHasArtistAndTime() {
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        val subtitle = historyEntrySubtitle(entry("2026-03-11T10:05:00.000Z"), berlin, formatter)
        assertEquals("Ada • 11:05", subtitle)
    }

    @Test
    fun subtitleCountsRepeatedPlays() {
        val formatter = DateTimeFormatter.ofPattern("HH:mm")
        val subtitle = historyEntrySubtitle(entry("2026-03-11T10:05:00.000Z", playCount = 3), berlin, formatter)
        assertEquals("Ada • 11:05 • 3 plays", subtitle)
    }
}
