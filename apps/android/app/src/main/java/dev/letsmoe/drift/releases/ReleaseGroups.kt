package dev.letsmoe.drift.releases

import dev.letsmoe.drift.core.model.NewRelease
import java.time.Duration
import java.time.Instant

/** How long ago Drift first saw a release, in the three steps the releases page groups by. */
enum class ReleaseGroup(val label: String) {
    ThisWeek("This week"),
    ThisMonth("This month"),
    Earlier("Earlier"),
}

private const val DAYS_IN_WEEK = 7L
private const val DAYS_IN_MONTH = 30L

/** The releases of one [ReleaseGroup], newest first. */
data class ReleaseSection(val group: ReleaseGroup, val releases: List<NewRelease>)

fun firstSeenInstant(release: NewRelease): Instant = Instant.parse(release.firstSeenAt)

fun groupOf(release: NewRelease, now: Instant): ReleaseGroup {
    val age = Duration.between(firstSeenInstant(release), now)
    if (age <= Duration.ofDays(DAYS_IN_WEEK)) {
        return ReleaseGroup.ThisWeek
    }
    if (age <= Duration.ofDays(DAYS_IN_MONTH)) {
        return ReleaseGroup.ThisMonth
    }
    return ReleaseGroup.Earlier
}

/**
 * Splits [releases], which come newest first, into the sections of [ReleaseGroup] that have any,
 * in the order of the enum. A release first seen in the future counts as this week.
 */
fun groupReleases(releases: List<NewRelease>, now: Instant): List<ReleaseSection> {
    val byGroup = releases.groupBy { release -> groupOf(release, now) }
    return ReleaseGroup.entries
        .map { group -> ReleaseSection(group, byGroup[group].orEmpty()) }
        .filter { section -> section.releases.isNotEmpty() }
}

/** "Album" or "Single". */
fun releaseKindLabel(release: NewRelease): String {
    if (release.kind == "single") {
        return "Single"
    }
    return "Album"
}

/** "Artist • Single • 2026", leaving out what is not known. */
fun releaseSubtitle(release: NewRelease): String {
    val parts = mutableListOf<String>()
    if (release.artistName.isNotEmpty()) {
        parts.add(release.artistName)
    }
    parts.add(releaseKindLabel(release))
    if (release.year > 0) {
        parts.add(release.year.toString())
    }
    return parts.joinToString(" • ")
}

/** How many releases the Home row shows before "See all". */
const val HOME_ROW_LIMIT = 12

/** Unseen releases lead the Home row; the seen ones follow, each group newest first. */
fun homeRowReleases(releases: List<NewRelease>): List<NewRelease> {
    val (unseen, seen) = releases.partition { release -> !release.seen }
    return (unseen + seen).take(HOME_ROW_LIMIT)
}

/** Where the New releases row sits on Home. */
enum class HomeRowPlacement {
    /** Right under the recently played songs: there is something the user has not seen. */
    Top,

    /** After the recommendations: nothing new, the row is only a shortcut. */
    Lower,
}

fun homeRowPlacement(releases: List<NewRelease>): HomeRowPlacement {
    if (releases.any { release -> !release.seen }) {
        return HomeRowPlacement.Top
    }
    return HomeRowPlacement.Lower
}

fun unseenCountOf(releases: List<NewRelease>): Int = releases.count { release -> !release.seen }
