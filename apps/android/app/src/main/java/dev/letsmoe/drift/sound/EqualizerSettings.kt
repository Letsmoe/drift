package dev.letsmoe.drift.sound

/**
 * What the user set in the equaliser. The band gains that are heard come from [preset], or from
 * [customGains] when the preset is [EqualizerPreset.Custom].
 */
data class EqualizerSettings(
    val isEnabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.Flat,
    val customGains: List<Float> = EqualizerPreset.Custom.gains,
) {
    /** Gain of each band in decibels; flat while the equaliser is off. */
    val effectiveGains: List<Float>
        get() {
            if (!isEnabled) {
                return EqualizerPreset.Flat.gains
            }
            return shownGains
        }

    /** The gains the sliders show, which stay put while the equaliser is switched off. */
    val shownGains: List<Float>
        get() {
            if (preset == EqualizerPreset.Custom) {
                return customGains
            }
            return preset.gains
        }

    fun withEnabled(enabled: Boolean): EqualizerSettings = copy(isEnabled = enabled)

    /** Picks a preset; choosing [EqualizerPreset.Custom] keeps the gains the sliders show now. */
    fun withPreset(newPreset: EqualizerPreset): EqualizerSettings {
        if (newPreset == EqualizerPreset.Custom) {
            return copy(preset = newPreset, customGains = shownGains)
        }
        return copy(preset = newPreset)
    }

    /** Moving a band turns the sliders into the custom preset, starting from what they showed. */
    fun withBandGain(bandIndex: Int, gainDecibels: Float): EqualizerSettings {
        val clamped = gainDecibels.coerceIn(-EQUALIZER_GAIN_LIMIT_DECIBELS, EQUALIZER_GAIN_LIMIT_DECIBELS)
        val gains = shownGains.toMutableList()
        gains[bandIndex] = clamped
        return copy(preset = EqualizerPreset.Custom, customGains = gains)
    }

    /** The line under Settings' Equaliser row: "Off", or the preset that is on. */
    fun describe(): String {
        if (!isEnabled) {
            return "Off"
        }
        return preset.label
    }

    companion object {
        fun encodeGains(gains: List<Float>): String = gains.joinToString(",")

        /** Reads what [encodeGains] wrote; anything malformed gives the flat gains. */
        fun decodeGains(encoded: String?): List<Float> {
            if (encoded == null) {
                return EqualizerPreset.Custom.gains
            }
            val parts = encoded.split(",")
            if (parts.size != EQUALIZER_BAND_COUNT) {
                return EqualizerPreset.Custom.gains
            }
            val gains = mutableListOf<Float>()
            for (part in parts) {
                val gain = part.toFloatOrNull()
                if (gain == null) {
                    return EqualizerPreset.Custom.gains
                }
                gains.add(gain.coerceIn(-EQUALIZER_GAIN_LIMIT_DECIBELS, EQUALIZER_GAIN_LIMIT_DECIBELS))
            }
            return gains
        }
    }
}
