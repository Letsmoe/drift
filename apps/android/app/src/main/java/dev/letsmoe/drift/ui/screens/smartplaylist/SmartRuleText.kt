package dev.letsmoe.drift.ui.screens.smartplaylist

import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.SmartSort

private const val SECONDS_PER_MINUTE = 60

/** The text of a rule set with no conditions, which selects every song of the library. */
const val EVERY_SONG_TEXT = "Every song in your library"

/** One line for a rule set, e.g. "Liked · not played for 30 days"; "or" joins the conditions of an any-match. */
fun describeRules(rules: SmartRules, playlistNames: Map<String, String> = emptyMap()): String {
    if (rules.conditions.isEmpty()) {
        return EVERY_SONG_TEXT
    }
    var separator = " · "
    if (rules.match == SmartMatch.Any) {
        separator = " or "
    }
    val parts = rules.conditions.map { condition -> describeCondition(condition, playlistNames) }
    return parts.joinToString(separator).replaceFirstChar { first -> first.uppercase() }
}

/** A condition as a lower-case phrase, e.g. "played at least 5 times in the last 14 days". */
fun describeCondition(condition: SmartCondition, playlistNames: Map<String, String> = emptyMap()): String {
    val targetName = condition.target?.name.orEmpty()
    return when (condition.kind) {
        SmartConditionKind.Liked -> "liked"
        SmartConditionKind.NotPlayedForDays -> "not played for ${pluralDays(condition.days)}"
        SmartConditionKind.PlayedAtLeast -> "played at least ${pluralTimes(condition.count)}${withinDays(condition.days)}"
        SmartConditionKind.PlayedInLastDays -> "played ${lastDays(condition.days)}"
        SmartConditionKind.AddedInLastDays -> "added ${lastDays(condition.days)}"
        SmartConditionKind.ArtistIs -> "artist is $targetName"
        SmartConditionKind.ArtistIsNot -> "artist is not $targetName"
        SmartConditionKind.ArtistPlayedUnder ->
            "artist played under ${pluralTimes(condition.count)}${withinDays(condition.days)}"
        SmartConditionKind.AlbumIs -> "album is $targetName"
        SmartConditionKind.DurationUnder -> "shorter than ${formatConditionLength(condition.seconds)}"
        SmartConditionKind.DurationOver -> "longer than ${formatConditionLength(condition.seconds)}"
        SmartConditionKind.InPlaylist -> "in ${playlistPhrase(condition, playlistNames)}"
        SmartConditionKind.NotInPlaylist -> "not in ${playlistPhrase(condition, playlistNames)}"
    }
}

private fun playlistPhrase(condition: SmartCondition, playlistNames: Map<String, String>): String {
    val id = condition.target?.id.orEmpty()
    val name = playlistNames[id] ?: condition.target?.name.orEmpty()
    if (name.isEmpty()) {
        return "a playlist"
    }
    return "playlist $name"
}

/** "1 day" or "30 days". */
fun pluralDays(days: Int): String {
    if (days == 1) {
        return "1 day"
    }
    return "$days days"
}

private fun pluralTimes(count: Int): String {
    if (count == 1) {
        return "1 time"
    }
    return "$count times"
}

private fun lastDays(days: Int): String {
    if (days == 1) {
        return "in the last day"
    }
    return "in the last $days days"
}

// A window of 0 days means "ever" and adds nothing to the phrase.
private fun withinDays(days: Int): String {
    if (days <= 0) {
        return ""
    }
    return " ${lastDays(days)}"
}

/** "3 min" for whole minutes, otherwise "3:30". */
fun formatConditionLength(seconds: Int): String {
    if (seconds % SECONDS_PER_MINUTE == 0) {
        return "${seconds / SECONDS_PER_MINUTE} min"
    }
    return "%d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)
}

fun sortLabel(sort: SmartSort): String =
    when (sort) {
        SmartSort.MostPlayed -> "Most played"
        SmartSort.RecentlyPlayed -> "Recently played"
        SmartSort.RecentlyLiked -> "Recently liked"
        SmartSort.Random -> "Random"
        SmartSort.Title -> "Title"
    }

/** The name of a condition kind in the picker. */
fun conditionKindLabel(kind: SmartConditionKind): String =
    when (kind) {
        SmartConditionKind.Liked -> "Liked"
        SmartConditionKind.NotPlayedForDays -> "Not played for"
        SmartConditionKind.PlayedAtLeast -> "Played at least"
        SmartConditionKind.PlayedInLastDays -> "Played in the last"
        SmartConditionKind.AddedInLastDays -> "Added in the last"
        SmartConditionKind.ArtistIs -> "Artist is"
        SmartConditionKind.ArtistIsNot -> "Artist is not"
        SmartConditionKind.ArtistPlayedUnder -> "Artist played under"
        SmartConditionKind.AlbumIs -> "Album is"
        SmartConditionKind.DurationUnder -> "Shorter than"
        SmartConditionKind.DurationOver -> "Longer than"
        SmartConditionKind.InPlaylist -> "In playlist"
        SmartConditionKind.NotInPlaylist -> "Not in playlist"
    }
