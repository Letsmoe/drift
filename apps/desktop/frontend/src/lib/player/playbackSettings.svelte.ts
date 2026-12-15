import { getItem, setItem } from '#lib/storage.ts';

const crossfadeKey = 'drift:crossfade';
const crossfadeSecondsKey = 'drift:crossfade-seconds';
const normalizationKey = 'drift:normalization';

export const crossfadeSecondsLimits = { min: 1, max: 12 };
const defaultCrossfadeSeconds = 6;

function loadCrossfade(): boolean {
	return getItem(crossfadeKey) === 'true';
}

function loadCrossfadeSeconds(): number {
	const stored = Number(getItem(crossfadeSecondsKey));
	if (!Number.isFinite(stored) || stored < crossfadeSecondsLimits.min) {
		return defaultCrossfadeSeconds;
	}
	return Math.min(stored, crossfadeSecondsLimits.max);
}

// On unless the user turned it off.
function loadNormalization(): boolean {
	return getItem(normalizationKey) !== 'false';
}

/** How songs follow each other and how loud they are. Crossfade is off by default, normalisation on. */
class PlaybackSettings {
	crossfade = $state(loadCrossfade());
	crossfadeSeconds = $state(loadCrossfadeSeconds());
	/** Evens out the volume between songs. */
	normalization = $state(loadNormalization());

	setNormalization(enabled: boolean): void {
		this.normalization = enabled;
		setItem(normalizationKey, String(enabled));
	}

	setCrossfade(enabled: boolean): void {
		this.crossfade = enabled;
		setItem(crossfadeKey, String(enabled));
	}

	setCrossfadeSeconds(seconds: number): void {
		this.crossfadeSeconds = seconds;
		setItem(crossfadeSecondsKey, String(seconds));
	}
}

export const playbackSettings = new PlaybackSettings();
