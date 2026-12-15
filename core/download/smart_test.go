package download

import (
	"slices"
	"sync/atomic"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/library"
	"github.com/letsmoe/drift/core/music"
)

func smartTrack(videoID string, durationSeconds int) music.Track {
	return music.Track{VideoID: videoID, Title: videoID, DurationSeconds: durationSeconds}
}

func TestFitToLimitKeepsPriorityOrderAndStopsAtTheFirstOverflow(t *testing.T) {
	candidates := []smartCandidate{
		{track: smartTrack("first", 0), sizeBytes: 40},
		{track: smartTrack("second", 0), sizeBytes: 50},
		{track: smartTrack("big", 0), sizeBytes: 30},
		{track: smartTrack("small", 0), sizeBytes: 1},
	}

	fitted := fitToLimit(candidates, 100)

	if len(fitted) != 2 || fitted[0].VideoID != "first" || fitted[1].VideoID != "second" {
		t.Errorf("fitted = %v, want first and second only", fitted)
	}
}

func TestFitToLimitAcceptsExactlyTheLimit(t *testing.T) {
	candidates := []smartCandidate{
		{track: smartTrack("first", 0), sizeBytes: 60},
		{track: smartTrack("second", 0), sizeBytes: 40},
	}

	if fitted := fitToLimit(candidates, 100); len(fitted) != 2 {
		t.Errorf("fitted %d tracks, want 2", len(fitted))
	}
	if fitted := fitToLimit(candidates, 0); len(fitted) != 0 {
		t.Errorf("fitted %d tracks into no space, want 0", len(fitted))
	}
}

func TestSmartCandidatesUseRealSizesOverEstimates(t *testing.T) {
	tracks := []music.Track{smartTrack("done", 200), smartTrack("pending", 200), smartTrack("unknown", 0)}

	candidates := smartCandidates(tracks, map[string]int64{"done": 123})

	wantSizes := []int64{123, 200 * estimatedBytesPerSecond, estimatedTrackSeconds * estimatedBytesPerSecond}
	for index, candidate := range candidates {
		if candidate.sizeBytes != wantSizes[index] {
			t.Errorf("%s size = %d, want %d", candidate.track.VideoID, candidate.sizeBytes, wantSizes[index])
		}
	}
}

func playForSeconds(t *testing.T, fixture *fixture, track music.Track, seconds int) {
	t.Helper()
	playID, err := fixture.library.StartPlay(t.Context(), track, music.ItemKindSong, "test")
	if err != nil {
		t.Fatal(err)
	}
	err = fixture.library.UpdatePlay(t.Context(), playID, seconds, true)
	if err != nil {
		t.Fatal(err)
	}
}

func like(t *testing.T, fixture *fixture, track music.Track) {
	t.Helper()
	err := fixture.library.SetRating(t.Context(), track, music.ItemKindSong, library.RatingLike)
	if err != nil {
		t.Fatal(err)
	}
}

