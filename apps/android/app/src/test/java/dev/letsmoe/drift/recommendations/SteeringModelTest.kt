package dev.letsmoe.drift.recommendations

import dev.letsmoe.drift.core.DriftJson
import dev.letsmoe.drift.core.model.Steering
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SteeringModelTest {
    @Test
    fun decodesTheSteeringOfTheCore() {
        val steering = DriftJson.decodeFromString<Steering>("""{"novelty":0.5,"energy":-0.25}""")

        assertEquals(Steering(novelty = 0.5, energy = -0.25), steering)
    }

    @Test
    fun aMissingNumberIsNeutral() {
        assertEquals(Steering(novelty = 1.0), DriftJson.decodeFromString<Steering>("""{"novelty":1}"""))
        assertTrue(DriftJson.decodeFromString<Steering>("{}").isNeutral)
    }

    @Test
    fun anyLeanIsNotNeutral() {
        assertFalse(Steering(energy = 0.25).isNeutral)
        assertFalse(Steering(novelty = -1.0).isNeutral)
    }

    @Test
    fun encodesTheFieldNamesOfTheGoType() {
        val encoded = DriftJson.encodeToString(Steering(novelty = 0.5, energy = 1.0))

        assertTrue(encoded.contains("\"novelty\":0.5"))
        assertTrue(encoded.contains("\"energy\":1.0"))
    }

    @Test
    fun labelsNameTheSideAndHowFarTheSliderLeans() {
        val labels = listOf(-1.0, -0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75, 1.0)
            .map { value -> SteeringAxis.Novelty.label(value) }

        assertEquals(
            listOf(
                "Very familiar", "Mostly familiar", "More familiar", "More familiar", "Balanced",
                "More new", "More new", "Mostly new", "Very new",
            ),
            labels,
        )
    }

    @Test
    fun energyLabelsUseCalmAndEnergetic() {
        assertEquals("Mostly calm", SteeringAxis.Energy.label(-0.75))
        assertEquals("Very energetic", SteeringAxis.Energy.label(1.0))
        assertEquals("Balanced", SteeringAxis.Energy.label(0.05))
    }
}
