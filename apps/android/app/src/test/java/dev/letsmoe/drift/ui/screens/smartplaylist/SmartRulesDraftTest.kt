package dev.letsmoe.drift.ui.screens.smartplaylist

import dev.letsmoe.drift.core.model.MAXIMUM_SMART_LIMIT
import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.SmartSort
import dev.letsmoe.drift.core.model.SmartTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartRulesDraftTest {
    @Test
    fun addedRowsGetKeysThatNeverRepeatAfterARemoval() {
        var draft = SmartRulesDraft()
        draft = draft.withAddedCondition(defaultCondition(SmartConditionKind.Liked))
        draft = draft.withAddedCondition(defaultCondition(SmartConditionKind.NotPlayedForDays))
        val removedKey = draft.conditions[0].key

        draft = draft.withoutCondition(removedKey)
        draft = draft.withAddedCondition(defaultCondition(SmartConditionKind.Liked))

        val keys = draft.conditions.map { row -> row.key }
        assertEquals(2, keys.size)
        assertEquals(keys.size, keys.toSet().size)
        assertFalse(removedKey in keys)
    }

    @Test
    fun editingARowKeepsItsKeyAndPosition() {
        var draft = SmartRulesDraft()
            .withAddedCondition(defaultCondition(SmartConditionKind.Liked))
            .withAddedCondition(defaultCondition(SmartConditionKind.NotPlayedForDays))
        val key = draft.conditions[1].key

        draft = draft.withCondition(key, SmartCondition(SmartConditionKind.NotPlayedForDays, days = 7))

        assertEquals(key, draft.conditions[1].key)
        assertEquals(7, draft.conditions[1].condition.days)
        assertEquals(SmartConditionKind.Liked, draft.conditions[0].condition.kind)
    }

    @Test
    fun anUnfinishedRowKeepsTheDraftFromBeingReady() {
        val named = SmartRulesDraft(name = "Mine")
        val withArtist = named.withAddedCondition(defaultCondition(SmartConditionKind.ArtistIs))
        val key = withArtist.conditions[0].key

        assertFalse(withArtist.isReady)
        assertFalse(withArtist.hasOnlyCompleteConditions)

        val finished = withArtist.withCondition(
            key,
            SmartCondition(SmartConditionKind.ArtistIs, target = SmartTarget(name = "Adele")),
        )
        assertTrue(finished.isReady)
    }

    @Test
    fun aDraftWithoutANameIsNotReady() {
        assertFalse(SmartRulesDraft(name = "  ").isReady)
        assertTrue(SmartRulesDraft(name = "Mine").isReady)
    }

    @Test
    fun playlistConditionsNeedAPlaylist() {
        assertFalse(isComplete(defaultCondition(SmartConditionKind.InPlaylist)))
        val playlist = SmartTarget(id = "abc", name = "Workout")
        assertTrue(isComplete(defaultCondition(SmartConditionKind.InPlaylist, playlist)))
    }

    @Test
    fun everyKindStartsOutAsAcceptedByTheCoreExceptThoseNeedingInput() {
        val needInput = setOf(
            SmartConditionKind.ArtistIs,
            SmartConditionKind.ArtistIsNot,
            SmartConditionKind.AlbumIs,
            SmartConditionKind.InPlaylist,
            SmartConditionKind.NotInPlaylist,
        )
        for (kind in SmartConditionKind.entries) {
            assertEquals("kind $kind", kind !in needInput, isComplete(defaultCondition(kind)))
        }
    }

    @Test
    fun roundTripsThroughRules() {
        val rules = SmartRules(
            match = SmartMatch.Any,
            conditions = listOf(
                SmartCondition(SmartConditionKind.Liked),
                SmartCondition(SmartConditionKind.PlayedAtLeast, count = 5, days = 14),
            ),
            sort = SmartSort.Random,
            limit = 50,
        )

        val draft = SmartRulesDraft.from("Mine", rules)

        assertEquals(rules, draft.toRules())
        assertEquals("Mine", draft.name)
    }

    @Test
    fun limitIsKeptWithinWhatTheCoreAccepts() {
        assertEquals(MAXIMUM_SMART_LIMIT, SmartRulesDraft(limit = 5_000).toRules().limit)
        assertEquals(1, SmartRulesDraft(limit = 0).toRules().limit)
    }
}
