package dev.letsmoe.drift.home

import dev.letsmoe.drift.core.model.Artist
import dev.letsmoe.drift.core.model.JamNearby
import dev.letsmoe.drift.core.model.Recap
import dev.letsmoe.drift.core.model.RecapArtist
import dev.letsmoe.drift.core.model.RecapTotals
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLaunchpadTest {
    private val tuesday = LocalDate.of(2026, 12, 15)
    private val sunday = LocalDate.of(2026, 12, 13)
    private val artist = Artist(id = "UC1", name = "Nina")

    private fun facts(
        topArtist: Artist? = artist,
        hasListened: Boolean = true,
        nearbyJam: JamNearby? = null,
        isInJam: Boolean = false,
        today: LocalDate = tuesday,
    ) = LaunchFacts(
        topArtist = topArtist,
        hasListened = hasListened,
        weekListeningSeconds = 7_500,
        nearbyJam = nearbyJam,
        isInJam = isInJam,
        isHostingJam = false,
        today = today,
    )

    @Test
    fun aNewUserOnlyGetsTheJamCard() {
        val cards = launchCards(facts(topArtist = null, hasListened = false))

        assertEquals(listOf<LaunchCard>(LaunchCard.StartJam), cards)
    }

    @Test
    fun anOrdinaryDayEndsWithTheRecap() {
        val cards = launchCards(facts())

        assertEquals(
            listOf(
                LaunchCard.RabbitHole(artist),
                LaunchCard.EraRadio,
                LaunchCard.StartJam,
                LaunchCard.Recap(isEmphasised = false, weekListeningSeconds = 7_500),
            ),
            cards,
        )
    }

    @Test
    fun theRecapLeadsOnSundays() {
        val cards = launchCards(facts(today = sunday))

        assertEquals(LaunchCard.Recap(isEmphasised = true, weekListeningSeconds = 7_500), cards.first())
        assertEquals(1, cards.count { card -> card is LaunchCard.Recap })
    }

    @Test
    fun aNearbyJamComesBeforeEverythingElse() {
        val nearby = JamNearby(id = "n1", name = "Alex")

        val cards = launchCards(facts(nearbyJam = nearby, today = sunday))

        assertEquals(LaunchCard.JoinJam(nearby), cards.first())
        assertEquals(1, cards.count { card -> card is LaunchCard.StartJam || card is LaunchCard.JoinJam })
    }

    @Test
    fun aJamTheUserIsInReplacesTheOffers() {
        val cards = launchCards(facts(nearbyJam = JamNearby(id = "n1"), isInJam = true))

        assertTrue(cards.any { card -> card is LaunchCard.ActiveJam })
        assertFalse(cards.any { card -> card is LaunchCard.JoinJam || card == LaunchCard.StartJam })
    }

    @Test
    fun theRecapIsEmphasisedOnSundaysAndTheLastThreeDaysOfAMonth() {
        assertTrue(isRecapEmphasised(sunday))
        assertTrue(isRecapEmphasised(LocalDate.of(2026, 12, 29)))
        assertTrue(isRecapEmphasised(LocalDate.of(2026, 12, 31)))
        assertFalse(isRecapEmphasised(LocalDate.of(2026, 12, 28)))
        assertFalse(isRecapEmphasised(tuesday))
        assertFalse(isRecapEmphasised(LocalDate.of(2027, 2, 25)))
        assertTrue(isRecapEmphasised(LocalDate.of(2027, 2, 26)))
    }

    @Test
    fun cardsNameTheArtistAndTheHost() {
        assertEquals("Fall down a hole from Nina", launchCardText(LaunchCard.RabbitHole(artist)).title)

        val join = launchCardText(LaunchCard.JoinJam(JamNearby(id = "n1", name = "Alex")))

        assertEquals("Alex is hosting a jam nearby", join.title)
        assertEquals("Join", join.action)
        assertEquals("A jam is hosted nearby", launchCardText(LaunchCard.JoinJam(JamNearby(id = "n2"))).title)
    }

    @Test
    fun theRecapSubtitleShowsTheTimeListened() {
        assertEquals("2 h 5 min listened so far", recapSubtitle(7_500))
        assertEquals("12 min listened so far", recapSubtitle(720))
        assertEquals("Look back at what you played", recapSubtitle(20))
    }

    @Test
    fun theTopArtistIsTheFirstOneThatCanStartAHole() {
        val year = Recap(
            since = "",
            until = "",
            totals = RecapTotals(plays = 12),
            topArtists = listOf(RecapArtist(artist = Artist(name = "No ID")), RecapArtist(artist = artist)),
        )
        val week = Recap(since = "", until = "", totals = RecapTotals(listeningSeconds = 900))

        val summary = listeningSummaryOf(year, week)

        assertEquals(artist, summary.topArtist)
        assertTrue(summary.hasListened)
        assertEquals(900L, summary.weekListeningSeconds)
    }

    @Test
    fun withoutPlaysThereIsNoTopArtistAndNothingListened() {
        val empty = Recap(since = "", until = "")

        val summary = listeningSummaryOf(empty, empty)

        assertNull(summary.topArtist)
        assertFalse(summary.hasListened)
    }
}
