package download

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

const (
	smartEnabledKey = "smart_downloads.enabled"
	smartLimitKey   = "smart_downloads.limit_megabytes"

	// DefaultSmartLimitMegabytes is the storage limit until the user sets one.
	DefaultSmartLimitMegabytes = 2048
	// MinimumSmartLimitMegabytes is the smallest limit SetSmartLimit accepts.
	MinimumSmartLimitMegabytes = 100

	smartTitle          = "Smart downloads"
	smartTopPlayedCount = 100
	smartPlayWindow     = 90 * 24 * time.Hour
	smartLikeWindow     = 30 * 24 * time.Hour

	bytesPerMegabyte = 1 << 20
	// estimatedBytesPerSecond is 160 kbit/s, about what YouTube's best audio stream
	// carries; it stands in for the real size until a file exists.
	estimatedBytesPerSecond = 160_000 / 8
	// estimatedTrackSeconds is the length assumed for tracks without a duration.
	estimatedTrackSeconds = 240
)

var errSmartDisabled = errors.New("download: smart downloads are off")

// smartCandidate is a track the smart set may hold, with what it takes on disk.
type smartCandidate struct {
	track     music.Track
	sizeBytes int64
}

// SmartStatus reports whether smart downloads are on, their limit and what the set takes.
func (manager *Manager) SmartStatus(ctx context.Context) (SmartStatus, error) {
	status := SmartStatus{}
	var err error
	status.Enabled, err = manager.smartEnabled(ctx)
	if err != nil {
		return SmartStatus{}, err
	}
	limitMegabytes, err := manager.smartLimitMegabytes(ctx)
	if err != nil {
		return SmartStatus{}, err
	}
	status.LimitBytes = int64(limitMegabytes) * bytesPerMegabyte
	err = manager.db.QueryRowContext(ctx, `SELECT COUNT(ct.video_id), COALESCE(SUM(d.state = 'done'), 0),
			COALESCE(SUM(CASE WHEN d.state = 'done' THEN d.size_bytes ELSE 0 END), 0)
		FROM download_collection_track ct JOIN download d ON d.video_id = ct.video_id
		WHERE ct.collection_kind = ? AND ct.collection_id = ?`, string(CollectionSmart), SmartID).
		Scan(&status.TrackCount, &status.DoneCount, &status.UsedBytes)
	if err != nil {
		return SmartStatus{}, fmt.Errorf("download: smart status: %w", err)
	}
	return status, nil
}

// SetSmartEnabled turns smart downloads on, which computes and downloads the set
// right away, or off, which removes the downloads nothing else needs.
func (manager *Manager) SetSmartEnabled(ctx context.Context, enabled bool) error {
	err := manager.library.SetSetting(ctx, smartEnabledKey, boolSetting(enabled))
	if err != nil {
		return err
	}
	ref := CollectionRef{Kind: CollectionSmart, ID: SmartID}
	if enabled {
		return manager.syncCollection(ctx, ref, &enabled)
	}
	manager.syncMutex.Lock()
	defer manager.syncMutex.Unlock()
	return manager.removeCollection(ctx, ref)
}

// SetSmartLimit sets the storage limit in megabytes and, when smart downloads are
// on, fits the set to it.
func (manager *Manager) SetSmartLimit(ctx context.Context, megabytes int) error {
	if megabytes < MinimumSmartLimitMegabytes {
		return fmt.Errorf("download: smart limit must be at least %d MB", MinimumSmartLimitMegabytes)
	}
	err := manager.library.SetSetting(ctx, smartLimitKey, strconv.Itoa(megabytes))
	if err != nil {
		return err
	}
	enabled, err := manager.smartEnabled(ctx)
	if err != nil || !enabled {
		return err
	}
	return manager.RefreshCollection(ctx, CollectionRef{Kind: CollectionSmart, ID: SmartID})
}

// SmartVideoIDs lists the videos of the smart set, highest priority first.
func (manager *Manager) SmartVideoIDs(ctx context.Context) ([]string, error) {
	rows, err := manager.db.QueryContext(ctx, `SELECT video_id FROM download_collection_track
		WHERE collection_kind = ? AND collection_id = ? ORDER BY position`, string(CollectionSmart), SmartID)
	if err != nil {
		return nil, fmt.Errorf("download: list smart tracks: %w", err)
	}
	videoIDs, err := scanVideoIDs(rows)
	if videoIDs == nil {
		videoIDs = []string{}
	}
	return videoIDs, err
}

func boolSetting(value bool) string {
	if value {
		return "1"
	}
	return "0"
}

func (manager *Manager) smartEnabled(ctx context.Context) (bool, error) {
	value, found, err := manager.library.Setting(ctx, smartEnabledKey)
	if err != nil || !found {
		return false, err
	}
	return value == "1", nil
}

func (manager *Manager) smartLimitMegabytes(ctx context.Context) (int, error) {
	value, found, err := manager.library.Setting(ctx, smartLimitKey)
	if err != nil {
		return 0, err
	}
	if !found {
		return DefaultSmartLimitMegabytes, nil
	}
	megabytes, err := strconv.Atoi(value)
	if err != nil || megabytes < MinimumSmartLimitMegabytes {
		return DefaultSmartLimitMegabytes, nil
	}
	return megabytes, nil
}

