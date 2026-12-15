package mobile

import (
	"context"
	"errors"
	"fmt"
	"sync"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

// eraContextPrefix starts the queue context of a playing era radio:
// "era:<decade>:<seed kind>:<seed ID or genre>", for example "era:1980:artist:UC…".
const eraContextPrefix = "era:"

// eraSession is the one era radio the queue may be playing.
type eraSession struct {
	mutex sync.Mutex
	radio *recommend.EraRadio
}

func (session *eraSession) current() *recommend.EraRadio {
	session.mutex.Lock()
	defer session.mutex.Unlock()
	return session.radio
}

func (session *eraSession) set(radio recommend.EraRadio) {
	session.mutex.Lock()
	defer session.mutex.Unlock()
	session.radio = &radio
}

// eraContext is the queue context of an era radio.
func eraContext(radio recommend.EraRadio) string {
	seedKey := radio.Seed.ID
	if radio.Seed.Kind == recommend.EraSeedGenre {
		seedKey = radio.Seed.Name
	}
	return fmt.Sprintf("%s%d:%s:%s", eraContextPrefix, radio.Decade, radio.Seed.Kind, seedKey)
}

// EraDecades returns the decades an artist (browse ID) released music in, oldest
// first, as a JSON array of the decades' first years: [1970,1980,1990].
func (core *Core) EraDecades(artistID string) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	decades, err := core.engine.EraDecades(core.ctx, artistID)
	if err != nil {
		return "", err
	}
	return encode(decades)
}

// EraStart replaces the queue with an era radio and starts it: songs released
// in one decade, from an artist (seedKind "artist", seedID the browse ID) or a
// genre (seedKind "genre", seedName the genre in words, such as "rock"). The
// decade is its first year, 1980 for the 80s. The queue's context is
// "era:<decade>:<seedKind>:<seed>", and while it runs low autoplay extends the
// era radio instead of using the normal radio. It returns the queue.State JSON;
// the queue stays as it was when no song of the decade is found.
func (core *Core) EraStart(seedKind, seedID, seedName string, decade int) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	radio := recommend.EraRadio{
		Seed:   recommend.EraSeed{Kind: recommend.EraSeedKind(seedKind), ID: seedID, Name: seedName},
		Decade: decade,
	}
	tracks, err := core.engine.EraTracks(core.ctx, recommend.EraRequest{Radio: radio})
	if err != nil {
		return "", err
	}
	core.era.set(radio)
	state := core.queue.Play(tracks, music.ItemKindSong, 0, eraContext(radio))
	return mustEncode(state), nil
}

// extendEra returns the songs autoplay adds while an era radio plays: more of
// the decade, leaving out what was queued or played. It returns nothing, so the
// normal autoplay takes over, when the queue is not playing the current era
// radio.
func (core *Core) extendEra(ctx context.Context, upcoming, history []music.Track) ([]music.Track, error) {
	radio := core.era.current()
	if radio == nil || core.queue.State().Context != eraContext(*radio) {
		return nil, nil
	}
	request := recommend.EraRequest{Radio: *radio, Exclude: videoIDSet(upcoming, history)}
	if len(history) > 0 {
		anchor := history[len(history)-1]
		request.Anchor = &anchor
	}
	tracks, err := core.engine.EraTracks(ctx, request)
	if errors.Is(err, recommend.ErrEraEmpty) {
		return nil, nil
	}
	return tracks, err
}

// videoIDSet collects the video IDs of the track lists.
func videoIDSet(lists ...[]music.Track) map[string]bool {
	ids := map[string]bool{}
	for _, tracks := range lists {
		for _, track := range tracks {
			ids[track.VideoID] = true
		}
	}
	return ids
}
