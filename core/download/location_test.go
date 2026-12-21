package download

import (
	"bytes"
	"errors"
	"os"
	"path/filepath"
	"testing"
	"time"

	"github.com/letsmoe/drift/core/music"
)

// webmFixture makes the fake CDN serve a real WebM file, so the public storage can remux it.
func webmFixture(t *testing.T) *fixture {
	t.Helper()
	fixture := newFixture(t)
	fixture.cdn.payload = readTestdata(t, "sample.webm")
	fixture.cdn.coverBytes = readTestdata(t, "cover.jpg")
	fixture.cdn.coverType = "image/jpeg"
	return fixture
}

func downloadAndWait(t *testing.T, manager *Manager, tracks ...music.Track) {
	t.Helper()
	err := manager.DownloadTracks(t.Context(), tracks, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}
	for _, track := range tracks {
		waitForState(t, manager, track.VideoID, StateDone)
	}
}

func waitForMove(t *testing.T, manager *Manager) {
	t.Helper()
	waitFor(t, "the move to finish", func() bool {
		status, err := manager.Location(t.Context())
		return err == nil && !status.Moving && status.Remaining == 0
	})
}

func privateAudioFiles(t *testing.T, fixture *fixture) []string {
	t.Helper()
	matches, err := filepath.Glob(filepath.Join(fixture.directory, "*"))
	if err != nil {
		t.Fatal(err)
	}
	var audio []string
	for _, match := range matches {
		name := filepath.Base(match)
		if filepath.Ext(name) != ".jpg" && filepath.Ext(name) != ".png" && filepath.Ext(name) != ".webp" {
			audio = append(audio, name)
		}
	}
	return audio
}

func TestDownloadsGoToTheSharedFolderWhenChosen(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	err := manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}

	downloadAndWait(t, manager, fixture.track("abc"))

	if names := volume.published(); len(names) != 1 || names[0] != "Artist/Title abc.opus" {
		t.Fatalf("published = %v", names)
	}
	if audio := privateAudioFiles(t, fixture); len(audio) != 0 {
		t.Errorf("private directory still holds %v", audio)
	}
	local, found := manager.AudioFile("abc")
	if !found || !bytes.HasPrefix(readLocal(t, local), []byte("OggS")) || mediaType(local.MimeType) != "audio/ogg" {
		t.Errorf("the proxy would serve %q (found %v)", local.MimeType, found)
	}
	if _, found = manager.CoverFile("abc"); !found {
		t.Error("the cover must stay available to the app")
	}
	usage, err := manager.StorageUsage(t.Context())
	if err != nil || usage.Bytes != local.Size {
		t.Errorf("usage = %+v (err %v), want the size of the stored file %d", usage, err, local.Size)
	}

	err = manager.Delete(t.Context(), "abc")
	if err != nil {
		t.Fatal(err)
	}
	if volume.fileCount() != 0 {
		t.Errorf("deleting the download left %d files in the shared folder", volume.fileCount())
	}
}

func TestKeepsM4AAsM4AInTheSharedFolder(t *testing.T) {
	fixture := newFixture(t)
	fixture.cdn.payload = readTestdata(t, "sample_fragmented.m4a")
	fixture.resolver.mimeType = `audio/mp4; codecs="mp4a.40.2"`
	manager := fixture.startManager()
	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	err := manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}

	downloadAndWait(t, manager, fixture.track("abc"))

	if names := volume.published(); len(names) != 1 || names[0] != "Artist/Title abc.m4a" {
		t.Errorf("published = %v", names)
	}
	local, _ := manager.AudioFile("abc")
	if mediaType(local.MimeType) != "audio/mp4" || !bytes.Contains(readLocal(t, local), []byte("Title abc")) {
		t.Errorf("stored %q without the title tag", local.MimeType)
	}
}

func TestDownloadsWaitUntilTheSharedFolderIsThere(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	err := fixture.library.SetSetting(t.Context(), locationKey, string(PlacePublic))
	if err != nil {
		t.Fatal(err)
	}
	err = manager.DownloadTracks(t.Context(), []music.Track{fixture.track("abc")}, music.ItemKindSong)
	if err != nil {
		t.Fatal(err)
	}

	time.Sleep(100 * time.Millisecond)
	if state := stateOf(t, manager, "abc"); state == StateDone || state == StateFailed {
		t.Fatalf("state = %s while there is nowhere to put the file", state)
	}
	if len(fixture.cdn.recordedRanges()) != 0 {
		t.Error("the download started before its storage was ready")
	}

	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	waitForState(t, manager, "abc", StateDone)
	if len(volume.published()) != 1 {
		t.Errorf("published = %v", volume.published())
	}
}

