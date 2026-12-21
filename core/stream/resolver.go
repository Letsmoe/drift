// Package stream turns video IDs into playable audio: it resolves stream URLs
// through a chain of InnerTube profiles and serves them through a local proxy.
package stream

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/letsmoe/drift/core/innertube"
)

// expiryMargin renews URLs before YouTube's expiry so a long track never starts on a dying URL.
const expiryMargin = 10 * time.Minute

// ErrNoAudioFormat means a profile returned streams, but none with plain-URL audio.
var ErrNoAudioFormat = errors.New("no audio format with a plain URL")

// Stream is a resolved, directly fetchable audio stream.
type Stream struct {
	VideoID       string
	URL           string
	MimeType      string
	Bitrate       int
	ContentLength int64
	ExpiresAt     time.Time
	// Profile is the InnerTube client that produced the URL.
	Profile string
	// Loudness is YouTube's measurement of the track; Known is false without one.
	Loudness innertube.Loudness
}

type playerSource interface {
	Player(ctx context.Context, profile innertube.Profile, videoID string) (innertube.Player, error)
}

// lowQualityFloor is the lowest bitrate data saver mode accepts: Opus at
// about 50 kbit/s (itag 249) is where speech and music still hold together.
const lowQualityFloor = 48000

// quality says which format a resolve picks.
type quality int

const (
	qualityBest quality = iota
	qualityLow
)

// cacheKey keeps the streams of the two qualities apart.
type cacheKey struct {
	videoID string
	quality quality
}

// Resolver finds the audio stream for a video: the best one, or a low-bitrate
// one while data saver is on. It is safe for concurrent use.
type Resolver struct {
	players        playerSource
	profiles       []innertube.Profile
	mimePreference []string
	now            func() time.Time
	dataSaver      atomic.Bool

	cacheMutex     sync.Mutex
	cache          map[cacheKey]Stream
	loudnessMemory LoudnessMemory

	unavailableMemory UnavailableMemory
}

// ResolverOption configures a Resolver.
type ResolverOption func(*Resolver)

// WithProfiles sets the InnerTube profiles tried in order until one yields a stream.
func WithProfiles(profiles ...innertube.Profile) ResolverOption {
	return func(resolver *Resolver) {
		resolver.profiles = profiles
	}
}

// WithMimePreference sets the container preference, e.g. "audio/mp4" first for
// AVPlayer, which cannot play WebM. Within a container the highest bitrate wins.
func WithMimePreference(mimeTypes ...string) ResolverOption {
	return func(resolver *Resolver) {
		resolver.mimePreference = mimeTypes
	}
}

// NewResolver creates a resolver that uses VisionOS and prefers Opus (WebM) over AAC (MP4).
func NewResolver(players playerSource, options ...ResolverOption) *Resolver {
	resolver := &Resolver{
		players:        players,
		profiles:       []innertube.Profile{innertube.VisionOS},
		mimePreference: []string{"audio/webm", "audio/mp4"},
		now:            time.Now,
		cache:          map[cacheKey]Stream{},
	}
	for _, option := range options {
		option(resolver)
	}
	return resolver
}

// SetDataSaver turns data saver on or off. While on, [Resolver.Resolve] picks a
// low-bitrate format, about a third of the data of the best one. Streams already
// resolved stay cached per quality, so switching back and forth never serves
// the wrong one.
func (resolver *Resolver) SetDataSaver(enabled bool) {
	resolver.dataSaver.Store(enabled)
}

// DataSaver reports whether data saver is on.
func (resolver *Resolver) DataSaver() bool {
	return resolver.dataSaver.Load()
}

// Resolve returns the stream for videoID in the current mode: the best format,
// or a low-bitrate one while data saver is on.
func (resolver *Resolver) Resolve(ctx context.Context, videoID string) (Stream, error) {
	if resolver.dataSaver.Load() {
		return resolver.resolveQuality(ctx, videoID, qualityLow)
	}
	return resolver.resolveQuality(ctx, videoID, qualityBest)
}

// ResolveBest returns the best stream whatever the mode. Downloads and the
// party speaker use it: a file kept for later and a sound every phone must
// decode alike do not shrink with a data plan.
func (resolver *Resolver) ResolveBest(ctx context.Context, videoID string) (Stream, error) {
	return resolver.resolveQuality(ctx, videoID, qualityBest)
}

// resolveQuality returns a cached stream while it is fresh, otherwise asks each
// profile in order and returns the first stream found.
func (resolver *Resolver) resolveQuality(ctx context.Context, videoID string, wanted quality) (Stream, error) {
	if cached, found := resolver.cached(videoID, wanted); found {
		return cached, nil
	}

	var failures []error
	for _, profile := range resolver.profiles {
		stream, err := resolver.resolveWith(ctx, profile, videoID, wanted)
		if err == nil {
			resolver.store(stream, wanted)
			resolver.rememberLoudness(ctx, stream)
			resolver.clearUnavailable(ctx, videoID)
			return stream, nil
		}
		failures = append(failures, err)
	}
	resolver.noteUnavailable(ctx, videoID, failures)
	return Stream{}, fmt.Errorf("resolve %s: %w", videoID, errors.Join(failures...))
}

