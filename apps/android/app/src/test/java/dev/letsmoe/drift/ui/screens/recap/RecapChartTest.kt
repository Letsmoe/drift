package dev.letsmoe.drift.ui.screens.recap

import dev.letsmoe.drift.core.model.RecapDay
import dev.letsmoe.drift.core.model.RecapPeriod
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapChartTest {
    private val english = Locale.ENGLISH

    private fun day(date: String, seconds: Long) = RecapDay(date = date, listeningSeconds = seconds, plays = 1)

    private val week = LocalDate.of(2026, 3, 9)

    @Test
    fun aWeekHasSevenDayBarsFilledFromTheDays() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = listOf(day("2026-03-09", 600), day("2026-03-11", 1800)),
            today = LocalDate.of(2026, 3, 15),
            locale = english,
        )
        assertEquals(7, buckets.size)
        assertEquals(listOf(600L, 0L, 1800L, 0L, 0L, 0L, 0L), buckets.map { bucket -> bucket.seconds })
        assertEquals(listOf("M", "T", "W", "T", "F", "S", "S"), buckets.map { bucket -> bucket.label })
        assertEquals("Mon 9 Mar", buckets[0].title)
    }

    @Test
    fun daysAfterTodayAreFuture() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = emptyList(),
            today = LocalDate.of(2026, 3, 11),
            locale = english,
        )
        assertEquals(listOf(false, false, false, true, true, true, true), buckets.map { bucket -> bucket.isFuture })
    }

    @Test
    fun aMonthHasABarPerDayAndLabelsEverySeventhDay() {
        val buckets = buildChartBuckets(
            RecapPeriod.Month,
            since = LocalDate.of(2026, 2, 1),
            untilExclusive = LocalDate.of(2026, 3, 1),
            days = emptyList(),
            today = LocalDate.of(2026, 3, 15),
            locale = english,
        )
        assertEquals(28, buckets.size)
        val labelled = buckets.filter { bucket -> bucket.label.isNotEmpty() }.map { bucket -> bucket.label }
        assertEquals(listOf("1", "8", "15", "22"), labelled)
    }

    @Test
    fun aYearHasAMonthlyBarThatSumsItsDays() {
        val buckets = buildChartBuckets(
            RecapPeriod.Year,
            since = LocalDate.of(2026, 1, 1),
            untilExclusive = LocalDate.of(2027, 1, 1),
            days = listOf(day("2026-01-05", 100), day("2026-01-31", 200), day("2026-02-01", 50)),
            today = LocalDate.of(2026, 3, 11),
            locale = english,
        )
        assertEquals(12, buckets.size)
        assertEquals(300L, buckets[0].seconds)
        assertEquals(50L, buckets[1].seconds)
        assertEquals("J", buckets[0].label)
        assertEquals("January", buckets[0].title)
        assertFalse(buckets[2].isFuture)
        assertTrue(buckets[3].isFuture)
    }

    @Test
    fun barsAreRelativeToTheTallest() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = listOf(day("2026-03-09", 100), day("2026-03-10", 400)),
            today = LocalDate.of(2026, 3, 15),
            locale = english,
        )
        val fractions = barFractions(buckets)
        assertEquals(0.25f, fractions[0], 0.0001f)
        assertEquals(1f, fractions[1], 0.0001f)
        assertEquals(0f, fractions[2], 0.0001f)
        assertEquals(1, peakBucketIndex(buckets))
    }

    @Test
    fun withoutListeningThereIsNoPeakAndNoHeight() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = emptyList(),
            today = LocalDate.of(2026, 3, 15),
            locale = english,
        )
        assertNull(peakBucketIndex(buckets))
        assertTrue(barFractions(buckets).all { fraction -> fraction == 0f })
    }

    @Test
    fun theFirstOfTwoEqualBarsIsThePeak() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = listOf(day("2026-03-10", 300), day("2026-03-12", 300)),
            today = LocalDate.of(2026, 3, 15),
            locale = english,
        )
        assertEquals(1, peakBucketIndex(buckets))
    }

    @Test
    fun captionsNameTheDayAndTheTime() {
        val buckets = buildChartBuckets(
            RecapPeriod.Week,
            since = week,
            untilExclusive = week.plusDays(7),
            days = listOf(day("2026-03-09", 4800)),
            today = LocalDate.of(2026, 3, 10),
            locale = english,
        )
        assertEquals("Mon 9 Mar • 1 hr 20 min", chartCaption(buckets[0]))
        assertEquals("Tue 10 Mar • No listening", chartCaption(buckets[1]))
        assertEquals("Wed 11 Mar", chartCaption(buckets[2]))
    }

    @Test
    fun barsRevealOneAfterTheOther() {
        assertEquals(0f, barRevealProgress(overall = 0f, index = 0, count = 7), 0.0001f)
        assertEquals(1f, barRevealProgress(overall = 1f, index = 6, count = 7), 0.0001f)
        // Halfway through, the first bar is done and the last one has not started.
        assertEquals(1f, barRevealProgress(overall = 0.5f, index = 0, count = 7), 0.0001f)
        assertEquals(0f, barRevealProgress(overall = 0.5f, index = 6, count = 7), 0.0001f)
        val earlier = barRevealProgress(overall = 0.6f, index = 1, count = 7)
        val later = barRevealProgress(overall = 0.6f, index = 4, count = 7)
        assertTrue(earlier > later)
    }

    @Test
    fun aSingleBarFollowsTheAnimation() {
        assertEquals(0.4f, barRevealProgress(overall = 0.4f, index = 0, count = 1), 0.0001f)
    }

    @Test
    fun aTapSelectsTheBarUnderIt() {
        assertEquals(0, bucketIndexAt(x = 10f, width = 700f, count = 7))
        assertEquals(3, bucketIndexAt(x = 350f, width = 700f, count = 7))
        assertEquals(6, bucketIndexAt(x = 699f, width = 700f, count = 7))
    }

    @Test
    fun aTapOutsideTheChartSnapsToTheNearestBar() {
        assertEquals(0, bucketIndexAt(x = -20f, width = 700f, count = 7))
        assertEquals(6, bucketIndexAt(x = 900f, width = 700f, count = 7))
        assertEquals(0, bucketIndexAt(x = 5f, width = 0f, count = 7))
    }

    @Test
    fun rowsAreSizedAgainstTheTopRow() {
        assertEquals(0.5f, shareOfTop(50, 100), 0.0001f)
        assertEquals(1f, shareOfTop(100, 100), 0.0001f)
        assertEquals(0f, shareOfTop(50, 0), 0.0001f)
    }
}
