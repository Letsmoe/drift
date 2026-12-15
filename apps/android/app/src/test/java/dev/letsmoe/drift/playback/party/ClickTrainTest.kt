package dev.letsmoe.drift.playback.party

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ClickTrainTest {
    @Test
    fun aClickIsAFewMillisecondsLongAndFadesOut() {
        val click = renderClick(48_000)
        assertEquals(288, click.size)
        val loudestStart = click.take(48).maxOf { sample -> abs(sample.toInt()) }
        val loudestEnd = click.takeLast(48).maxOf { sample -> abs(sample.toInt()) }
        assertTrue("the click starts loud", loudestStart > 10_000)
        assertTrue("the click fades before it ends", loudestEnd < loudestStart / 10)
    }

    @Test
    fun aClickNeverClips() {
        val click = renderClick(48_000)
        assertTrue(click.all { sample -> abs(sample.toInt()) < Short.MAX_VALUE })
    }

    @Test
    fun theFrameForAMomentFollowsTheTimestamp() {
        // Frame 96000 reached the output at nanoTime 5 s; a click wanted 250 ms later lands 12000 frames on.
        val frame = clickFrameFor(5_250_000_000L, 96_000, 5_000_000_000L, 48_000)
        assertEquals(108_000, frame)
    }

    @Test
    fun aMomentBeforeTheTimestampGivesAnEarlierFrame() {
        val frame = clickFrameFor(4_990_000_000L, 96_000, 5_000_000_000L, 48_000)
        assertEquals(95_520, frame)
    }

    @Test
    fun clicksAreSpacedByTheInterval() {
        val times = clickTimes(startNanos = 1_000_000_000L, count = 4, intervalMillis = 500)
        assertEquals(listOf(1_000_000_000L, 1_500_000_000L, 2_000_000_000L, 2_500_000_000L), times)
    }
}