func smartIDs(t *testing.T, manager *Manager) []string {
	t.Helper()
	videoIDs, err := manager.SmartVideoIDs(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	return videoIDs
}

func waitForSmartIDs(t *testing.T, manager *Manager, want ...string) {
	t.Helper()
	deadline := time.Now().Add(waitTimeout)
	for time.Now().Before(deadline) {
		if slices.Equal(smartIDs(t, manager), want) {
			return
		}
		time.Sleep(5 * time.Millisecond)
	}
	t.Fatalf("the smart set is %v, want %v", smartIDs(t, manager), want)
}

func enableSmart(t *testing.T, manager *Manager) {
	t.Helper()
	err := manager.SetSmartEnabled(t.Context(), true)
	if err != nil {
		t.Fatal(err)
	}
}

func TestSmartSetHoldsRecentLikesThenMostPlayedWithoutDislikedOnes(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	like(t, fixture, fixture.track("liked"))
	playForSeconds(t, fixture, fixture.track("often"), 300)
	playForSeconds(t, fixture, fixture.track("seldom"), 60)
	playForSeconds(t, fixture, fixture.track("disliked"), 900)
	err := fixture.library.SetRating(t.Context(), fixture.track("disliked"), music.ItemKindSong, library.RatingDislike)
	if err != nil {
		t.Fatal(err)
	}

	enableSmart(t, manager)

	waitForSmartIDs(t, manager, "liked", "often", "seldom")
	for _, videoID := range []string{"liked", "often", "seldom"} {
		waitForState(t, manager, videoID, StateDone)
	}
	if stateOf(t, manager, "disliked") != "" {
		t.Error("a disliked track must not be downloaded")
	}
}

func TestSmartSetDropsSongsWhenTheyAreHidden(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	like(t, fixture, fixture.track("keep"))
	like(t, fixture, fixture.track("hide"))
	enableSmart(t, manager)
	waitForSmartIDs(t, manager, "hide", "keep")

	err := fixture.library.BlockRecommendation(t.Context(), library.BlockTrack, "hide", "hide")
	if err != nil {
		t.Fatal(err)
	}

	waitForSmartIDs(t, manager, "keep")
	waitFor(t, "the hidden track to be deleted", func() bool { return stateOf(t, manager, "hide") == "" })
}

func TestSmartSetFollowsNewLikesAndLeavesWhenTheyAreRemoved(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	enableSmart(t, manager)
	waitForSmartIDs(t, manager)

	like(t, fixture, fixture.track("fresh"))

	waitForSmartIDs(t, manager, "fresh")
	waitForState(t, manager, "fresh", StateDone)

	err := fixture.library.SetRating(t.Context(), fixture.track("fresh"), music.ItemKindSong, library.RatingNone)
	if err != nil {
		t.Fatal(err)
	}
	waitFor(t, "the unliked track to be deleted", func() bool { return stateOf(t, manager, "fresh") == "" })
	if fileExists(t, manager, "fresh") {
		t.Error("the file of a track that left the set should be deleted")
	}
}

func TestSmartSetKeepsFilesAnotherCollectionStillNeeds(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	playlistID := createPlaylist(t, fixture, fixture.track("shared"))
	err := manager.DownloadCollection(t.Context(), CollectionRef{Kind: CollectionLocalPlaylist, ID: playlistID}, true)
	if err != nil {
		t.Fatal(err)
	}
	like(t, fixture, fixture.track("shared"))
	enableSmart(t, manager)
	waitForSmartIDs(t, manager, "shared")
	waitForState(t, manager, "shared", StateDone)

	err = manager.SetSmartEnabled(t.Context(), false)
	if err != nil {
		t.Fatal(err)
	}

	if stateOf(t, manager, "shared") != StateDone {
		t.Error("a track the playlist still lists must stay")
	}
}

func TestTurningSmartDownloadsOffRemovesTheSetAndRemembersIt(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	like(t, fixture, fixture.track("aaa"))
	enableSmart(t, manager)
	waitForState(t, manager, "aaa", StateDone)

	err := manager.SetSmartEnabled(t.Context(), false)
	if err != nil {
		t.Fatal(err)
	}

	status, err := manager.SmartStatus(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if status.Enabled || status.TrackCount != 0 {
		t.Errorf("status = %+v, want off and empty", status)
	}
	if stateOf(t, manager, "aaa") != "" {
		t.Error("the set's downloads should be removed")
	}
	like(t, fixture, fixture.track("bbb"))
	time.Sleep(50 * time.Millisecond)
	if stateOf(t, manager, "bbb") != "" {
		t.Error("a like must not download anything while smart downloads are off")
	}
}

func TestSmartLikesOutsideTheWindowDropOutButOldPlaysStayInTheirOwn(t *testing.T) {
	fixture := newFixture(t)
	var shiftHours atomic.Int64
	clock := func() time.Time { return time.Now().Add(time.Duration(shiftHours.Load()) * time.Hour) }
	manager := fixture.startManager(WithClock(clock))
	like(t, fixture, fixture.track("liked"))
	playForSeconds(t, fixture, fixture.track("played"), 120)
	enableSmart(t, manager)
	waitForSmartIDs(t, manager, "liked", "played")

	shiftHours.Store(40 * 24)
	err := manager.RefreshCollection(t.Context(), CollectionRef{Kind: CollectionSmart, ID: SmartID})
	if err != nil {
		t.Fatal(err)
	}
	waitForSmartIDs(t, manager, "played")

	shiftHours.Store(100 * 24)
	err = manager.RefreshCollection(t.Context(), CollectionRef{Kind: CollectionSmart, ID: SmartID})
	if err != nil {
		t.Fatal(err)
	}
	waitForSmartIDs(t, manager)
}

func TestSmartLimitFitsEstimatesFirstAndRealSizesOnceFilesExist(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	// Estimated at 60 MB each, but the fake CDN's files are 64 KiB.
	playForSeconds(t, fixture, smartTrack("aaa", 3000), 500)
	playForSeconds(t, fixture, smartTrack("bbb", 3000), 400)
	err := manager.SetSmartLimit(t.Context(), 100)
	if err != nil {
		t.Fatal(err)
	}
	enableSmart(t, manager)
	waitForSmartIDs(t, manager, "aaa")
	waitForState(t, manager, "aaa", StateDone)

	err = manager.RefreshCollection(t.Context(), CollectionRef{Kind: CollectionSmart, ID: SmartID})
	if err != nil {
		t.Fatal(err)
	}

	waitForSmartIDs(t, manager, "aaa", "bbb")
}

func TestShrinkingTheLimitRemovesTheLowestPriorityFiles(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	playForSeconds(t, fixture, smartTrack("aaa", 3000), 500)
	playForSeconds(t, fixture, smartTrack("bbb", 3000), 400)
	enableSmart(t, manager)
	waitForSmartIDs(t, manager, "aaa", "bbb")

	// Neither track is downloaded yet when the limit drops, so both count as 60 MB.
	manager.Pause()
	err := manager.SetSmartLimit(t.Context(), 100)
	if err != nil {
		t.Fatal(err)
	}

	waitForSmartIDs(t, manager, "aaa")
	if stateOf(t, manager, "bbb") != "" {
		t.Error("the track that no longer fits should be removed")
	}
}

func TestSmartLimitMustBeAtLeastTheMinimum(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()

	err := manager.SetSmartLimit(t.Context(), MinimumSmartLimitMegabytes-1)

	if err == nil {
		t.Error("a limit below the minimum should be refused")
	}
}

func TestSmartStatusReportsLimitAndRealUsage(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	status, err := manager.SmartStatus(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if status.Enabled || status.LimitBytes != DefaultSmartLimitMegabytes*bytesPerMegabyte {
		t.Fatalf("fresh status = %+v, want off with the default limit", status)
	}

	like(t, fixture, fixture.track("aaa"))
	like(t, fixture, fixture.track("bbb"))
	err = manager.SetSmartLimit(t.Context(), 500)
	if err != nil {
		t.Fatal(err)
	}
	enableSmart(t, manager)
	waitForState(t, manager, "aaa", StateDone)
	waitForState(t, manager, "bbb", StateDone)

	status, err = manager.SmartStatus(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	wantUsed := int64(2 * len(audioPayload))
	if !status.Enabled || status.TrackCount != 2 || status.DoneCount != 2 ||
		status.UsedBytes != wantUsed || status.LimitBytes != 500*bytesPerMegabyte {
		t.Errorf("status = %+v, want 2 done tracks using %d bytes of 500 MB", status, wantUsed)
	}
}

func TestSmartSetDoesNotGrowWhileDownloadsAreVetoedUntilTheyAreAllowed(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	enableSmart(t, manager)
	waitForSmartIDs(t, manager)
	// Let the startup refresh finish: one already running when the veto lands may still
	// read the library, which is harmless (nothing downloads while vetoed) but not what
	// this test is about.
	time.Sleep(50 * time.Millisecond)
	manager.SetAllowDownloads(false)

	like(t, fixture, fixture.track("fresh"))
	time.Sleep(50 * time.Millisecond)
	if len(smartIDs(t, manager)) != 0 || stateOf(t, manager, "fresh") != "" {
		t.Fatal("nothing should be queued while downloads are vetoed")
	}

	manager.SetAllowDownloads(true)

	waitForSmartIDs(t, manager, "fresh")
	waitForState(t, manager, "fresh", StateDone)
}

func TestSmartDownloadsStayOnAfterARestartAndRefreshAtStartup(t *testing.T) {
	fixture := newFixture(t)
	first := fixture.startManager()
	enableSmart(t, first)
	first.Close()
	like(t, fixture, fixture.track("later"))

	second := fixture.startManager()

	waitForSmartIDs(t, second, "later")
}

func TestRemovingTheSmartCollectionTurnsSmartDownloadsOff(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	enableSmart(t, manager)

	err := manager.RemoveCollection(t.Context(), CollectionRef{Kind: CollectionSmart, ID: SmartID})
	if err != nil {
		t.Fatal(err)
	}

	status, err := manager.SmartStatus(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if status.Enabled {
		t.Error("smart downloads should be off")
	}
}

func TestDeletingAllDownloadsTurnsSmartDownloadsOff(t *testing.T) {
	fixture := newFixture(t)
	manager := fixture.startManager()
	like(t, fixture, fixture.track("aaa"))
	enableSmart(t, manager)
	waitForState(t, manager, "aaa", StateDone)

	err := manager.DeleteAll(t.Context())
	if err != nil {
		t.Fatal(err)
	}

	status, err := manager.SmartStatus(t.Context())
	if err != nil {
		t.Fatal(err)
	}
	if status.Enabled {
		t.Error("smart downloads should be off")
	}
}