func TestChoosingTheSharedFolderNeedsOne(t *testing.T) {
	manager := newFixture(t).startManager()

	err := manager.SetLocation(t.Context(), PlacePublic)

	if !errors.Is(err, ErrPublicUnavailable) {
		t.Errorf("error = %v, want ErrPublicUnavailable", err)
	}
	status, err := manager.Location(t.Context())
	if err != nil || status.Place != PlacePrivate || status.PublicAvailable {
		t.Errorf("status = %+v (err %v), want private and unavailable", status, err)
	}
}

func TestMovesFinishedDownloadsToTheSharedFolderAndBack(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	downloadAndWait(t, manager, fixture.track("abc"), fixture.track("def"))
	privateFile, _ := manager.AudioFile("abc")
	original := readLocal(t, privateFile)

	err := manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}
	waitForMove(t, manager)

	if names := volume.published(); len(names) != 2 {
		t.Fatalf("published = %v, want both songs", names)
	}
	if audio := privateAudioFiles(t, fixture); len(audio) != 0 {
		t.Errorf("private directory still holds %v", audio)
	}
	moved, _ := manager.AudioFile("abc")
	movedBytes := readLocal(t, moved)
	if !bytes.HasPrefix(movedBytes, []byte("OggS")) || bytes.Equal(movedBytes, original) {
		t.Error("the moved file is not the tagged Ogg Opus remux")
	}

	err = manager.SetLocation(t.Context(), PlacePrivate)
	if err != nil {
		t.Fatal(err)
	}
	waitForMove(t, manager)

	if volume.fileCount() != 0 {
		t.Errorf("%d files left in the shared folder", volume.fileCount())
	}
	back, _ := manager.AudioFile("abc")
	if !bytes.Equal(readLocal(t, back), movedBytes) {
		t.Error("moving back changed the file")
	}
	if audio := privateAudioFiles(t, fixture); len(audio) != 2 {
		t.Errorf("private directory holds %v, want both songs", audio)
	}
}

func TestAPlayingSongKeepsItsFileWhileItMoves(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	manager.SetPublicVolume(newFakeVolume(t))
	downloadAndWait(t, manager, fixture.track("abc"))
	playing, _ := manager.AudioFile("abc")
	open, err := playing.Open()
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = open.Close() }()

	err = manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}
	waitForMove(t, manager)

	head := make([]byte, 4)
	_, err = open.Read(head)
	if err != nil || string(head) != "\x1aE\xdf\xa3" {
		t.Errorf("the open file changed under the player: %q (err %v)", head, err)
	}
	again, err := playing.Open()
	if err != nil {
		t.Fatalf("a seek that reopens the old location failed: %v", err)
	}
	_ = again.Close()
}

func TestAMoveThatFailsContinuesWhenTheFolderIsBack(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	downloadAndWait(t, manager, fixture.track("abc"), fixture.track("def"))
	volume.failCreateAfter = 1

	err := manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}
	waitFor(t, "the move to stop on the failure", func() bool {
		status, _ := manager.Location(t.Context())
		return !status.Moving && status.Remaining == 1
	})
	status, _ := manager.Location(t.Context())
	if status.Error == "" {
		t.Error("the failure is not reported")
	}
	waitForState(t, manager, "abc", StateDone)
	waitForState(t, manager, "def", StateDone)
	for _, videoID := range []string{"abc", "def"} {
		local, found := manager.AudioFile(videoID)
		if !found || len(readLocal(t, local)) == 0 {
			t.Errorf("%s is not playable after the failed move", videoID)
		}
	}

	volume.mutex.Lock()
	volume.failCreateAfter = -1
	volume.mutex.Unlock()
	manager.SetPublicVolume(volume)
	waitForMove(t, manager)

	if len(volume.published()) != 2 {
		t.Errorf("published = %v, want both songs after the retry", volume.published())
	}
}

func TestADownloadWhoseFileIsGoneComesBackInTheChosenPlace(t *testing.T) {
	fixture := webmFixture(t)
	manager := fixture.startManager()
	volume := newFakeVolume(t)
	manager.SetPublicVolume(volume)
	downloadAndWait(t, manager, fixture.track("abc"))
	files := privateAudioFiles(t, fixture)
	err := os.Remove(filepath.Join(fixture.directory, files[0]))
	if err != nil {
		t.Fatal(err)
	}

	err = manager.SetLocation(t.Context(), PlacePublic)
	if err != nil {
		t.Fatal(err)
	}

	waitFor(t, "the song to be downloaded again into the shared folder", func() bool {
		return len(volume.published()) == 1 && stateOf(t, manager, "abc") == StateDone
	})
}
