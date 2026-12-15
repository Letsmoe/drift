package mobile

import (
	"context"
	"errors"
	"sync"

	"github.com/letsmoe/drift/core/music"
	"github.com/letsmoe/drift/core/recommend"
)

// holeContextPrefix starts the queue context of a played rabbit hole; the hole
// ID follows.
const holeContextPrefix = "hole:"

var errNoHole = errors.New("no rabbit hole started")

// holeSession is the one rabbit hole the app is looking at or playing.
type holeSession struct {
	// operation serializes the calls that change the hole, which may wait on
	// the network; fields guards the values below and is only held briefly, so
	// reading the state never waits for a running extension.
	operation sync.Mutex
	fields    sync.Mutex
	hole      *recommend.Hole
	// queuedSteps is how many steps from the start of the hole the queue
	// already holds; autoplay adds the steps beyond.
	queuedSteps int
}

func (session *holeSession) current() *recommend.Hole {
	session.fields.Lock()
	defer session.fields.Unlock()
	return session.hole
}

func (session *holeSession) set(hole recommend.Hole, queuedSteps int) {
	session.fields.Lock()
	defer session.fields.Unlock()
	session.hole = &hole
	session.queuedSteps = queuedSteps
}

func (session *holeSession) queued() int {
	session.fields.Lock()
	defer session.fields.Unlock()
	return session.queuedSteps
}

func holeContext(hole recommend.Hole) string {
	return holeContextPrefix + hole.ID
}

// HoleStart starts a rabbit hole at an artist (browse ID) and makes it the
// current one. It returns the recommend.Hole JSON: a chain of related artists,
// each step with the artist, 3 top songs and the candidates it could have been.
func (core *Core) HoleStart(artistID string) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	core.hole.operation.Lock()
	defer core.hole.operation.Unlock()
	hole, err := core.engine.StartHole(core.ctx, artistID)
	if err != nil {
		return "", err
	}
	core.hole.set(hole, 0)
	return encode(hole)
}

// HoleExtend adds up to steps steps to the current hole and returns it. The
// hole's Ended flag says when there is nothing left to add.
func (core *Core) HoleExtend(steps int) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	core.hole.operation.Lock()
	defer core.hole.operation.Unlock()
	hole := core.hole.current()
	if hole == nil {
		return "", errNoHole
	}
	extended, err := core.engine.ExtendHole(core.ctx, *hole, steps)
	if err != nil {
		return "", err
	}
	core.hole.set(extended, core.hole.queued())
	return encode(extended)
}

// HoleChoose picks another candidate for a step of the current hole and
// rebuilds the steps after it, then returns the hole. Steps from stepIndex on
// count as not queued, so autoplay continues with the new branch.
func (core *Core) HoleChoose(stepIndex, candidateIndex int) (string, error) {
	if core.engine == nil {
		return "", errRecommendUnavailable
	}
	core.hole.operation.Lock()
	defer core.hole.operation.Unlock()
	hole := core.hole.current()
	if hole == nil {
		return "", errNoHole
	}
	branched, err := core.engine.ChooseHoleBranch(core.ctx, *hole, stepIndex, candidateIndex)
	if err != nil {
		return "", err
	}
	core.hole.set(branched, min(core.hole.queued(), stepIndex))
	return encode(branched)
}

// HoleState returns the current recommend.Hole JSON, or "null" before one was
// started. It never waits for a running extension, and autoplay extends the
// hole while it plays, so read it again when the queue changes.
func (core *Core) HoleState() string {
	return mustEncode(core.hole.current())
}

// HolePlay replaces the queue with the songs of the current hole from step
// fromStep on and starts the first one. The queue's context is "hole:<id>", and
// while the queue runs low autoplay extends the hole instead of using the
// radio. It returns the new queue.State JSON.
func (core *Core) HolePlay(fromStep int) (string, error) {
	return core.HolePlayTrack(fromStep, 0)
}

// HolePlayTrack is HolePlay starting at one song of the step: trackIndex is
// its position among that step's songs (clamped to them). The step's earlier
// songs stay in the queue before it.
func (core *Core) HolePlayTrack(fromStep, trackIndex int) (string, error) {
	core.hole.operation.Lock()
	defer core.hole.operation.Unlock()
	hole := core.hole.current()
	if hole == nil {
		return "", errNoHole
	}
	tracks := hole.TracksFrom(fromStep)
	if len(tracks) == 0 {
		return "", errNoHole
	}
	startIndex := stepTrackIndex(*hole, fromStep, trackIndex)
	state := core.queue.Play(tracks, music.ItemKindSong, startIndex, holeContext(*hole))
	core.hole.set(*hole, len(hole.Steps))
	return mustEncode(state), nil
}

// stepTrackIndex is where a song of step fromStep sits in hole.TracksFrom(fromStep),
// which starts with that step's songs.
func stepTrackIndex(hole recommend.Hole, fromStep, trackIndex int) int {
	if fromStep < 0 || fromStep >= len(hole.Steps) {
		return 0
	}
	return max(0, min(trackIndex, len(hole.Steps[fromStep].Tracks)-1))
}

// extendHole returns the songs autoplay adds while a rabbit hole plays: the
// steps the queue does not hold yet, after extending the hole when it has none.
// It returns nothing, so the normal autoplay takes over, when the queue is not
// playing the current hole or the hole has ended.
func (core *Core) extendHole(ctx context.Context) ([]music.Track, error) {
	core.hole.operation.Lock()
	defer core.hole.operation.Unlock()
	hole := core.hole.current()
	if hole == nil || core.queue.State().Context != holeContext(*hole) {
		return nil, nil
	}
	queued := core.hole.queued()
	if len(hole.Steps) <= queued {
		extended, err := core.engine.ExtendHole(ctx, *hole, recommend.HoleExtensionSteps)
		if err != nil {
			return nil, err
		}
		hole = &extended
	}
	core.hole.set(*hole, len(hole.Steps))
	return hole.TracksFrom(queued), nil
}