// Invalidate drops the cached streams of both qualities, e.g. after the CDN
// rejected a URL.
func (resolver *Resolver) Invalidate(videoID string) {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	delete(resolver.cache, cacheKey{videoID: videoID, quality: qualityBest})
	delete(resolver.cache, cacheKey{videoID: videoID, quality: qualityLow})
}

func (resolver *Resolver) resolveWith(ctx context.Context, profile innertube.Profile, videoID string, wanted quality) (Stream, error) {
	player, err := resolver.players.Player(ctx, profile, videoID)
	if err != nil {
		return Stream{}, err
	}

	format, found := resolver.pickAudioFormat(player.Formats, wanted)
	if !found {
		return Stream{}, fmt.Errorf("%s: %w", profile.Name, ErrNoAudioFormat)
	}

	return Stream{
		VideoID:       videoID,
		URL:           format.URL,
		MimeType:      format.MimeType,
		Bitrate:       format.Bitrate,
		ContentLength: format.ContentLength,
		ExpiresAt:     resolver.now().Add(player.ExpiresIn - expiryMargin),
		Profile:       profile.Name,
		Loudness:      player.Loudness,
	}, nil
}

func (resolver *Resolver) pickAudioFormat(formats []innertube.Format, wanted quality) (innertube.Format, bool) {
	for _, mimeType := range resolver.mimePreference {
		format, found := pickInContainer(formats, mimeType, wanted)
		if found {
			return format, true
		}
	}
	return innertube.Format{}, false
}

func pickInContainer(formats []innertube.Format, mimeType string, wanted quality) (innertube.Format, bool) {
	if wanted == qualityLow {
		return lowestAboveFloor(formats, mimeType)
	}
	return highestBitrate(formats, mimeType)
}

// lowestAboveFloor picks the smallest format that is still at or above
// [lowQualityFloor], so a track is never squeezed below what is listenable. A
// container with nothing at or above the floor gives its best, as normal mode
// would. Ties are broken like [highestBitrate], so the pick does not depend on
// YouTube's list order.
func lowestAboveFloor(formats []innertube.Format, mimeTypePrefix string) (innertube.Format, bool) {
	var lowest innertube.Format
	found := false
	for _, format := range formats {
		if !strings.HasPrefix(format.MimeType, mimeTypePrefix) || format.Bitrate < lowQualityFloor {
			continue
		}
		if !found || smallerFormat(format, lowest) {
			lowest = format
			found = true
		}
	}
	if found {
		return lowest, true
	}
	return highestBitrate(formats, mimeTypePrefix)
}

// smallerFormat orders by bitrate, lowest first; equal bitrates fall back to
// [betterFormat]'s tie-break.
func smallerFormat(candidate, lowest innertube.Format) bool {
	if candidate.Bitrate != lowest.Bitrate {
		return candidate.Bitrate < lowest.Bitrate
	}
	return betterFormat(candidate, lowest)
}

// highestBitrate picks the same format whatever order YouTube lists them in:
// the party speaker needs every phone to decode the same file, so ties on the
// bitrate are broken by size, then by the lowest itag.
func highestBitrate(formats []innertube.Format, mimeTypePrefix string) (innertube.Format, bool) {
	var best innertube.Format
	found := false
	for _, format := range formats {
		if !strings.HasPrefix(format.MimeType, mimeTypePrefix) {
			continue
		}
		if !found || betterFormat(format, best) {
			best = format
			found = true
		}
	}
	return best, found
}

func betterFormat(candidate, best innertube.Format) bool {
	if candidate.Bitrate != best.Bitrate {
		return candidate.Bitrate > best.Bitrate
	}
	if candidate.ContentLength != best.ContentLength {
		return candidate.ContentLength > best.ContentLength
	}
	return candidate.Itag < best.Itag
}

func (resolver *Resolver) cached(videoID string, wanted quality) (Stream, bool) {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()

	stream, found := resolver.cache[cacheKey{videoID: videoID, quality: wanted}]
	if !found || resolver.now().After(stream.ExpiresAt) {
		return Stream{}, false
	}
	return stream, true
}

func (resolver *Resolver) store(stream Stream, wanted quality) {
	resolver.cacheMutex.Lock()
	defer resolver.cacheMutex.Unlock()
	resolver.cache[cacheKey{videoID: stream.VideoID, quality: wanted}] = stream
}
