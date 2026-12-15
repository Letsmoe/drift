package lyrics

import (
	"context"
	"errors"
	"sync"
	"testing"

	"github.com/letsmoe/drift/core/music"
)

func plainLyricLines(texts ...string) []music.LyricLine {
	lines := make([]music.LyricLine, 0, len(texts))
	for _, text := range texts {
		lines = append(lines, music.LyricLine{Text: text})
	}
	return lines
}

func TestMatchLinesFindsTheRememberedLine(t *testing.T) {
	lines := []music.LyricLine{
		{Text: "Is this the real life?", StartMs: 1000},
		{Text: "Is this just fantasy?", StartMs: 4000},
		{Text: "Caught in a landslide", StartMs: 7000},
		{Text: "No escape from reality", StartMs: 9000},
	}

	tests := []struct {
		name      string
		query     string
		wantIndex int
		wantText  string
		wantMs    int64
		wantFound bool
	}{
		{"one line", "caught in a landslide", 2, "Caught in a landslide", 7000, true},
		{"punctuation and case", "CAUGHT, in a landslide!", 2, "Caught in a landslide", 7000, true},
		{"two lines", "is this the real life is this just fantasy", 0, "Is this the real life? Is this just fantasy?", 1000, true},
		{"a word misremembered", "caught in a landside", 2, "Caught in a landslide", 7000, true},
		{"not in the song", "never gonna give you up", 0, "", 0, false},
		{"empty", "  ", 0, "", 0, false},
	}
	for _, test := range tests {
		t.Run(test.name, func(t *testing.T) {
			match, found := matchLines(test.query, lines)
			if found != test.wantFound {
				t.Fatalf("found = %v, want %v", found, test.wantFound)
			}
			if !found {
				return
			}
			if match.lineIndex != test.wantIndex || match.snippet != test.wantText || match.startMs != test.wantMs {
				t.Errorf("match = %+v", match)
			}
		})
	}
}

func TestMatchLinesIgnoresApostrophes(t *testing.T) {
	lines := plainLyricLines("We're no strangers to love", "You know the rules and so do I")
	match, found := matchLines("were no strangers to love", lines)
	if !found || match.lineIndex != 0 {
		t.Errorf("match = %+v, found %v", match, found)
	}
}

func TestMatchLinesNeedsTheWordsInOrder(t *testing.T) {
	lines := plainLyricLines("up give you gonna never")
	if match, found := matchLines("never gonna give you up", lines); found {
		t.Errorf("matched reversed words: %+v", match)
	}
}

type fakeSongSearch struct {
	tracks []music.Track
	err    error
	query  string
}

func (search *fakeSongSearch) SearchSongs(_ context.Context, query string) ([]music.Track, error) {
	search.query = query
	return search.tracks, search.err
}

type fakeLyricsReader struct {
	mutex    sync.Mutex
	lyrics   map[string][]music.LyricLine
	lrclib   map[string][]music.LyricLine
	failing  map[string]bool
	requests []Options
}

func (reader *fakeLyricsReader) Lyrics(_ context.Context, track music.Track, options Options) (music.Lyrics, bool, error) {
	reader.mutex.Lock()
	defer reader.mutex.Unlock()
	reader.requests = append(reader.requests, options)
	if reader.failing[track.VideoID] {
		return music.Lyrics{}, false, errors.New("boom")
	}
	if lines, ok := reader.lyrics[track.VideoID]; ok {
		return music.Lyrics{Lines: lines, Source: "YouTube"}, true, nil
	}
	if lines, ok := reader.lrclib[track.VideoID]; ok && options.AllowLRCLIB {
		return music.Lyrics{Lines: lines, Source: "LRCLIB"}, true, nil
	}
	return music.Lyrics{}, false, nil
}

func searchTracks(videoIDs ...string) []music.Track {
	tracks := make([]music.Track, 0, len(videoIDs))
	for _, videoID := range videoIDs {
		tracks = append(tracks, music.Track{VideoID: videoID, Title: videoID})
	}
	return tracks
}

