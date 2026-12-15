package dev.letsmoe.drift.era

import dev.letsmoe.drift.ui.player.contextLabel
import dev.letsmoe.drift.ui.screens.era.enterDelayMillis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EraModelTest {
    @Test
    fun decadesAreNamedTheWayPeopleSayThem() {
        assertEquals("60s", eraLabel(1960))
        assertEquals("80s", eraLabel(1980))
        assertEquals("2000s", eraLabel(2000))
        assertEquals("2020s", eraLabel(2020))
    }

    @Test
    fun genreDecadesRunFromTheFiftiesToTheCurrentDecade() {
        val decades = genreDecades(currentYear = 2026)

        assertEquals(1950, decades.first())
        assertEquals(2020, decades.last())
        assertEquals(8, decades.size)
        assertEquals(listOf(1950, 1960), genreDecades(currentYear = 1969))
    }

    @Test
    fun anEraContextIsReadBackWithItsSeed() {
        val context = parseEraContext("era:1980:artist:UC123")

        assertEquals(EraContext(decade = 1980, seedKind = "artist", seed = "UC123"), context)
    }

    @Test
    fun aGenreSeedMayHoldColons() {
        val context = parseEraContext("era:1990:genre:Hip hop: old school")

        assertEquals("Hip hop: old school", context?.seed)
    }

    @Test
    fun otherContextsAreNotEraContexts() {
        assertNull(parseEraContext("album:MPREb_x"))
        assertNull(parseEraContext("era:soon:artist:x"))
        assertNull(parseEraContext("era:1980"))
        assertNull(eraContextLabel("hole:abc"))
    }

    @Test
    fun theNowPlayingContextNamesTheEra() {
        assertEquals("Era radio · 80s", eraContextLabel("era:1980:artist:UC123"))
        assertEquals("Era radio · 2000s", contextLabel("era:2000:genre:Rock"))
        assertEquals("Album", contextLabel("album:x"))
    }

    @Test
    fun theQueueSaysWhichEraRadioPlays() {
        assertEquals(1980, playingEraDecade("era:1980:artist:UC1", EraSeedKind.Artist, "UC1"))
        assertEquals(1970, playingEraDecade("era:1970:genre:Rock", EraSeedKind.Genre, "Rock"))
        assertNull(playingEraDecade("era:1980:artist:UC1", EraSeedKind.Artist, "UC2"))
        assertNull(playingEraDecade("era:1980:genre:UC1", EraSeedKind.Artist, "UC1"))
        assertNull(playingEraDecade("album:x", EraSeedKind.Genre, "Rock"))
    }

    @Test
    fun chipsRiseInOneAfterAnotherButNeverWaitLong() {
        assertEquals(0L, enterDelayMillis(0))
        assertTrue(enterDelayMillis(2) > enterDelayMillis(1))
        assertEquals(enterDelayMillis(20), enterDelayMillis(40))
        assertFalse(enterDelayMillis(40) > 500L)
    }
}
