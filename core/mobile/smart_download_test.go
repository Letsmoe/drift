package mobile

import (
	"slices"
	"testing"

	"github.com/letsmoe/drift/core/download"
	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

func smartStatusOf(t *testing.T, core *Core) download.SmartStatus {
	t.Helper()
	encoded, err := core.SmartDownloadStatus()
	if err != nil {
		t.Fatal(err)
	}
	return decodeInto[download.SmartStatus](t, encoded)
}

func TestSmartDownloadsAreOffWithTheDefaultLimitUntilEnabled(t *testing.T) {
	core, _ := openTestCore(t)

	status := smartStatusOf(t, core)

	wantLimit := int64(download.DefaultSmartLimitMegabytes) << 20
	if status.Enabled || status.LimitBytes != wantLimit || status.TrackCount != 0 || status.UsedBytes != 0 {
		t.Errorf("status = %+v, want off with a %d byte limit", status, wantLimit)
	}
	encoded, err := core.SmartDownloadVideoIDs()
	if err != nil || encoded != "[]" {
		t.Errorf("video IDs = %q (err %v), want []", encoded, err)
	}
}

func TestEnablingSmartDownloadsQueuesLikedSongsAndTheLimitIsStored(t *testing.T) {
	core, _ := openTestCore(t)
	core.SetAllowDownloads(false)
	err := core.library.SetRating(t.Context(), music.Track{VideoID: "vid1", Title: "One"}, music.ItemKindSong, library.RatingLike)
	if err != nil {
		t.Fatal(err)
	}

	err = core.SetSmartDownloadLimit(750)
	if err != nil {
		t.Fatal(err)
	}
	err = core.SetSmartDownloads(true)
	if err != nil {
		t.Fatal(err)
	}

	status := smartStatusOf(t, core)
	if !status.Enabled || status.LimitBytes != int64(750)<<20 || status.TrackCount != 1 {
		t.Errorf("status = %+v, want on, 750 MB and one track", status)
	}
	encoded, err := core.SmartDownloadVideoIDs()
	if err != nil {
		t.Fatal(err)
	}
	if videoIDs := decodeInto[[]string](t, encoded); !slices.Equal(videoIDs, []string{"vid1"}) {
		t.Errorf("video IDs = %v, want vid1", videoIDs)
	}

	err = core.SetSmartDownloads(false)
	if err != nil {
		t.Fatal(err)
	}
	if status = smartStatusOf(t, core); status.Enabled || status.TrackCount != 0 {
		t.Errorf("status after turning off = %+v", status)
	}
}

func TestSmartDownloadLimitBelowTheMinimumIsRefused(t *testing.T) {
	core, _ := openTestCore(t)

	err := core.SetSmartDownloadLimit(10)

	if err == nil {
		t.Error("a 10 MB limit should be refused")
	}
}
