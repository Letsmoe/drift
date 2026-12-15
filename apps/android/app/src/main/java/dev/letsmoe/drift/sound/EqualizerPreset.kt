package dev.letsmoe.drift.sound

/** Centre frequencies of the equaliser's bands in hertz, two octaves apart, the same on every device. */
val EQUALIZER_BAND_FREQUENCIES_HZ: List<Float> = listOf(60f, 230f, 910f, 3_600f, 14_000f)

val EQUALIZER_BAND_COUNT: Int = EQUALIZER_BAND_FREQUENCIES_HZ.size

/** Largest boost or cut of one band in decibels. */
const val EQUALIZER_GAIN_LIMIT_DECIBELS = 12f

/** The equaliser's starting points. [Custom] is the user's own band settings. */
enum class EqualizerPreset(val id: String, val label: String, val gains: List<Float>) {
    Flat("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BassBoost("bass_boost", "Bass boost", listOf(6f, 4.5f, 1f, 0f, 0f)),
    Treble("treble", "Treble", listOf(0f, 0f, 0.5f, 3.5f, 6f)),
    Vocal("vocal", "Vocal", listOf(-2f, -1f, 2.5f, 3.5f, 0.5f)),
    Loudness("loudness", "Loudness", listOf(5f, 2f, -0.5f, 1.5f, 4.5f)),
    Custom("custom", "Custom", listOf(0f, 0f, 0f, 0f, 0f)),
    ;

    companion object {
        fun fromId(id: String?): EqualizerPreset {
            for (preset in entries) {
                if (preset.id == id) {
                    return preset
                }
            }
            return Flat
        }
    }
}
