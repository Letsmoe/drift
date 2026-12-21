package queue

import (
	"context"
	"errors"
	"net"
	"slices"

	"github.com/letsmoe/drift/core/music"
)

// extensionRequest is what one Extender call is given, plus the queue
// generation it was made for.
type extensionRequest struct {
	generation int
	upcoming   []music.Track
	history    []music.Track
}

// extensionRequestLocked returns a request when the queue should be extended,
// and marks an extension as running. It returns nil otherwise.
func (queue *Queue) extensionRequestLocked() *extensionRequest {
	if queue.extender == nil || queue.extending || !queue.autoplay || queue.repeat != RepeatOff {
		return nil
	}
	if queue.index < 0 || len(queue.items)-queue.index-1 >= autoplayThreshold {
		return nil
	}
	queue.extending = true
	historyStart := max(0, queue.index+1-historyLimit)
	return &extensionRequest{
		generation: queue.generation,
		upcoming:   queue.tracksLocked(queue.index+1, len(queue.items)),
		history:    queue.tracksLocked(historyStart, queue.index+1),
	}
}

func (queue *Queue) tracksLocked(from, to int) []music.Track {
	tracks := make([]music.Track, 0, to-from)
	for _, queued := range queue.items[from:to] {
		tracks = append(tracks, queued.entry.Track)
	}
	return tracks
}

func (queue *Queue) startExtension(request *extensionRequest) {
	if request == nil {
		return
	}
	go queue.runExtension(*request)
}

func (queue *Queue) runExtension(request extensionRequest) {
	tracks, err := queue.extender.Extend(context.Background(), request.upcoming, request.history)
	if err != nil {
		queue.logExtensionFailure(err)
	}
	queue.finishExtension(request.generation, tracks, err == nil)
}

// logExtensionFailure keeps being offline quiet: autoplay simply has nothing to add then.
func (queue *Queue) logExtensionFailure(err error) {
	var networkError net.Error
	if errors.As(err, &networkError) {
		queue.logger.Debug("queue: autoplay extension skipped, offline", "error", err)
		return
	}
	queue.logger.Error("queue: autoplay extension failed", "error", err)
}

// finishExtension appends the extension to the queue it was made for. When the
// queue was replaced meanwhile the result is dropped and the new queue is
// checked for needing an extension of its own.
func (queue *Queue) finishExtension(generation int, tracks []music.Track, succeeded bool) {
	queue.mutex.Lock()
	queue.extending = false
	if generation != queue.generation {
		request := queue.extensionRequestLocked()
		queue.mutex.Unlock()
		queue.startExtension(request)
		return
	}
	if !succeeded {
		queue.mutex.Unlock()
		return
	}
	queue.appendAutoplayLocked(tracks)
	queue.renumberLocked()
	state := queue.stateLocked()
	queue.mutex.Unlock()
	queue.notify(state)
}

// RefreshRecommendations drops the upcoming autoplay and magic shuffle entries,
// forgets extensions still running, and asks for new ones, so they follow
// whatever the Extender and Recommender do now (for example a changed steering).
func (queue *Queue) RefreshRecommendations() State {
	return queue.apply(func() bool {
		queue.generation++
		queue.magicPending = queue.magic
		upcoming := slices.DeleteFunc(slices.Clone(queue.items[queue.index+1:]), func(queued item) bool {
			return queued.entry.Autoplay || queued.entry.Magic
		})
		queue.items = append(queue.items[:queue.index+1], upcoming...)
		return true
	})
}

// ApplyHidden is called after songs or artists were hidden or unhidden. It
// removes the upcoming autoplay and magic entries that are hidden now (the
// user never asked for those), keeps everything the user queued, and sends the
// new State so clients see which entries are hidden.
func (queue *Queue) ApplyHidden() State {
	return queue.dropUpcomingRecommendations(queue.hiddenLocked)
}

// ApplyUnavailable is called after the set of unavailable videos changed. Like
// ApplyHidden it removes upcoming autoplay and magic entries that cannot play
// now, keeps what the user queued and sends the new State.
func (queue *Queue) ApplyUnavailable() State {
	return queue.dropUpcomingRecommendations(queue.unavailableLocked)
}

func (queue *Queue) dropUpcomingRecommendations(drop func(Entry) bool) State {
	return queue.apply(func() bool {
		upcoming := slices.DeleteFunc(slices.Clone(queue.items[queue.index+1:]), func(queued item) bool {
			return (queued.entry.Autoplay || queued.entry.Magic) && drop(queued.entry)
		})
		queue.items = append(queue.items[:queue.index+1], upcoming...)
		return true
	})
}

func (queue *Queue) appendAutoplayLocked(tracks []music.Track) {
	known := queue.knownVideoIDsLocked()
	for _, track := range tracks {
		if known[track.VideoID] {
			continue
		}
		known[track.VideoID] = true
		queue.insertLocked(len(queue.items), []music.Track{track}, true, queue.endOrderLocked())
	}
}

// knownVideoIDsLocked covers the current and upcoming entries.
func (queue *Queue) knownVideoIDsLocked() map[string]bool {
	known := map[string]bool{}
	for position := max(queue.index, 0); position < len(queue.items); position++ {
		known[queue.items[position].entry.Track.VideoID] = true
	}
	return known
}
