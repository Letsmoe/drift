package download

import (
	"context"
	"errors"
	"fmt"
	"io"
	"os"
)

// locationKey is the setting row that holds the chosen Place. It lives in the
// core, with the smart download settings, because the core moves the files
// when it changes and must know where each one is supposed to be.
const locationKey = "download.location"

var errStorageNotReady = errors.New("download: the chosen storage is not available yet")

// LocationStatus is where downloads are kept and whether they are on their way
// somewhere else.
type LocationStatus struct {
	// Place is where new downloads go and where finished ones are moved to.
	Place Place `json:"place"`
	// PublicAvailable is true when the platform gave a shared folder.
	PublicAvailable bool `json:"publicAvailable"`
	// Moving is true while finished downloads are moved to Place.
	Moving bool `json:"moving"`
	// Remaining counts the finished downloads that are not in Place yet.
	Remaining int `json:"remaining"`
	// Error is the last failure of a move; empty when none.
	Error string `json:"error"`
}

// SetPublicVolume gives the manager the platform's shared folder, or takes it
// away with nil. Call it once the platform is up: downloads wait while the
// chosen place is public and no folder is there, and a move that was cut short
// continues.
func (manager *Manager) SetPublicVolume(volume Volume) {
	manager.storageMutex.Lock()
	if volume == nil {
		manager.public = nil
	} else {
		manager.public = newPublicStorage(volume, manager.logger)
	}
	manager.storageMutex.Unlock()
	manager.wakeUp()
	manager.startMove()
}

func (manager *Manager) storageFor(place Place) (Storage, bool) {
	if place == PlacePrivate {
		return manager.private, true
	}
	manager.storageMutex.Lock()
	defer manager.storageMutex.Unlock()
	return manager.public, place == PlacePublic && manager.public != nil
}

// chosenPlace reads the setting; without one downloads stay private.
func (manager *Manager) chosenPlace(ctx context.Context) (Place, error) {
	value, found, err := manager.library.Setting(ctx, locationKey)
	if err != nil || !found {
		return PlacePrivate, err
	}
	if Place(value) == PlacePublic {
		return PlacePublic, nil
	}
	return PlacePrivate, nil
}

// storageReady is false while the chosen place is public and no folder was supplied.
func (manager *Manager) storageReady() bool {
	place, err := manager.chosenPlace(manager.ctx)
	if err != nil {
		return false
	}
	_, available := manager.storageFor(place)
	return available
}

// SetLocation chooses where downloads are kept. Finished downloads are moved
// in the background; a song that is playing keeps playing, as its open file
// stays readable until the player asks again, and then finds the new one.
func (manager *Manager) SetLocation(ctx context.Context, place Place) error {
	if place != PlacePrivate && place != PlacePublic {
		return fmt.Errorf("download: unknown place %q", place)
	}
	_, available := manager.storageFor(place)
	if !available {
		return ErrPublicUnavailable
	}
	err := manager.library.SetSetting(ctx, locationKey, string(place))
	if err != nil {
		return fmt.Errorf("download: save location: %w", err)
	}
	manager.wakeUp()
	manager.startMove()
	return nil
}

// Location reports where downloads are kept and how far a move has come.
func (manager *Manager) Location(ctx context.Context) (LocationStatus, error) {
	place, err := manager.chosenPlace(ctx)
	if err != nil {
		return LocationStatus{}, err
	}
	_, publicAvailable := manager.storageFor(PlacePublic)
	remaining, err := manager.countOutsidePlace(ctx, place)
	if err != nil {
		return LocationStatus{}, err
	}
	manager.moveMutex.Lock()
	defer manager.moveMutex.Unlock()
	return LocationStatus{
		Place:           place,
		PublicAvailable: publicAvailable,
		Moving:          manager.moving,
		Remaining:       remaining,
		Error:           manager.moveFailure,
	}, nil
}

func (manager *Manager) countOutsidePlace(ctx context.Context, place Place) (int, error) {
	var count int
	err := manager.db.QueryRowContext(ctx,
		`SELECT COUNT(*) FROM download WHERE state = 'done' AND file_path != '' AND storage != ?`, string(place)).Scan(&count)
	if err != nil {
		return 0, fmt.Errorf("download: count downloads to move: %w", err)
	}
	return count, nil
}

// keepAudio gives a downloaded file to the chosen storage.
func (manager *Manager) keepAudio(ctx context.Context, videoID string, audio audioFile, coverPath string) (finishedFiles, error) {
	downloads, err := manager.loadDownloads(ctx, `WHERE video_id = ?`, videoID)
	if err != nil {
		return finishedFiles{}, err
	}
	if len(downloads) == 0 {
		// Removed meanwhile: recordFinished finds no row and deletes the files.
		return manager.privateFiles(audio, coverPath), nil
	}
	place, err := manager.chosenPlace(ctx)
	if err != nil {
		return finishedFiles{}, err
	}
	storage, available := manager.storageFor(place)
	if !available {
		return finishedFiles{}, errStorageNotReady
	}
	stored, err := storage.Put(ctx, Song{
		Track:      downloads[0].item.Track,
		SourcePath: audio.path,
		MimeType:   audio.mimeType,
		CoverPath:  coverPath,
	})
	if err != nil {
		return finishedFiles{}, err
	}
	return finishedFiles{
		audioPath:  stored.Location,
		place:      place,
		stagedPath: audio.path,
		coverPath:  coverPath,
		mimeType:   stored.MimeType,
		sizeBytes:  stored.SizeBytes,
	}, nil
}

func (manager *Manager) privateFiles(audio audioFile, coverPath string) finishedFiles {
	return finishedFiles{
		audioPath: audio.path,
		place:     PlacePrivate,
		coverPath: coverPath,
		mimeType:  audio.mimeType,
		sizeBytes: audio.size,
	}
}

// audioLocation is where a finished download's audio is.
type audioLocation struct {
	place     Place
	location  string
	mimeType  string
	sizeBytes int64
}

// findAudio looks up the finished audio of a video; found is false without one.
func (manager *Manager) findAudio(videoID string) (audioLocation, bool) {
	var found audioLocation
	var place string
	err := manager.db.QueryRowContext(context.Background(),
		`SELECT file_path, format, storage, size_bytes FROM download WHERE video_id = ? AND state = 'done'`, videoID).
		Scan(&found.location, &found.mimeType, &place, &found.sizeBytes)
	if err != nil {
		logUnexpected(manager, err)
		return audioLocation{}, false
	}
	found.place = Place(place)
	return found, found.location != ""
}

// openAudio opens a download's audio. When that fails because the download was
// moved after the caller looked it up, it follows the file to its new place.
func (manager *Manager) openAudio(videoID string, known audioLocation) (io.ReadSeekCloser, error) {
	file, err := manager.openAt(known)
	if err == nil {
		return file, nil
	}
	current, found := manager.findAudio(videoID)
	if !found || (current.place == known.place && current.location == known.location) {
		return nil, err
	}
	return manager.openAt(current)
}

func (manager *Manager) openAt(where audioLocation) (io.ReadSeekCloser, error) {
	storage, available := manager.storageFor(where.place)
	if !available {
		return nil, fmt.Errorf("download: no %s storage: %w", where.place, os.ErrNotExist)
	}
	return storage.Open(where.location)
}

// removeAudio deletes audio from the storage that holds it.
func (manager *Manager) removeAudio(place Place, location string) {
	if location == "" {
		return
	}
	storage, available := manager.storageFor(place)
	if !available {
		return
	}
	err := storage.Remove(location)
	if err != nil {
		manager.logger.Warn("download: remove audio", "place", place, "error", err)
	}
}
