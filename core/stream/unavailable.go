package stream

import (
	"context"
	"errors"

	"github.com/letsmoe/drift/core/innertube"
)

// ErrUnavailable is [innertube.ErrUnavailable]: a resolve error matches it when
// YouTube refuses to play the video for this viewer, e.g. a region lock.
var ErrUnavailable = innertube.ErrUnavailable

// UnavailableMemory keeps which videos YouTube refused, so queues can skip
// them. The library implements it.
type UnavailableMemory interface {
	RememberUnavailable(ctx context.Context, videoID, reason string) error
	ForgetUnavailable(ctx context.Context, videoID string) error
}

// UseUnavailableMemory makes the resolver note every video that every profile
// refused as unavailable, and clear the note when a resolve works again.
func (resolver *Resolver) UseUnavailableMemory(memory UnavailableMemory) {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	resolver.unavailableMemory = memory
}

func (resolver *Resolver) unavailable() UnavailableMemory {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	return resolver.unavailableMemory
}

func (resolver *Resolver) clearUnavailable(ctx context.Context, videoID string) {
	memory := resolver.unavailable()
	if memory == nil {
		return
	}
	// Losing the clearing only keeps a song skipped until the note expires.
	_ = memory.ForgetUnavailable(ctx, videoID)
}

// noteUnavailable remembers videoID when every failure is a permanent
// refusal. One profile failing otherwise (a bot check, a network error) could
// still be hiding a playable video, so then nothing is noted.
func (resolver *Resolver) noteUnavailable(ctx context.Context, videoID string, failures []error) {
	memory := resolver.unavailable()
	if memory == nil || len(failures) == 0 {
		return
	}
	for _, failure := range failures {
		if !errors.Is(failure, ErrUnavailable) {
			return
		}
	}
	var refusal *innertube.PlayabilityError
	reason := ""
	if errors.As(failures[0], &refusal) {
		reason = refusal.Reason
	}
	_ = memory.RememberUnavailable(ctx, videoID, reason)
}
