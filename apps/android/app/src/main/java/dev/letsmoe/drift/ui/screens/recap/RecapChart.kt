package dev.letsmoe.drift.ui.screens.recap

import dev.letsmoe.drift.core.model.RecapDay
import dev.letsmoe.drift.core.model.RecapPeriod
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Days between the numbers shown under a month's bars. */
private const val MONTH_LABEL_INTERVAL = 7

/**
 * One bar of the listening chart: a day (weeks and months) or a month (years). [label] sits under
 * the bar and may be empty, [title] names the bar when it is selected.
 */
data class ChartBucket(
    val start: LocalDate,
    val seconds: Long,
    val isFuture: Boolean,
    val label: String,
    val title: String,
)

/**
 * Splits a period into chart bars and fills them from [days] (the days with listening). A week
 * and a month get one bar per day, a year one per month. Bars that begin after [today] are marked
 * as future, so a running period shows what is still to come.
 */
fun buildChartBuckets(
    period: RecapPeriod,
    since: LocalDate,
    untilExclusive: LocalDate,
    days: List<RecapDay>,
    today: LocalDate,
    locale: Locale,
): List<ChartBucket> {
    val secondsByDate = days.associate { day -> LocalDate.parse(day.date) to day.listeningSeconds }
    if (period == RecapPeriod.Year) {
        return monthBuckets(since, untilExclusive, secondsByDate, today, locale)
    }
    return dayBuckets(period, since, untilExclusive, secondsByDate, today, locale)
}

private fun dayBuckets(
    period: RecapPeriod,
    since: LocalDate,
    untilExclusive: LocalDate,
    secondsByDate: Map<LocalDate, Long>,
    today: LocalDate,
    locale: Locale,
): List<ChartBucket> {
    val titleFormatter = DateTimeFormatter.ofPattern("EEE d MMM", locale)
    val buckets = mutableListOf<ChartBucket>()
    var date = since
    while (date.isBefore(untilExclusive)) {
        buckets.add(
            ChartBucket(
                start = date,
                seconds = secondsByDate.getOrDefault(date, 0L),
                isFuture = date.isAfter(today),
                label = dayLabel(period, date, locale),
                title = titleFormatter.format(date),
            ),
        )
        date = date.plusDays(1)
    }
    return buckets
}

private fun dayLabel(period: RecapPeriod, date: LocalDate, locale: Locale): String {
    if (period == RecapPeriod.Week) {
        return date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
    }
    if ((date.dayOfMonth - 1) % MONTH_LABEL_INTERVAL == 0) {
        return date.dayOfMonth.toString()
    }
    return ""
}

private fun monthBuckets(
    since: LocalDate,
    untilExclusive: LocalDate,
    secondsByDate: Map<LocalDate, Long>,
    today: LocalDate,
    locale: Locale,
): List<ChartBucket> {
    val buckets = mutableListOf<ChartBucket>()
    var monthStart = since
    while (monthStart.isBefore(untilExclusive)) {
        val nextMonth = monthStart.plusMonths(1)
        val seconds = secondsByDate.filterKeys { date -> !date.isBefore(monthStart) && date.isBefore(nextMonth) }
            .values.sum()
        buckets.add(
            ChartBucket(
                start = monthStart,
                seconds = seconds,
                isFuture = monthStart.isAfter(today),
                label = monthStart.month.getDisplayName(TextStyle.NARROW, locale),
                title = monthStart.month.getDisplayName(TextStyle.FULL, locale),
            ),
        )
        monthStart = nextMonth
    }
    return buckets
}

/** Each bar's height as a share of the tallest one; all zero when nothing was listened to. */
fun barFractions(buckets: List<ChartBucket>): List<Float> {
    val tallest = buckets.maxOfOrNull { bucket -> bucket.seconds } ?: 0
    if (tallest <= 0) {
        return buckets.map { 0f }
    }
    return buckets.map { bucket -> bucket.seconds.toFloat() / tallest }
}

/** The index of the tallest bar, the first one on a tie; null when nothing was listened to. */
fun peakBucketIndex(buckets: List<ChartBucket>): Int? {
    var peakIndex: Int? = null
    var peakSeconds = 0L
    buckets.forEachIndexed { index, bucket ->
        if (bucket.seconds > peakSeconds) {
            peakSeconds = bucket.seconds
            peakIndex = index
        }
    }
    return peakIndex
}

/** "Sat 14 Mar • 1 hr 20 min", the line shown for the selected bar. */
fun chartCaption(bucket: ChartBucket): String {
    if (bucket.isFuture) {
        return bucket.title
    }
    if (bucket.seconds <= 0) {
        return "${bucket.title} • No listening"
    }
    return "${bucket.title} • ${formatListeningDuration(bucket.seconds)}"
}

/**
 * How far bar [index] of [count] has grown when the whole animation is at [overall] (0 to 1).
 * Bars start one after the other: the delay between the first and the last one is [stagger] of
 * the animation, and each bar grows over the remaining time.
 */
fun barRevealProgress(overall: Float, index: Int, count: Int, stagger: Float = 0.5f): Float {
    if (count <= 1) {
        return overall.coerceIn(0f, 1f)
    }
    val delay = stagger * index / (count - 1)
    return ((overall - delay) / (1f - stagger)).coerceIn(0f, 1f)
}

/** The bar under a tap at [x] in a chart [width] wide with [count] equal slots; taps outside snap to the nearest bar. */
fun bucketIndexAt(x: Float, width: Float, count: Int): Int {
    if (count <= 0 || width <= 0f) {
        return 0
    }
    val index = (x / width * count).toInt()
    return index.coerceIn(0, count - 1)
}

/** A row's bar relative to the top row of its list; 0 when the top row has no time. */
fun shareOfTop(seconds: Long, topSeconds: Long): Float {
    if (topSeconds <= 0) {
        return 0f
    }
    return (seconds.toFloat() / topSeconds).coerceIn(0f, 1f)
}
