package dev.letsmoe.drift.ui.screens.recap

import dev.letsmoe.drift.core.model.RecapPeriod
import dev.letsmoe.drift.core.model.RecapTotals
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapFormatTest {
    private val english = Locale.ENGLISH

    @Test
    fun heroShowsHoursWithOneDecimal() {
        val time = heroTimeOf(45_000)
        assertEquals("hours", time.unit)
        assertEquals("12.5", formatHeroAmount(time.amount, time.decimals, english))
    }

    @Test
    fun heroDropsTheDecimalFromAHundredHours() {
        val time = heroTimeOf(100L * 3600 + 1800)
        assertEquals("101", formatHeroAmount(time.amount, time.decimals, english))
    }

    @Test
    fun heroShowsMinutesBelowAnHour() {
        val time = heroTimeOf(42 * 60L)
        assertEquals("minutes", time.unit)
        assertEquals("42", formatHeroAmount(time.amount, time.decimals, english))
    }

    @Test
    fun heroSaysMinuteInTheSingular() {
        assertEquals("minute", heroTimeOf(60).unit)
    }

    @Test
    fun heroOfNothingIsZeroMinutes() {
        val time = heroTimeOf(0)
        assertEquals("0", formatHeroAmount(time.amount, time.decimals, english))
        assertEquals("minutes", time.unit)
    }

    @Test
    fun listeningDurationsAreReadable() {
        assertEquals("0 min", formatListeningDuration(0))
        assertEquals("<1 min", formatListeningDuration(40))
        assertEquals("42 min", formatListeningDuration(42 * 60L + 59))
        assertEquals("2 hr", formatListeningDuration(2 * 3600L))
        assertEquals("2 hr 5 min", formatListeningDuration(2 * 3600L + 5 * 60))
    }

    @Test
    fun playCountsAreSingularOnce() {
        assertEquals("1 play", formatPlayCount(1))
        assertEquals("24 plays", formatPlayCount(24))
    }

    @Test
    fun changeUp() {
        val change = recapChange(current = 150, previous = 100, period = RecapPeriod.Week)
        assertEquals(ChangeDirection.Up, change.direction)
        assertEquals("50% more than last week", change.label)
    }

    @Test
    fun changeDown() {
        val change = recapChange(current = 75, previous = 100, period = RecapPeriod.Month)
        assertEquals(ChangeDirection.Down, change.direction)
        assertEquals("25% less than last month", change.label)
    }

    @Test
    fun changeThatRoundsToNothingIsTheSame() {
        val change = recapChange(current = 1001, previous = 1000, period = RecapPeriod.Year)
        assertEquals(ChangeDirection.Same, change.direction)
        assertEquals("Same as last year", change.label)
    }

    @Test
    fun changeWithoutAPreviousPeriodHasNothingToCompare() {
        val change = recapChange(current = 500, previous = 0, period = RecapPeriod.Week)
        assertEquals(ChangeDirection.Unknown, change.direction)
        assertEquals("No listening last week to compare to", change.label)
    }

    @Test
    fun changeOfNothingAtAllSaysNothing() {
        val change = recapChange(current = 0, previous = 0, period = RecapPeriod.Week)
        assertEquals(ChangeDirection.Unknown, change.direction)
        assertEquals("", change.label)
    }

    @Test
    fun aFewPlaysAreNotEnoughForARecap() {
        assertFalse(hasEnoughListening(RecapTotals(plays = MINIMUM_PLAYS_FOR_RECAP - 1)))
        assertTrue(hasEnoughListening(RecapTotals(plays = MINIMUM_PLAYS_FOR_RECAP)))
    }

    @Test
    fun listsShowFiveRowsUntilExpanded() {
        assertEquals(5, visibleRowCount(total = 10, isExpanded = false))
        assertEquals(10, visibleRowCount(total = 10, isExpanded = true))
        assertEquals(3, visibleRowCount(total = 3, isExpanded = false))
        assertEquals(0, visibleRowCount(total = 0, isExpanded = true))
    }

    @Test
    fun emptyMessagesNameThePeriodAndThePlaysSoFar() {
        assertTrue(emptyRecapMessage(RecapPeriod.Week, 0).startsWith("Nothing played this week"))
        assertTrue(emptyRecapMessage(RecapPeriod.Month, 1).startsWith("Only 1 play this month"))
        assertTrue(emptyRecapMessage(RecapPeriod.Year, 3).startsWith("Only 3 plays this year"))
    }

    @Test
    fun weekLabelsHandleMonthAndYearBoundaries() {
        assertEquals(
            "9 – 15 Mar",
            recapRangeLabel(RecapPeriod.Week, LocalDate.of(2026, 3, 9), LocalDate.of(2026, 3, 16), english),
        )
        assertEquals(
            "30 Mar – 5 Apr",
            recapRangeLabel(RecapPeriod.Week, LocalDate.of(2026, 3, 30), LocalDate.of(2026, 4, 6), english),
        )
        assertEquals(
            "29 Dec 2025 – 4 Jan 2026",
            recapRangeLabel(RecapPeriod.Week, LocalDate.of(2025, 12, 29), LocalDate.of(2026, 1, 5), english),
        )
    }

    @Test
    fun monthAndYearLabels() {
        assertEquals(
            "March 2026",
            recapRangeLabel(RecapPeriod.Month, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 4, 1), english),
        )
        assertEquals(
            "2026",
            recapRangeLabel(RecapPeriod.Year, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1), english),
        )
    }

    @Test
    fun localDateKeepsTheOffsetOfTheTimestamp() {
        assertEquals(LocalDate.of(2026, 3, 9), recapLocalDate("2026-03-09T00:00:00+01:00"))
        assertEquals(LocalDate.of(2026, 3, 9), recapLocalDate("2026-03-09T00:00:00Z"))
    }

    @Test
    fun dayLabelNamesTheWeekday() {
        assertEquals("Saturday 14 March", recapDayLabel(LocalDate.of(2026, 3, 14), english))
    }
}
