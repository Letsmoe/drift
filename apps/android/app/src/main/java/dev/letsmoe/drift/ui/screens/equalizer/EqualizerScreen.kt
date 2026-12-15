package dev.letsmoe.drift.ui.screens.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.letsmoe.drift.settings.SettingsStore
import dev.letsmoe.drift.sound.EQUALIZER_BAND_FREQUENCIES_HZ
import dev.letsmoe.drift.sound.EqualizerPreset
import dev.letsmoe.drift.sound.EqualizerSettings
import dev.letsmoe.drift.sound.formatBandFrequency
import dev.letsmoe.drift.ui.LocalAppContainer
import dev.letsmoe.drift.ui.LocalBottomOverlayPadding
import dev.letsmoe.drift.ui.LocalNavController
import dev.letsmoe.drift.ui.components.DetailTopBar
import dev.letsmoe.drift.ui.components.SettingsSwitchRow
import dev.letsmoe.drift.ui.theme.DriftTheme

private const val DISABLED_CONTENT_ALPHA = 0.55f
private const val CURVE_WEIGHT = 0.5f
private val CURVE_MIN_HEIGHT = 72.dp

/**
 * The equaliser on one page: a switch, the curve of what is set, a row of presets and one slider
 * per band, sized to the height that is left. The sliders keep their place while the equaliser is
 * off, so it can be set up first and switched on after. "Flat" in the presets is the reset.
 */
@Composable
fun EqualizerScreen(modifier: Modifier = Modifier) {
    val settings = LocalAppContainer.current.settings
    val navController = LocalNavController.current
    val equalizer by settings.equalizer.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "Equaliser", onBack = { navController.popBackStack() })
        SettingsSwitchRow(
            title = "Equaliser",
            description = "Shapes the sound of this phone, over its speaker, wired headphones and Bluetooth alike.",
            isChecked = equalizer.isEnabled,
            onCheckedChange = { enabled -> settings.setEqualizer(equalizer.withEnabled(enabled)) },
        )
        EqualizerControls(
            settings = settings,
            equalizer = equalizer,
            modifier = Modifier.weight(1f),
        )
    }
}

// Everything below the switch shares the height that is left: the curve takes a little under half
// of what the sliders get, so the page needs no scrolling on any phone.
@Composable
private fun EqualizerControls(settings: SettingsStore, equalizer: EqualizerSettings, modifier: Modifier) {
    val contentAlpha = contentAlphaFor(equalizer.isEnabled)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .alpha(contentAlpha)
            .padding(top = 4.dp, bottom = LocalBottomOverlayPadding.current + 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CurveCard(equalizer, modifier = Modifier.weight(CURVE_WEIGHT))
        PresetRow(
            selected = equalizer.preset,
            onSelect = { preset -> settings.setEqualizer(equalizer.withPreset(preset)) },
        )
        BandRow(
            equalizer = equalizer,
            onGainChange = { bandIndex, gain -> settings.setEqualizer(equalizer.withBandGain(bandIndex, gain)) },
            modifier = Modifier.weight(1f),
        )
    }
}

private fun contentAlphaFor(isEnabled: Boolean): Float {
    if (isEnabled) {
        return 1f
    }
    return DISABLED_CONTENT_ALPHA
}

@Composable
private fun CurveCard(equalizer: EqualizerSettings, modifier: Modifier) {
    EqualizerCurve(
        gains = equalizer.shownGains,
        isEnabled = equalizer.isEnabled,
        modifier = modifier
            .heightIn(min = CURVE_MIN_HEIGHT)
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DriftTheme.colors.surfaceRaised),
    )
}

@Composable
private fun PresetRow(selected: EqualizerPreset, onSelect: (EqualizerPreset) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(EqualizerPreset.entries) { preset ->
            FilterChip(
                selected = preset == selected,
                onClick = { onSelect(preset) },
                label = { Text(preset.label) },
            )
        }
    }
}

@Composable
private fun BandRow(equalizer: EqualizerSettings, onGainChange: (Int, Float) -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EQUALIZER_BAND_FREQUENCIES_HZ.forEachIndexed { bandIndex, frequency ->
            BandSlider(
                frequencyLabel = formatBandFrequency(frequency),
                gainDecibels = equalizer.shownGains[bandIndex],
                isEnabled = equalizer.isEnabled,
                onGainChange = { gain -> onGainChange(bandIndex, gain) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}
