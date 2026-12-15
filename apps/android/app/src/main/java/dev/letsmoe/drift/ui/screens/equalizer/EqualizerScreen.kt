package dev.letsmoe.drift.ui.screens.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/**
 * The equaliser: a switch, the curve of what is set, presets and one slider per band. The sliders
 * keep their place while the equaliser is off, so it can be set up first and switched on after.
 */
@Composable
fun EqualizerScreen(modifier: Modifier = Modifier) {
    val settings = LocalAppContainer.current.settings
    val navController = LocalNavController.current
    val equalizer by settings.equalizer.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        DetailTopBar(title = "Equaliser", onBack = { navController.popBackStack() })
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(bottom = LocalBottomOverlayPadding.current),
        ) {
            SettingsSwitchRow(
                title = "Equaliser",
                description = "Shapes the sound of this phone, over its speaker, wired headphones and Bluetooth alike.",
                isChecked = equalizer.isEnabled,
                onCheckedChange = { enabled -> settings.setEqualizer(equalizer.withEnabled(enabled)) },
            )
            EqualizerControls(settings = settings, equalizer = equalizer)
        }
    }
}

@Composable
private fun EqualizerControls(settings: SettingsStore, equalizer: EqualizerSettings) {
    val contentAlpha = contentAlphaFor(equalizer.isEnabled)

    Column(modifier = Modifier.alpha(contentAlpha), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        CurveCard(equalizer)
        PresetRow(
            selected = equalizer.preset,
            onSelect = { preset -> settings.setEqualizer(equalizer.withPreset(preset)) },
        )
        BandRow(
            equalizer = equalizer,
            onGainChange = { bandIndex, gain -> settings.setEqualizer(equalizer.withBandGain(bandIndex, gain)) },
        )
        ResetRow(
            canReset = equalizer.shownGains != EqualizerPreset.Flat.gains,
            onReset = { settings.setEqualizer(equalizer.withPreset(EqualizerPreset.Flat)) },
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
private fun CurveCard(equalizer: EqualizerSettings) {
    EqualizerCurve(
        gains = equalizer.shownGains,
        isEnabled = equalizer.isEnabled,
        modifier = Modifier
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
private fun BandRow(equalizer: EqualizerSettings, onGainChange: (Int, Float) -> Unit) {
    Row(
        modifier = Modifier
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
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ResetRow(canReset: Boolean, onReset: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.Center) {
        TextButton(onClick = onReset, enabled = canReset) {
            Text("Reset to flat", style = MaterialTheme.typography.labelLarge)
        }
    }
}
