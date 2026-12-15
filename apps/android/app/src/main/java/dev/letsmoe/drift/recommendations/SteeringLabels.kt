package dev.letsmoe.drift.recommendations

import kotlin.math.abs

/** Seven stops between the ends of a slider make nine positions, 0.25 apart from -1 to 1. */
const val STEERING_SLIDER_STEPS = 7

private const val BALANCED_BELOW = 0.1
private const val LEANING_BELOW = 0.6
private const val MOSTLY_BELOW = 0.9

/** The two ends of one steering axis and what they are called while the slider is on that side. */
enum class SteeringAxis(val negativeEnd: String, val positiveEnd: String) {
    Novelty(negativeEnd = "familiar", positiveEnd = "new"),
    Energy(negativeEnd = "calm", positiveEnd = "energetic"),
    ;

    /** "Familiar to new", the name of the slider. */
    val title: String
        get() = "${negativeEnd.capitalized()} to $positiveEnd"

    val negativeEndLabel: String
        get() = negativeEnd.capitalized()

    val positiveEndLabel: String
        get() = positiveEnd.capitalized()

    /** The live preview under a slider: "Balanced", "More familiar", "Mostly new", "Very calm", ... */
    fun label(value: Double): String {
        val strength = abs(value)
        if (strength < BALANCED_BELOW) {
            return "Balanced"
        }
        val end = endOf(value)
        if (strength < LEANING_BELOW) {
            return "More $end"
        }
        if (strength < MOSTLY_BELOW) {
            return "Mostly $end"
        }
        return "Very $end"
    }

    private fun endOf(value: Double): String {
        if (value < 0) {
            return negativeEnd
        }
        return positiveEnd
    }
}

private fun String.capitalized(): String = replaceFirstChar { first -> first.uppercase() }
