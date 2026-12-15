package mobile

import (
	"context"
	"errors"
	"strings"
	"sync"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

// vibeContextPrefix starts the queue context of a playing vibe mix:
// "vibe:<phrase in lower case>", for example "vibe:rainy sunday".
const vibeContextPrefix = "vibe:"

// vibeSession is the one vibe mix the queue may be playing.
type vibeSession struct {
	mutex  sync.Mutex
	phrase string
}

func (session *vibeSession) current() string {
	session.mutex.Lock()
	defer session.mutex.Unlock()
	return session.phrase
}

func (session *vibeSession) set(phrase string) {
	session.mutex.Lock()
	defer session.mutex.Unlock()
	session.phrase = phrase
}

// vibeContext is the queue context of a vibe mix.
func vibeContext(vibe recommend.Vibe) string {
	return vibeContextPrefix + strings.ToLower(vibe.Phrase)
}

// VibeInterpret reads a phrase such as "rainy sunday" and returns the
// recommend.Vibe JSON: the mix's name, colour themes, steering and searches. It
// needs no network, so a screen can show the name and colours while the mix is
// still being built.
func (core *Core) VibeInterpret(phrase string) (string, error) {
	return encode(recommend.InterpretVibe(phrase))
}

// VibeMix builds a mix for a phrase from YouTube Music searches, matching
// playlists, the user's own songs that fit and their taste, and returns the
// recommend.VibeMix JSON (the vibe and about 40 tracks). It does not touch the
// queue; VibePlay plays what it returned. It fails with "no songs found" when
// the phrase finds nothing.
func (core *Core) VibeMix(phrase string) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	mix, err := core.engine.VibeTracks(core.ctx, recommend.VibeRequest{Phrase: phrase})
	return encodeResult(mix, err)
}

// VibePlay replaces the queue with the tracks of a vibe mix (a JSON array, as
// VibeMix returned them) and starts at startIndex. The queue's context is
// "vibe:<phrase>", and while it runs low autoplay extends the mix from the
// phrase instead of using the normal radio. It returns the queue.State JSON.
func (core *Core) VibePlay(phrase, tracksJSON string, startIndex int) (string, error) {
	var tracks []music.Track
	err := decode(tracksJSON, &tracks)
	if err != nil {
		return "", err
	}
	vibe := recommend.InterpretVibe(phrase)
	if vibe.Phrase == "" {
		return "", recommend.ErrVibePhrase
	}
	core.vibe.set(vibe.Phrase)
	state := core.queue.Play(tracks, music.ItemKindSong, startIndex, vibeContext(vibe))
	return mustEncode(state), nil
}

// extendVibe returns the songs autoplay adds while a vibe mix plays: more for
// the phrase, leaving out what was queued or played. It returns nothing, so
// the normal autoplay takes over, when the queue is not playing the current
// vibe mix.
func (core *Core) extendVibe(ctx context.Context, upcoming, history []music.Track) ([]music.Track, error) {
	phrase := core.vibe.current()
	if phrase == "" || core.queue.State().Context != vibeContext(recommend.Vibe{Phrase: phrase}) {
		return nil, nil
	}
	request := recommend.VibeRequest{Phrase: phrase, Exclude: videoIDSet(upcoming, history), Limit: vibeExtendCount}
	if len(history) > 0 {
		anchor := history[len(history)-1]
		request.Anchor = &anchor
	}
	mix, err := core.engine.VibeTracks(ctx, request)
	if errors.Is(err, recommend.ErrVibeEmpty) {
		return nil, nil
	}
	return mix.Tracks, err
}

// vibeExtendCount is how many songs one autoplay extension of a vibe mix adds.
const vibeExtendCount = 15
