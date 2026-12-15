package dev.letsmoe.drift.home

import dev.letsmoe.drift.core.model.Daypart
import dev.letsmoe.drift.vibe.vibeColors
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeMoodsAndCoachMarksTest {
    @Test
    fun moodsThatFitThePartOfTheDayComeFirst() {
        val morning = homeMoods(Daypart.Morning)
        val night = homeMoods(Daypart.Night)

        assertTrue(Daypart.Morning in morning.first().dayparts)
        assertTrue(Daypart.Night in night.first().dayparts)
        assertEquals(morning.map { mood -> mood.phrase }.toSet(), night.map { mood -> mood.phrase }.toSet())
    }

    @Test
    fun everyMoodNamesAThemeTheColoursKnow() {
        for (mood in homeMoods(Daypart.Day)) {
            val fromThemes = vibeColors(mood.themes, mood.phrase)
            val fromNothing = vibeColors(emptyList(), mood.phrase)
            assertTrue(mood.phrase, fromThemes != fromNothing)
        }
    }

    @Test
    fun theHoursFallIntoTheCoresDayparts() {
        assertEquals(Daypart.Night, daypartOf(LocalTime.of(4, 59)))
        assertEquals(Daypart.Morning, daypartOf(LocalTime.of(5, 0)))
        assertEquals(Daypart.Day, daypartOf(LocalTime.of(11, 0)))
        assertEquals(Daypart.Evening, daypartOf(LocalTime.of(17, 0)))
        assertEquals(Daypart.Night, daypartOf(LocalTime.of(22, 0)))
    }

    @Test
    fun coachMarksComeOneAtATimeInOrder() {
        val everything = CoachMark.entries.toSet()

        assertEquals(CoachMark.Steer, nextCoachMark(emptySet(), everything))
        assertEquals(CoachMark.Discover, nextCoachMark(setOf("steer"), everything))
        assertEquals(CoachMark.Jam, nextCoachMark(setOf("steer", "discover"), everything))
        assertNull(nextCoachMark(setOf("steer", "discover", "jam"), everything))
    }

    @Test
    fun aHintWhoseTargetIsNotOnScreenWaitsAndTheNextOneGoesFirst() {
        val withoutSteer = setOf(CoachMark.Discover, CoachMark.Jam)

        assertEquals(CoachMark.Discover, nextCoachMark(emptySet(), withoutSteer))
        assertEquals(CoachMark.Steer, nextCoachMark(setOf("discover"), setOf(CoachMark.Steer, CoachMark.Discover)))
        assertNull(nextCoachMark(setOf("steer", "discover"), setOf(CoachMark.Steer, CoachMark.Discover)))
    }

    @Test
    fun seenHintsSurviveStorage() {
        val stored = encodeSeenCoachMarks(setOf("jam", "steer"))

        assertEquals("jam,steer", stored)
        assertEquals(setOf("jam", "steer"), decodeSeenCoachMarks(stored))
        assertEquals(emptySet<String>(), decodeSeenCoachMarks(null))
        assertEquals(emptySet<String>(), decodeSeenCoachMarks(""))
    }
}
