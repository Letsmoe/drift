package dev.letsmoe.drift.ui.screens.smartplaylist

import dev.letsmoe.drift.core.model.SmartCondition
import dev.letsmoe.drift.core.model.SmartConditionKind
import dev.letsmoe.drift.core.model.SmartMatch
import dev.letsmoe.drift.core.model.SmartRules
import dev.letsmoe.drift.core.model.SmartTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartRuleTextTest {
    @Test
    fun joinsConditionsWithADotAndCapitalizesTheFirst() {
        val rules = SmartRules(
            conditions = listOf(
                SmartCondition(SmartConditionKind.Liked),
                SmartCondition(SmartConditionKind.NotPlayedForDays, days = 30),
            ),
        )

        assertEquals("Liked · not played for 30 days", describeRules(rules))
    }

    @Test
    fun anyMatchJoinsWithOr() {
        val rules = SmartRules(
            match = SmartMatch.Any,
            conditions = listOf(
                SmartCondition(SmartConditionKind.PlayedInLastDays, days = 7),
                SmartCondition(SmartConditionKind.DurationOver, seconds = 300),
            ),
        )

        assertEquals("Played in the last 7 days or longer than 5 min", describeRules(rules))
    }

    @Test
    fun noConditionsSelectEverySong() {
        assertEquals(EVERY_SONG_TEXT, describeRules(SmartRules()))
    }

    @Test
    fun singularAndPluralUnits() {
        assertEquals("not played for 1 day", describeCondition(SmartCondition(SmartConditionKind.NotPlayedForDays, days = 1)))
        assertEquals("added in the last day", describeCondition(SmartCondition(SmartConditionKind.AddedInLastDays, days = 1)))
        assertEquals(
            "played at least 1 time",
            describeCondition(SmartCondition(SmartConditionKind.PlayedAtLeast, count = 1)),
        )
    }

    @Test
    fun playCountsMentionTheWindowOnlyWhenThereIsOne() {
        val within = SmartCondition(SmartConditionKind.PlayedAtLeast, count = 5, days = 14)
        val ever = SmartCondition(SmartConditionKind.ArtistPlayedUnder, count = 10)

        assertEquals("played at least 5 times in the last 14 days", describeCondition(within))
        assertEquals("artist played under 10 times", describeCondition(ever))
    }

    @Test
    fun lengthsShowWholeMinutesOrMinutesAndSeconds() {
        assertEquals("3 min", formatConditionLength(180))
        assertEquals("3:30", formatConditionLength(210))
        assertEquals("0:45", formatConditionLength(45))
    }

    @Test
    fun targetsAreNamed() {
        val artist = SmartCondition(SmartConditionKind.ArtistIsNot, target = SmartTarget(name = "Adele"))
        val album = SmartCondition(SmartConditionKind.AlbumIs, target = SmartTarget(id = "MPREb_1", name = "25"))
        val playlist = SmartCondition(SmartConditionKind.InPlaylist, target = SmartTarget(id = "abc"))

        assertEquals("artist is not Adele", describeCondition(artist))
        assertEquals("album is 25", describeCondition(album))
        assertEquals("in playlist Workout", describeCondition(playlist, mapOf("abc" to "Workout")))
        assertEquals("not in a playlist", describeCondition(playlist.copy(kind = SmartConditionKind.NotInPlaylist)))
    }
}