func TestSearchPutsSongsWhoseLyricsHoldTheQueryFirst(t *testing.T) {
	songs := &fakeSongSearch{tracks: searchTracks("noise", "partial", "exact", "silent", "broken")}
	reader := &fakeLyricsReader{
		lyrics: map[string][]music.LyricLine{
			"noise":   plainLyricLines("something else entirely"),
			"partial": plainLyricLines("is this the real thing"),
			"exact":   plainLyricLines("hello", "is this the real life", "bye"),
		},
		failing: map[string]bool{"broken": true},
	}

	matches, err := NewSearcher(songs, reader, nil).Search(t.Context(), " is this the real life ", Options{})
	if err != nil {
		t.Fatal(err)
	}
	if songs.query != "is this the real life" {
		t.Errorf("query = %q", songs.query)
	}

	var order []string
	for _, match := range matches {
		order = append(order, match.Track.VideoID)
	}
	want := []string{"exact", "partial", "noise", "silent", "broken"}
	if len(order) != len(want) {
		t.Fatalf("order = %v", order)
	}
	for index := range want {
		if order[index] != want[index] {
			t.Fatalf("order = %v, want %v", order, want)
		}
	}
	if matches[0].Snippet != "is this the real life" || matches[0].LineIndex != 1 || matches[0].Score != 1 {
		t.Errorf("first = %+v", matches[0])
	}
	if matches[1].Snippet != "is this the real thing" {
		t.Errorf("second = %+v", matches[1])
	}
	if matches[2].Snippet != "" || matches[3].Snippet != "" {
		t.Errorf("unmatched songs carry snippets: %+v %+v", matches[2], matches[3])
	}
}

func TestSearchAsksLRCLIBOnlyForSongsYouTubeHasNoLyricsFor(t *testing.T) {
	songs := &fakeSongSearch{tracks: searchTracks("youtube", "missing")}
	reader := &fakeLyricsReader{
		lyrics: map[string][]music.LyricLine{"youtube": plainLyricLines("wrong words")},
		lrclib: map[string][]music.LyricLine{"missing": plainLyricLines("right words here")},
	}

	withoutLRCLIB, err := NewSearcher(songs, reader, nil).Search(t.Context(), "right words here", Options{})
	if err != nil {
		t.Fatal(err)
	}
	if withoutLRCLIB[0].Snippet != "" {
		t.Errorf("snippet without LRCLIB = %q", withoutLRCLIB[0].Snippet)
	}
	for _, options := range reader.requests {
		if options.AllowLRCLIB {
			t.Fatal("LRCLIB was asked although the user did not allow it")
		}
	}

	reader.requests = nil
	withLRCLIB, err := NewSearcher(songs, reader, nil).Search(t.Context(), "right words here", Options{AllowLRCLIB: true})
	if err != nil {
		t.Fatal(err)
	}
	if withLRCLIB[0].Track.VideoID != "missing" || withLRCLIB[0].Snippet != "right words here" {
		t.Errorf("first = %+v", withLRCLIB[0])
	}
	allowed := 0
	for _, options := range reader.requests {
		if options.AllowLRCLIB {
			allowed++
		}
	}
	if allowed != 1 {
		t.Errorf("%d requests allowed LRCLIB, want 1 (the song YouTube had nothing for)", allowed)
	}
}

func TestSearchLeavesCandidatesBeyondTheVerifiedOnesUntouched(t *testing.T) {
	var videoIDs []string
	for index := range 12 {
		videoIDs = append(videoIDs, string(rune('a'+index)))
	}
	reader := &fakeLyricsReader{lyrics: map[string][]music.LyricLine{}}
	matches, err := NewSearcher(&fakeSongSearch{tracks: searchTracks(videoIDs...)}, reader, nil).Search(t.Context(), "anything at all", Options{})
	if err != nil {
		t.Fatal(err)
	}
	if len(matches) != 12 || len(reader.requests) != verifiedCandidates {
		t.Errorf("%d matches, %d lyrics reads", len(matches), len(reader.requests))
	}
}

func TestSearchReportsASearchFailure(t *testing.T) {
	songs := &fakeSongSearch{err: errors.New("offline")}
	if _, err := NewSearcher(songs, &fakeLyricsReader{}, nil).Search(t.Context(), "a line", Options{}); err == nil {
		t.Fatal("no error")
	}
}

func TestSearchOfNothingAsksNothing(t *testing.T) {
	songs := &fakeSongSearch{err: errors.New("must not be called")}
	matches, err := NewSearcher(songs, &fakeLyricsReader{}, nil).Search(t.Context(), "   ", Options{})
	if err != nil || matches != nil {
		t.Errorf("matches %v, err %v", matches, err)
	}
}
