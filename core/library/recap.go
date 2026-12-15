package library

import (
	"cmp"
	"context"
	"fmt"
	"slices"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// recapDayLayout is how RecapDay.Date is written.
const recapDayLayout = "2006-01-02"

// RecapTotals sums up the listening of one period. Listening time comes from how far each
// play got, not from the length of the tracks, and plays that never got past the start are
// left out. Podcast episodes count towards time and plays, but not towards songs, artists or the top lists.
type RecapTotals struct {
	ListeningSeconds int64 `json:"listeningSeconds"`
	Plays            int   `json:"plays"`
	DistinctSongs    int   `json:"distinctSongs"`
	DistinctArtists  int   `json:"distinctArtists"`
}

// RecapSong is a song with the time spent on it.
type RecapSong struct {
	Track            music.Track `json:"track"`
	ListeningSeconds int64       `json:"listeningSeconds"`
	PlayCount        int         `json:"playCount"`
}

// RecapArtist is an artist with the time spent on their songs. Every credited artist of a song
// gets all of its time. Thumbnails are the cover of the artist's most listened song.
type RecapArtist struct {
	Artist           music.Artist      `json:"artist"`
	Thumbnails       []music.Thumbnail `json:"thumbnails"`
	ListeningSeconds int64             `json:"listeningSeconds"`
	PlayCount        int               `json:"playCount"`
}

// RecapAlbum is an album with the time spent on its songs. Artists and thumbnails are those of
// the album's most listened song.
type RecapAlbum struct {
	Album            music.Album       `json:"album"`
	Artists          []music.Artist    `json:"artists"`
	Thumbnails       []music.Thumbnail `json:"thumbnails"`
	ListeningSeconds int64             `json:"listeningSeconds"`
	PlayCount        int               `json:"playCount"`
}

// RecapDay is the listening of one local calendar day.
type RecapDay struct {
	// Date is the local day as 2026-03-01.
	Date             string `json:"date"`
	ListeningSeconds int64  `json:"listeningSeconds"`
	Plays            int    `json:"plays"`
}

// Recap is the listening of one period, compared to the period before it.
type Recap struct {
	Since         time.Time `json:"since"`
	Until         time.Time `json:"until"`
	PreviousSince time.Time `json:"previousSince"`
	PreviousUntil time.Time `json:"previousUntil"`

	Totals   RecapTotals `json:"totals"`
	Previous RecapTotals `json:"previous"`

	TopSongs   []RecapSong   `json:"topSongs"`
	TopArtists []RecapArtist `json:"topArtists"`
	TopAlbums  []RecapAlbum  `json:"topAlbums"`

	// Days lists the days with any listening, oldest first.
	Days []RecapDay `json:"days"`
	// BusiestDay is the day with the most listening time; nil without any listening.
	BusiestDay *RecapDay `json:"busiestDay"`
}

// trackStat is what one track was listened to in a period.
type trackStat struct {
	track   music.Track
	isSong  bool
	seconds int64
	plays   int
}

// PeriodRecap is Recap for the calendar period around now, using the library's clock.
func (library *Library) PeriodRecap(ctx context.Context, period RecapPeriod, location *time.Location, limit int) (Recap, error) {
	options, err := RecapOptionsFor(period, library.now(), location)
	if err != nil {
		return Recap{}, err
	}
	options.Limit = limit
	return library.Recap(ctx, options)
}

// Recap sums up the listening between options.Since and options.Until and compares it to the
// period before.
func (library *Library) Recap(ctx context.Context, options RecapOptions) (Recap, error) {
	options, err := options.withDefaults()
	if err != nil {
		return Recap{}, err
	}
	stats, err := library.recapTrackStats(ctx, options.Since, options.Until)
	if err != nil {
		return Recap{}, err
	}
	previousStats, err := library.recapTrackStats(ctx, options.PreviousSince, options.PreviousUntil)
	if err != nil {
		return Recap{}, err
	}
	days, err := library.recapDays(ctx, options)
	if err != nil {
		return Recap{}, err
	}
	songs := rankedSongStats(stats)
	return Recap{
		Since:         options.Since,
		Until:         options.Until,
		PreviousSince: options.PreviousSince,
		PreviousUntil: options.PreviousUntil,
		Totals:        recapTotalsOf(stats),
		Previous:      recapTotalsOf(previousStats),
		TopSongs:      topSongs(songs, options.Limit),
		TopArtists:    topArtists(songs, options.Limit),
		TopAlbums:     topAlbums(songs, options.Limit),
		Days:          days,
		BusiestDay:    busiestDay(days),
	}, nil
}

// recapTrackStats groups the plays of a window by track in SQL.
func (library *Library) recapTrackStats(ctx context.Context, since, until time.Time) ([]trackStat, error) {
	rows, err := library.db.QueryContext(ctx, `SELECT SUM(p.progress_seconds), COUNT(*), t.kind, `+trackColumns+`
		FROM play p JOIN track t ON t.video_id = p.video_id
		WHERE p.progress_seconds > 0 AND p.started_at >= ? AND p.started_at < ?
		GROUP BY t.video_id`, FormatTime(since), FormatTime(until))
	if err != nil {
		return nil, fmt.Errorf("library: query recap tracks: %w", err)
	}
	defer func() { _ = rows.Close() }()

	stats := []trackStat{}
	for rows.Next() {
		var stat trackStat
		var kind string
		stat.track, err = scanTrack(rows, &stat.seconds, &stat.plays, &kind)
		if err != nil {
			return nil, fmt.Errorf("library: %w", err)
		}
		stat.isSong = kind != string(music.ItemKindEpisode)
		stats = append(stats, stat)
	}
	err = rows.Err()
	if err != nil {
		return nil, fmt.Errorf("library: read recap tracks: %w", err)
	}
	return stats, nil
}

// recapDays buckets the plays of the window into local days. SQLite cannot do this with
// daylight saving time, so the plays come as bare timestamps and seconds.
func (library *Library) recapDays(ctx context.Context, options RecapOptions) ([]RecapDay, error) {
	rows, err := library.db.QueryContext(ctx, `SELECT started_at, progress_seconds FROM play
		WHERE progress_seconds > 0 AND started_at >= ? AND started_at < ?`,
		FormatTime(options.Since), FormatTime(options.Until))
	if err != nil {
		return nil, fmt.Errorf("library: query recap days: %w", err)
	}
	defer func() { _ = rows.Close() }()

	daysByDate := map[string]*RecapDay{}
	for rows.Next() {
		var startedAt string
		var progressSeconds int64
		err = rows.Scan(&startedAt, &progressSeconds)
		if err != nil {
			return nil, fmt.Errorf("library: scan recap day: %w", err)
		}
		err = addToRecapDay(daysByDate, startedAt, progressSeconds, options.Location)
		if err != nil {
			return nil, err
		}
	}
	err = rows.Err()
	if err != nil {
		return nil, fmt.Errorf("library: read recap days: %w", err)
	}
	return sortedRecapDays(daysByDate), nil
}

func addToRecapDay(daysByDate map[string]*RecapDay, startedAt string, progressSeconds int64, location *time.Location) error {
	startedTime, err := ParseTime(startedAt)
	if err != nil {
		return err
	}
	date := startedTime.In(location).Format(recapDayLayout)
	day, found := daysByDate[date]
	if !found {
		day = &RecapDay{Date: date}
		daysByDate[date] = day
	}
	day.ListeningSeconds += progressSeconds
	day.Plays++
	return nil
}

func sortedRecapDays(daysByDate map[string]*RecapDay) []RecapDay {
	days := make([]RecapDay, 0, len(daysByDate))
	for _, day := range daysByDate {
		days = append(days, *day)
	}
	slices.SortFunc(days, func(first, second RecapDay) int {
		return cmp.Compare(first.Date, second.Date)
	})
	return days
}

// busiestDay returns the day with the most listening time; the earliest wins a tie.
func busiestDay(days []RecapDay) *RecapDay {
	var busiest *RecapDay
	for index := range days {
		if busiest == nil || days[index].ListeningSeconds > busiest.ListeningSeconds {
			busiest = &days[index]
		}
	}
	if busiest == nil {
		return nil
	}
	copied := *busiest
	return &copied
}

func recapTotalsOf(stats []trackStat) RecapTotals {
	totals := RecapTotals{}
	artistKeys := map[string]bool{}
	for _, stat := range stats {
		totals.ListeningSeconds += stat.seconds
		totals.Plays += stat.plays
		if !stat.isSong {
			continue
		}
		totals.DistinctSongs++
		for _, artist := range stat.track.Artists {
			artistKeys[recapArtistKey(artist)] = true
		}
	}
	delete(artistKeys, "")
	totals.DistinctArtists = len(artistKeys)
	return totals
}

// recapArtistKey identifies an artist by ID, or by name when YouTube Music does not link them.
func recapArtistKey(artist music.Artist) string {
	if artist.ID != "" {
		return artist.ID
	}
	if artist.Name == "" {
		return ""
	}
	return "name:" + artist.Name
}

// rankedSongStats keeps the songs, the most listened first.
func rankedSongStats(stats []trackStat) []trackStat {
	songs := []trackStat{}
	for _, stat := range stats {
		if stat.isSong {
			songs = append(songs, stat)
		}
	}
	slices.SortFunc(songs, func(first, second trackStat) int {
		return cmp.Or(
			cmp.Compare(second.seconds, first.seconds),
			cmp.Compare(second.plays, first.plays),
			cmp.Compare(first.track.VideoID, second.track.VideoID),
		)
	})
	return songs
}

func topSongs(songs []trackStat, limit int) []RecapSong {
	top := []RecapSong{}
	for _, song := range songs[:min(limit, len(songs))] {
		top = append(top, RecapSong{Track: song.track, ListeningSeconds: song.seconds, PlayCount: song.plays})
	}
	return top
}

// topArtists ranks the artists of songs, which must be ordered most listened first.
func topArtists(songs []trackStat, limit int) []RecapArtist {
	byKey := map[string]*RecapArtist{}
	ordered := []*RecapArtist{}
	for _, song := range songs {
		for _, artist := range song.track.Artists {
			key := recapArtistKey(artist)
			if key == "" {
				continue
			}
			entry, found := byKey[key]
			if !found {
				entry = &RecapArtist{Artist: artist, Thumbnails: song.track.Thumbnails}
				byKey[key] = entry
				ordered = append(ordered, entry)
			}
			entry.ListeningSeconds += song.seconds
			entry.PlayCount += song.plays
		}
	}
	slices.SortStableFunc(ordered, func(first, second *RecapArtist) int {
		return cmp.Or(
			cmp.Compare(second.ListeningSeconds, first.ListeningSeconds),
			cmp.Compare(second.PlayCount, first.PlayCount),
		)
	})
	top := []RecapArtist{}
	for _, entry := range ordered[:min(limit, len(ordered))] {
		top = append(top, *entry)
	}
	return top
}

// topAlbums ranks the albums of songs, which must be ordered most listened first.
func topAlbums(songs []trackStat, limit int) []RecapAlbum {
	byID := map[string]*RecapAlbum{}
	ordered := []*RecapAlbum{}
	for _, song := range songs {
		if song.track.Album == nil || song.track.Album.ID == "" {
			continue
		}
		entry, found := byID[song.track.Album.ID]
		if !found {
			entry = &RecapAlbum{Album: *song.track.Album, Artists: song.track.Artists, Thumbnails: song.track.Thumbnails}
			byID[song.track.Album.ID] = entry
			ordered = append(ordered, entry)
		}
		entry.ListeningSeconds += song.seconds
		entry.PlayCount += song.plays
	}
	slices.SortStableFunc(ordered, func(first, second *RecapAlbum) int {
		return cmp.Or(
			cmp.Compare(second.ListeningSeconds, first.ListeningSeconds),
			cmp.Compare(second.PlayCount, first.PlayCount),
		)
	})
	top := []RecapAlbum{}
	for _, entry := range ordered[:min(limit, len(ordered))] {
		top = append(top, *entry)
	}
	return top
}
