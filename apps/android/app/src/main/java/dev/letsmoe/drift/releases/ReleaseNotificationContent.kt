package dev.letsmoe.drift.releases

import dev.letsmoe.drift.core.model.NewRelease

private const val MAXIMUM_LINES = 5

/** What the one notification for a batch of new releases says. */
data class ReleaseNotificationContent(
    val title: String,
    val text: String,
    /** One line per release, for the expanded notification; at most five. */
    val lines: List<String>,
    /** The lines left out, so the expanded notification can say "+ 3 more". */
    val moreCount: Int,
)

/** The notification for [releases], which must not be empty. */
fun releaseNotificationContent(releases: List<NewRelease>): ReleaseNotificationContent {
    val shown = releases.take(MAXIMUM_LINES)
    return ReleaseNotificationContent(
        title = notificationTitle(releases),
        text = notificationText(releases),
        lines = shown.map { release -> releaseLine(release) },
        moreCount = releases.size - shown.size,
    )
}

private fun notificationTitle(releases: List<NewRelease>): String {
    if (releases.size == 1) {
        return "New ${releaseKindLabel(releases.first()).lowercase()} from ${releases.first().artistName}"
    }
    return "${releases.size} new releases"
}

private fun notificationText(releases: List<NewRelease>): String {
    if (releases.size == 1) {
        return releases.first().title
    }
    return "From ${artistNamesOf(releases)}"
}

/** "A", "A and B" or "A, B and 2 more", in the order the artists first appear. */
fun artistNamesOf(releases: List<NewRelease>): String {
    val names = releases.map { release -> release.artistName }.filter { name -> name.isNotEmpty() }.distinct()
    if (names.size <= 2) {
        return names.joinToString(" and ")
    }
    return "${names[0]}, ${names[1]} and ${names.size - 2} more"
}

private fun releaseLine(release: NewRelease): String {
    if (release.artistName.isEmpty()) {
        return release.title
    }
    return "${release.artistName} • ${release.title}"
}
