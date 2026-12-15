package dev.letsmoe.drift.jam

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.JamMemberSync
import dev.letsmoe.drift.core.model.JamParty
import dev.letsmoe.drift.core.model.JamRole
import dev.letsmoe.drift.core.model.JamState
import dev.letsmoe.drift.core.model.JamStatus
import dev.letsmoe.drift.core.model.PartyDirective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun sync(quality: Double, errorMillis: Double = 3.0, synced: Boolean = true) =
    JamMemberSync(synced = synced, quality = quality, errorMillis = errorMillis)

class PartyPresentationTest {
    @Test
    fun aPhoneIsGoodFairOrPoorByItsQuality() {
        assertEquals(SyncTone.Good, syncToneOf(sync(0.95)))
        assertEquals(SyncTone.Fair, syncToneOf(sync(0.5)))
        assertEquals(SyncTone.Poor, syncToneOf(sync(0.1)))
    }

    @Test
    fun aPhoneWithoutFiguresIsUnknown() {
        assertEquals(SyncTone.Unknown, syncToneOf(null))
        assertEquals(SyncTone.Unknown, syncToneOf(sync(0.9, synced = false)))
    }

    @Test
    fun theSummaryNamesTheStateAndTheError() {
        assertEquals("In sync, 3 ms off", syncSummary(sync(0.95, errorMillis = 3.0)))
        assertEquals("Catching up, 42 ms off", syncSummary(sync(0.5, errorMillis = 42.0)))
        assertEquals("Out of sync, 120 ms off", syncSummary(sync(0.0, errorMillis = 120.0)))
        assertEquals("Syncing the clock", syncSummary(null))
    }

    @Test
    fun millisecondsReadLikePeople() {
        assertEquals("under 1 ms", formatMillis(0.4))
        assertEquals("2.5 ms", formatMillis(2.5))
        assertEquals("42 ms", formatMillis(-41.8))
    }

    @Test
    fun theOffsetLabelSaysWhichWayThePhoneMoves() {
        assertEquals("No offset", offsetLabel(0))
        assertTrue(offsetLabel(40).contains("earlier"))
        assertTrue(offsetLabel(-15).contains("later"))
    }

    @Test
    fun aPhoneFollowsThePartyOnlyWhileItIsInTheJam() {
        val party = JamParty(enabled = true)
        assertTrue(JamState(role = JamRole.Host, status = JamStatus.Open, party = party).isPlayingParty)
        assertTrue(JamState(role = JamRole.Guest, status = JamStatus.Connected, party = party).isPlayingParty)
        assertTrue(JamState(role = JamRole.Guest, status = JamStatus.Reconnecting, party = party).isPlayingParty)
        assertFalse(JamState(role = JamRole.Guest, status = JamStatus.Closed, party = party).isPlayingParty)
        assertFalse(JamState(role = JamRole.Host, status = JamStatus.Open, party = JamParty()).isPlayingParty)
    }

    @Test
    fun theCoresStateAndDirectiveDecode() {
        val state = DriftJson.decodeFromString<JamState>(
            """{"role":"guest","status":"connected","members":[{"id":"a","name":"A","host":true,"online":true,"sync":{"synced":true,"quality":1}}],
              "party":{"enabled":true,"schedule":{"sequence":3,"entryId":9,"videoId":"v","playing":true,"positionSeconds":1.5,"atHostNanos":123},
              "clock":{"synced":true,"uncertaintyMillis":0.4,"bursts":5},"outputDelayMillis":60,"tick":{"sequence":1,"atHostNanos":5,"count":6,"intervalMillis":500}}}""",
        )
        assertTrue(state.party.enabled)
        assertEquals(9L, state.party.schedule?.entryId)
        assertEquals(123L, state.party.schedule?.atHostNanos)
        assertEquals(6, state.party.tick?.count)
        assertNotNull(state.members.first().sync)

        val directive = DriftJson.decodeFromString<PartyDirective>(
            """{"mode":"nudging","play":{"inNanos":250000000,"seekSeconds":12.5},"rate":0.99,"entryId":9,"playing":true,"expectedSeconds":30.2}""",
        )
        assertEquals(250_000_000L, directive.play?.inNanos)
        assertEquals(12.5, directive.play?.seekSeconds)
        assertNull(directive.load)
        assertEquals(0.99, directive.rate, 0.0)
    }
}
