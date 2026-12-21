import { SvelteSet } from 'svelte/reactivity';
import { onUnavailableChange, unavailableVideoIds } from '#lib/api/unavailable.ts';

const unavailableOpacity = 0.5;

/** The songs the backend found YouTube will not play here, so lists can mark them. */
export class UnavailableSongs {
	#videoIds = new SvelteSet<string>();

	/** Loads the set and follows its changes; call once at startup. */
	start(): void {
		onUnavailableChange((videoIds) => this.#replace(videoIds));
		unavailableVideoIds().then(
			(videoIds) => this.#replace(videoIds),
			() => {}
		);
	}

	isUnavailable(videoId: string): boolean {
		return this.#videoIds.has(videoId);
	}

	/** How strongly a song's row or tile is drawn: dimmed when YouTube will not play it here. */
	opacityOf(videoId: string | undefined): number {
		if (videoId !== undefined && this.isUnavailable(videoId)) {
			return unavailableOpacity;
		}
		return 1;
	}

	#replace(videoIds: string[]): void {
		this.#videoIds.clear();
		for (const videoId of videoIds) {
			this.#videoIds.add(videoId);
		}
	}
}

export const unavailableSongs = new UnavailableSongs();
