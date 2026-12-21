import { IsTrackUnavailable, UnavailableVideoIDs } from '#lib/backend/generated/App.ts';
import { onEvent } from '#lib/backend/rpc.ts';

const unavailableEventName = 'unavailable';

/** The videos YouTube refuses to play here: a region lock or a removal. */
export function unavailableVideoIds(): Promise<string[]> {
	return UnavailableVideoIDs();
}

export function isTrackUnavailable(videoId: string): Promise<boolean> {
	return IsTrackUnavailable(videoId);
}

/** Subscribes to every change of that set, which arrives whole. Returns the unsubscribe function. */
export function onUnavailableChange(callback: (videoIds: string[]) => void): () => void {
	return onEvent(unavailableEventName, callback);
}
