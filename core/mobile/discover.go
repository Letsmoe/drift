package mobile

import (
	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/preview"
	"github.com/letsmoe/drift/core/recommend"
)

// DiscoverItem is one song to preview: the recommendation and the stretch of
// it to play.
type DiscoverItem struct {
	Item    recommend.Item  `json:"item"`
	Preview preview.Segment `json:"preview"`
}

// DiscoverPage returns one page of Discover as DiscoverItem JSON: songs the
// user has not played, liked or been shown lately, ranked with the current
// steering. Each preview comes from the cached heat map or the estimate, with
// no network request; DiscoverPreview refines it. Offset 0 starts a new
// session; refresh also re-ranks the feed behind it.
func (core *Core) DiscoverPage(limit, offset int, refresh bool) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	items, err := core.engine.Discover(core.ctx, limit, offset, refresh)
	if err != nil {
		return "", err
	}
	page := make([]DiscoverItem, 0, len(items))
	for _, item := range items {
		page = append(page, DiscoverItem{Item: item, Preview: core.previews.Quick(core.ctx, item.Track)})
	}
	return encode(page)
}

// DiscoverPreview returns the preview.Segment of a track (music.Track JSON),
// asking YouTube for its "most replayed" curve when it is not cached. It
// answers with the estimate when YouTube has no curve or is unreachable, after
// at most a few seconds.
func (core *Core) DiscoverPreview(trackJSON string) (string, error) {
	if core.previews == nil {
		return "", errRecommendUnavailable
	}
	var track music.Track
	err := decode(trackJSON, &track)
	if err != nil {
		return "", err
	}
	return encode(core.previews.Locate(core.ctx, track))
}

// RecordDiscoverView teaches the recommendations what a preview was worth. Pass
// the track (music.Track JSON), the Item.Source it came with and how many
// seconds of it were heard. Under 5 seconds is a quick swipe (a mild negative),
// 15 or more a listen (a positive), in between it only keeps the track from
// coming back. Nothing lands in the play history. It returns "skipped",
// "seen" or "listened". A like is not recorded here; use the rating calls.
func (core *Core) RecordDiscoverView(trackJSON, source string, watchedSeconds float64) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	var track music.Track
	err := decode(trackJSON, &track)
	if err != nil {
		return "", err
	}
	outcome, err := core.engine.RecordDiscoverView(core.ctx, track, source, watchedSeconds)
	if err != nil {
		return "", err
	}
	return discoverOutcomeName(outcome), nil
}

func discoverOutcomeName(outcome recommend.DiscoverOutcome) string {
	switch outcome {
	case recommend.DiscoverSkipped:
		return "skipped"
	case recommend.DiscoverListened:
		return "listened"
	case recommend.DiscoverSeen:
		return "seen"
	}
	return "seen"
}
