package dev.letsmoe.drift.home

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.JamNearby
import dev.letsmoe.drift.core.model.Recap
import java.time.DayOfWeek
import java.time.LocalDate

private const val RECAP_LAST_DAYS = 3
private const val SECONDS_PER_MINUTE = 60L
private const val MINUTES_PER_HOUR = 60L

/** What Home can start for the user; each one is a card in the "Start something" row. */
sealed interface LaunchCard {
    /** A stable key for the lazy row, so cards slide when others come and go. */
    val key: String

    /** A chain of related artists, starting at the user's strongest artist. */
    data class RabbitHole(val artist: Artist) : LaunchCard {
        override val key = "rabbit-hole"
    }

    /** The genre and decade picker. */
    data object EraRadio : LaunchCard {
        override val key = "era-radio"
    }

    data object StartJam : LaunchCard {
        override val key = "jam"
    }

    /** A jam someone hosts on the local network, found earlier. */
    data class JoinJam(val nearby: JamNearby) : LaunchCard {
        override val key = "jam"
    }

    /** The user is in a jam already; the card leads back to it. */
    data class ActiveJam(val isHosting: Boolean) : LaunchCard {
        override val key = "jam"
    }

    /** The week in music; [isEmphasised] on the days when a look back fits. */
    data class Recap(val isEmphasised: Boolean, val weekListeningSeconds: Long) : LaunchCard {
        override val key = "recap"
    }
}

/** What the cards are chosen from. Anything the user has no data for is null, zero or false. */
data class LaunchFacts(
    val topArtist: Artist?,
    val hasListened: Boolean,
    val weekListeningSeconds: Long,
    val nearbyJam: JamNearby?,
    val isInJam: Boolean,
    val isHostingJam: Boolean,
    val today: LocalDate,
)

/** What the user's listening says about them: the strongest artist and how much they listened this week. */
data class ListeningSummary(
    val topArtist: Artist?,
    val hasListened: Boolean,
    val weekListeningSeconds: Long,
) {
    companion object {
        val Empty = ListeningSummary(topArtist = null, hasListened = false, weekListeningSeconds = 0)
    }
}

/**
 * Reads the year's recap for the strongest artist (one with an ID, which a rabbit hole needs) and
 * whether there is any listening at all, and the week's recap for the time listened.
 */
fun listeningSummaryOf(yearRecap: Recap, weekRecap: Recap): ListeningSummary {
    val topArtist = yearRecap.topArtists
        .map { recapArtist -> recapArtist.artist }
        .firstOrNull { artist -> artist.id.isNotBlank() && artist.name.isNotBlank() }
    return ListeningSummary(
        topArtist = topArtist,
        hasListened = yearRecap.totals.plays > 0,
        weekListeningSeconds = weekRecap.totals.listeningSeconds,
    )
}

/** Sundays, and the last three days of a month: when a recap is worth leading with. */
fun isRecapEmphasised(today: LocalDate): Boolean {
    if (today.dayOfWeek == DayOfWeek.SUNDAY) {
        return true
    }
    return today.dayOfMonth > today.lengthOfMonth() - RECAP_LAST_DAYS
}

/**
 * The cards for [facts], in order. A jam to join comes first, then the recap when it is emphasised;
 * otherwise the recap closes the row. Cards that need listening history are left out of a new
 * user's row.
 */
fun launchCards(facts: LaunchFacts): List<LaunchCard> {
    val cards = mutableListOf<LaunchCard>()
    val jamCard = jamCardOf(facts)
    val recapCard = recapCardOf(facts)
    if (jamCard is LaunchCard.JoinJam) {
        cards.add(jamCard)
    }
    if (recapCard != null && recapCard.isEmphasised) {
        cards.add(recapCard)
    }
    if (facts.topArtist != null) {
        cards.add(LaunchCard.RabbitHole(facts.topArtist))
    }
    if (facts.hasListened) {
        cards.add(LaunchCard.EraRadio)
    }
    if (jamCard != null && jamCard !is LaunchCard.JoinJam) {
        cards.add(jamCard)
    }
    if (recapCard != null && !recapCard.isEmphasised) {
        cards.add(recapCard)
    }
    return cards
}

private fun jamCardOf(facts: LaunchFacts): LaunchCard? {
    if (facts.isInJam) {
        return LaunchCard.ActiveJam(isHosting = facts.isHostingJam)
    }
    val nearby = facts.nearbyJam
    if (nearby != null) {
        return LaunchCard.JoinJam(nearby)
    }
    return LaunchCard.StartJam
}

private fun recapCardOf(facts: LaunchFacts): LaunchCard.Recap? {
    if (!facts.hasListened) {
        return null
    }
    return LaunchCard.Recap(
        isEmphasised = isRecapEmphasised(facts.today),
        weekListeningSeconds = facts.weekListeningSeconds,
    )
}

/** What a card says: a [title] and a short [subtitle]; [action] is the label of a card that asks for a decision. */
data class LaunchCardText(val title: String, val subtitle: String, val action: String = "")

fun launchCardText(card: LaunchCard): LaunchCardText {
    return when (card) {
        is LaunchCard.RabbitHole -> LaunchCardText(
            title = "Fall down a hole from ${card.artist.name}",
            subtitle = "Artist after artist, each one a step further out",
        )
        LaunchCard.EraRadio -> LaunchCardText(
            title = "Era radio",
            subtitle = "Pick a decade and a sound",
        )
        LaunchCard.StartJam -> LaunchCardText(
            title = "Start a jam",
            subtitle = "Friends in the room add songs to one queue",
        )
        is LaunchCard.JoinJam -> LaunchCardText(
            title = joinJamTitle(card.nearby),
            subtitle = "On your network right now",
            action = "Join",
        )
        is LaunchCard.ActiveJam -> activeJamText(card)
        is LaunchCard.Recap -> LaunchCardText(
            title = "Your week in music",
            subtitle = recapSubtitle(card.weekListeningSeconds),
        )
    }
}

private fun joinJamTitle(nearby: JamNearby): String {
    val name = nearby.name.trim()
    if (name.isEmpty()) {
        return "A jam is hosted nearby"
    }
    return "$name is hosting a jam nearby"
}

private fun activeJamText(card: LaunchCard.ActiveJam): LaunchCardText {
    if (card.isHosting) {
        return LaunchCardText(title = "Your jam is on", subtitle = "See who joined and what is queued")
    }
    return LaunchCardText(title = "You are in a jam", subtitle = "Back to the shared queue")
}

/** "3 h 12 min listened so far", or an invitation when the week is still empty. */
fun recapSubtitle(weekListeningSeconds: Long): String {
    val totalMinutes = weekListeningSeconds / SECONDS_PER_MINUTE
    if (totalMinutes <= 0) {
        return "Look back at what you played"
    }
    val hours = totalMinutes / MINUTES_PER_HOUR
    val minutes = totalMinutes % MINUTES_PER_HOUR
    if (hours == 0L) {
        return "$minutes min listened so far"
    }
    return "$hours h $minutes min listened so far"
}