// smartContents computes the smart set: recent likes first, then the most played
// songs, as many as fit the limit.
func (manager *Manager) smartContents(ctx context.Context) (contents, error) {
	enabled, err := manager.smartEnabled(ctx)
	if err != nil {
		return contents{}, err
	}
	if !enabled {
		return contents{}, errSmartDisabled
	}
	limitMegabytes, err := manager.smartLimitMegabytes(ctx)
	if err != nil {
		return contents{}, err
	}
	tracks, err := manager.smartPriorityTracks(ctx)
	if err != nil {
		return contents{}, err
	}
	sizes, err := manager.finishedSizes(ctx)
	if err != nil {
		return contents{}, err
	}
	candidates := smartCandidates(tracks, sizes)
	fitted := fitToLimit(candidates, int64(limitMegabytes)*bytesPerMegabyte)
	return contents{title: smartTitle, tracks: fitted}, nil
}

// smartPriorityTracks lists the tracks the set wants, most wanted first and
// without repeats or disliked tracks.
func (manager *Manager) smartPriorityTracks(ctx context.Context) ([]music.Track, error) {
	now := manager.now()
	liked, err := manager.library.LikedTracksSince(ctx, now.Add(-smartLikeWindow))
	if err != nil {
		return nil, err
	}
	// The end of a window is exclusive, so a play that began in this very millisecond needs the extra second.
	played, err := manager.library.MostPlayedSongs(ctx, now.Add(-smartPlayWindow), now.Add(time.Second), smartTopPlayedCount)
	if err != nil {
		return nil, err
	}
	played, err = manager.withoutDisliked(ctx, played)
	if err != nil {
		return nil, err
	}
	return downloadableTracks(withoutHidden(manager.library, append(liked, played...))), nil
}

// withoutHidden drops songs the user hid, themselves or through an artist.
func withoutHidden(lib *library.Library, tracks []music.Track) []music.Track {
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range tracks {
		if !lib.IsHidden(track) {
			kept = append(kept, track)
		}
	}
	return kept
}

func (manager *Manager) withoutDisliked(ctx context.Context, tracks []music.Track) ([]music.Track, error) {
	videoIDs := make([]string, 0, len(tracks))
	for _, track := range tracks {
		videoIDs = append(videoIDs, track.VideoID)
	}
	ratings, err := manager.library.Ratings(ctx, videoIDs)
	if err != nil {
		return nil, err
	}
	kept := make([]music.Track, 0, len(tracks))
	for _, track := range tracks {
		if ratings[track.VideoID] != library.RatingDislike {
			kept = append(kept, track)
		}
	}
	return kept, nil
}

// finishedSizes maps finished downloads to the size of their file on disk.
func (manager *Manager) finishedSizes(ctx context.Context) (map[string]int64, error) {
	rows, err := manager.db.QueryContext(ctx, `SELECT video_id, size_bytes FROM download WHERE state = 'done' AND size_bytes > 0`)
	if err != nil {
		return nil, fmt.Errorf("download: read sizes: %w", err)
	}
	defer func() { _ = rows.Close() }()
	sizes := map[string]int64{}
	for rows.Next() {
		var videoID string
		var sizeBytes int64
		err = rows.Scan(&videoID, &sizeBytes)
		if err != nil {
			return nil, fmt.Errorf("download: scan size: %w", err)
		}
		sizes[videoID] = sizeBytes
	}
	err = rows.Err()
	if err != nil {
		return nil, fmt.Errorf("download: read sizes: %w", err)
	}
	return sizes, nil
}

// smartCandidates attaches the real size of finished downloads, or an estimate.
func smartCandidates(tracks []music.Track, finishedSizes map[string]int64) []smartCandidate {
	candidates := make([]smartCandidate, 0, len(tracks))
	for _, track := range tracks {
		sizeBytes, finished := finishedSizes[track.VideoID]
		if !finished {
			sizeBytes = estimateTrackBytes(track)
		}
		candidates = append(candidates, smartCandidate{track: track, sizeBytes: sizeBytes})
	}
	return candidates
}

func estimateTrackBytes(track music.Track) int64 {
	seconds := int64(track.DurationSeconds)
	if seconds <= 0 {
		seconds = estimatedTrackSeconds
	}
	return seconds * estimatedBytesPerSecond
}

// fitToLimit keeps candidates in priority order until the next one would pass the
// limit; the lower ones are dropped with it, so a bigger track never lets a
// less wanted one take its place.
func fitToLimit(candidates []smartCandidate, limitBytes int64) []music.Track {
	fitted := []music.Track{}
	var usedBytes int64
	for _, candidate := range candidates {
		if usedBytes+candidate.sizeBytes > limitBytes {
			break
		}
		usedBytes += candidate.sizeBytes
		fitted = append(fitted, candidate.track)
	}
	return fitted
}

// downloadsAllowed reports whether the app lets downloads run, e.g. it is on Wi-Fi.
func (manager *Manager) downloadsAllowed() bool {
	manager.mutex.Lock()
	defer manager.mutex.Unlock()
	return manager.allowed
}

// mayRefreshOnItsOwn is false for the smart set while downloads are vetoed, so it
// does not queue anything off Wi-Fi; the app's own actions are not held back.
func (manager *Manager) mayRefreshOnItsOwn(ref CollectionRef) bool {
	if ref.Kind != CollectionSmart {
		return true
	}
	return manager.downloadsAllowed()
}

// refreshSmartAfterPolicyChange catches the smart set up once downloads are allowed again.
func (manager *Manager) refreshSmartAfterPolicyChange() {
	if manager.ctx == nil {
		return
	}
	manager.group.Add(1)
	go func() {
		defer manager.group.Done()
		manager.refreshIfKept(CollectionRef{Kind: CollectionSmart, ID: SmartID})
	}()
}

// disableSmart switches smart downloads off in the settings, without touching the collection.
func (manager *Manager) disableSmart(ctx context.Context) error {
	return manager.library.SetSetting(ctx, smartEnabledKey, boolSetting(false))
}
