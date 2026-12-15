import { StreamURL, TrackGain } from '#lib/backend/generated/App.ts';
import type { music } from '#lib/backend/generated/models.ts';

// Components import from here, never from the generated bindings directly.
export type Track = music.Track;
export type Artist = music.Artist;
export type Album = music.Album;
export type Thumbnail = music.Thumbnail;
export type Item = music.Item;
export type Shelf = music.Shelf;
export type HomePage = music.HomePage;
export type SearchResults = music.SearchResults;
export type AlbumPage = music.AlbumPage;
export type PlaylistPage = music.PlaylistPage;
export type PlaylistTracks = music.PlaylistTracks;
export type ArtistPage = music.ArtistPage;
export type PodcastPage = music.PodcastPage;
export type PodcastEpisodes = music.PodcastEpisodes;
export type Episode = music.Episode;
export type Lyrics = music.Lyrics;
export type LyricLine = music.LyricLine;

/** What an item is: songs and episodes play, the others open a page. */
export type ItemKind = 'song' | 'album' | 'playlist' | 'artist' | 'podcast' | 'episode';

/** URL of the core's local stream proxy for an <audio> element. */
export function streamUrl(videoId: string): Promise<string> {
	return StreamURL(videoId);
}

/** Decibels that bring a track to the common loudness (at most +6); 0 when its loudness is unknown. */
export function trackGain(videoId: string): Promise<number> {
	return TrackGain(videoId);
}

/** Builds a library item for a page the user can save, such as an album or an artist. */
export function createItem(
	kind: ItemKind,
	id: string,
	title: string,
	subtitle: string,
	thumbnails: Thumbnail[]
): Item {
	return { kind, id, title, subtitle, thumbnails };
}

/** Copies a track with some fields replaced, e.g. an album track given the album's cover. */
export function createTrack(
	track: Track,
	changes: Partial<Pick<Track, 'thumbnails' | 'album'>>
): Track {
	return { ...track, ...changes };
}
