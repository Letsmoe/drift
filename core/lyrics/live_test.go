//go:build live

package lyrics

import (
	"testing"

	"github.com/letsmoe/drift/core/innertube"
)

func TestLiveLRCLIB(t *testing.T) {
	lyrics, found, err := NewLRCLIB(nil, "").Find(t.Context(), faded)
	if err != nil {
		t.Fatal(err)
	}
	if !found || !lyrics.Synced || len(lyrics.Lines) < 10 {
		t.Fatalf("found %v, synced %v, %d lines", found, lyrics.Synced, len(lyrics.Lines))
	}
	t.Logf("%d synced lines, first %q at %d ms", len(lyrics.Lines), lyrics.Lines[1].Text, lyrics.Lines[1].StartMs)
}

func TestLiveSearchByLyrics(t *testing.T) {
	client := innertube.NewClient()
	searcher := NewSearcher(client, New(client, nil, nil), nil)

	queries := map[string]string{
		"is this the real life is this just fantasy":        "Bohemian Rhapsody",
		"never gonna give you up never gonna let you down": "Never Gonna Give You Up",
	}
	for query, wantTitle := range queries {
		matches, err := searcher.Search(t.Context(), query, Options{})
		if err != nil {
			t.Fatalf("search %q: %v", query, err)
		}
		if len(matches) == 0 {
			t.Fatalf("search %q returned nothing", query)
		}
		first := matches[0]
		t.Logf("%q: %s by %s, line %d %q (score %.2f)", query, first.Track.Title, first.Track.Artists[0].Name, first.LineIndex, first.Snippet, first.Score)
		if first.Track.Title != wantTitle || first.Snippet == "" {
			t.Errorf("search %q: first = %+v, want %q with a snippet", query, first, wantTitle)
		}
	}
}
