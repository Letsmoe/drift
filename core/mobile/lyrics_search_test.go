package mobile

import (
	"context"
	"testing"

	"github.com/letsmoe/drift/core/lyrics"
	"github.com/letsmoe/drift/core/music"
)

type fixedSongSearch struct {
	tracks []music.Track
}

func (search fixedSongSearch) SearchSongs(context.Context, string) ([]music.Track, error) {
	return search.tracks, nil
}

type fixedLyricsReader struct {
	lines map[string][]music.LyricLine
}

func (reader fixedLyricsReader) Lyrics(_ context.Context, track music.Track, _ lyrics.Options) (music.Lyrics, bool, error) {
	lines, found := reader.lines[track.VideoID]
	return music.Lyrics{Lines: lines, Source: "YouTube"}, found, nil
}

func TestSearchLyricsReturnsMatchesAsJSON(t *testing.T) {
	core, _ := openTestCore(t)
	songs := fixedSongSearch{tracks: []music.Track{
		{VideoID: "guess", Title: "Guess"},
		{VideoID: "hit", Title: "Hit"},
	}}
	reader := fixedLyricsReader{lines: map[string][]music.LyricLine{
		"hit": {{Text: "first line"}, {Text: "caught in a landslide", StartMs: 4200}},
	}}
	core.lyricsSearch = lyrics.NewSearcher(songs, reader, nil)

	encoded, err := core.SearchLyrics("caught in a landslide", false)
	if err != nil {
		t.Fatal(err)
	}
	matches := decodeInto[[]lyrics.Match](t, encoded)
	if len(matches) != 2 || matches[0].Track.VideoID != "hit" {
		t.Fatalf("matches = %+v", matches)
	}
	if matches[0].Snippet != "caught in a landslide" || matches[0].LineIndex != 1 || matches[0].StartMs != 4200 {
		t.Errorf("first = %+v", matches[0])
	}
	if matches[1].Snippet != "" {
		t.Errorf("second = %+v", matches[1])
	}
}

func TestSearchLyricsOfNothingIsAnEmptyList(t *testing.T) {
	core, _ := openTestCore(t)
	encoded, err := core.SearchLyrics("  ", false)
	if err != nil || encoded != "[]" {
		t.Errorf("encoded %q, err %v", encoded, err)
	}
}
