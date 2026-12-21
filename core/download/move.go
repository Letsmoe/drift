package download

import (
	"context"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path/filepath"

	"github.com/letsmoe/drift/core/music"
)

// moveRow is a finished download that is not in the chosen place.
type moveRow struct {
	videoID   string
	place     Place
	location  string
	mimeType  string
	coverPath string
}

// startMove begins moving finished downloads to the chosen place unless a move
// is running, which then takes the new place into account by itself.
func (manager *Manager) startMove() {
	manager.moveMutex.Lock()
	defer manager.moveMutex.Unlock()
	if manager.moving || manager.ctx == nil || manager.ctx.Err() != nil {
		return
	}
	_, anythingToMove := manager.nextToMove(nil)
	if !anythingToMove {
		return
	}
	manager.moving = true
	manager.moveFailure = ""
	manager.group.Add(1)
	go manager.runMove()
}

// runMove moves one download at a time, so an interruption leaves at most one
// half-done file, and stops when nothing is left to move. A download that
// fails stays where it is and is left for the next start.
func (manager *Manager) runMove() {
	defer manager.group.Done()
	failed := map[string]bool{}
	for manager.ctx.Err() == nil {
		row, found := manager.nextToMove(failed)
		if found {
			manager.moveOrRecordFailure(row, failed)
			continue
		}
		if manager.endMoveIfIdle(failed) {
			return
		}
	}
	manager.moveMutex.Lock()
	manager.moving = false
	manager.moveMutex.Unlock()
}

func (manager *Manager) moveOrRecordFailure(row moveRow, failed map[string]bool) {
	err := manager.moveDownload(manager.ctx, row)
	if err != nil {
		failed[row.videoID] = true
		manager.recordMoveFailure(row.videoID, err)
	}
}

// endMoveIfIdle ends the move unless a download arrived outside the chosen
// place while the last one was checked; it asks under the lock that startMove
// takes, so no request to move is lost between the check and the end.
func (manager *Manager) endMoveIfIdle(failed map[string]bool) bool {
	manager.moveMutex.Lock()
	defer manager.moveMutex.Unlock()
	_, found := manager.nextToMove(failed)
	if found {
		return false
	}
	manager.moving = false
	return true
}

func (manager *Manager) currentPlaceOrPrivate() Place {
	place, err := manager.chosenPlace(manager.ctx)
	if err != nil {
		return PlacePrivate
	}
	return place
}

// movePossible is true when both ends of a move are there.
func (manager *Manager) movePossible() bool {
	_, available := manager.storageFor(manager.currentPlaceOrPrivate())
	return available
}

func (manager *Manager) recordMoveFailure(videoID string, err error) {
	manager.logger.Warn("download: move failed", "videoId", videoID, "error", err)
	manager.moveMutex.Lock()
	manager.moveFailure = err.Error()
	manager.moveMutex.Unlock()
}

// nextToMove finds a finished download outside the chosen place, skipping the
// ones that already failed in this run.
func (manager *Manager) nextToMove(failed map[string]bool) (moveRow, bool) {
	place := manager.currentPlaceOrPrivate()
	if !manager.movePossible() {
		return moveRow{}, false
	}
	rows, err := manager.db.QueryContext(manager.ctx,
		`SELECT video_id, storage, file_path, format, cover_path FROM download
		 WHERE state = 'done' AND file_path != '' AND storage != ? ORDER BY downloaded_at, rowid`, string(place))
	if err != nil {
		manager.logger.Warn("download: find downloads to move", "error", err)
		return moveRow{}, false
	}
	defer func() { _ = rows.Close() }()
	for rows.Next() {
		var row moveRow
		var from string
		err = rows.Scan(&row.videoID, &from, &row.location, &row.mimeType, &row.coverPath)
		if err != nil {
			manager.logger.Warn("download: read download to move", "error", err)
			return moveRow{}, false
		}
		row.place = Place(from)
		if !failed[row.videoID] {
			return row, true
		}
	}
	return moveRow{}, false
}

// moveDownload copies one download into the chosen place, points its row there
// and only then deletes the old file, so the row never names a missing file.
func (manager *Manager) moveDownload(ctx context.Context, row moveRow) error {
	target := manager.currentPlaceOrPrivate()
	targetStorage, _ := manager.storageFor(target)
	track, err := manager.trackOf(ctx, row.videoID)
	if err != nil {
		return err
	}
	local, err := manager.localCopy(row)
	if errors.Is(err, fs.ErrNotExist) {
		return manager.requeueMissing(ctx, row)
	}
	if err != nil {
		return err
	}
	defer local.discard()

	stored, err := targetStorage.Put(ctx, Song{Track: track, SourcePath: local.path, MimeType: row.mimeType, CoverPath: row.coverPath})
	if err != nil {
		return err
	}
	switched, err := manager.relocate(ctx, row, target, stored)
	if err != nil || !switched {
		manager.removeAudio(target, stored.Location)
		return err
	}
	manager.removeAudio(row.place, row.location)
	return nil
}

// localFile is a complete audio file on the local disk for a Storage to read.
type localFile struct {
	path string
	// temporary is true for a copy made from a file that is not on the disk.
	temporary bool
}

func (file localFile) discard() {
	if file.temporary {
		_ = os.Remove(file.path)
	}
}

// localCopy makes the audio of row reachable by path: a private file already
// is, anything else is copied next to the downloads.
func (manager *Manager) localCopy(row moveRow) (localFile, error) {
	if row.place == PlacePrivate {
		_, err := manager.private.Size(row.location)
		return localFile{path: row.location}, err
	}
	source, err := manager.openAt(audioLocation{place: row.place, location: row.location})
	if err != nil {
		return localFile{}, err
	}
	defer func() { _ = source.Close() }()
	path := filepath.Join(manager.directory, row.videoID+".moving")
	err = copyToFile(path, source)
	if err != nil {
		return localFile{}, err
	}
	return localFile{path: path, temporary: true}, nil
}

func copyToFile(path string, source io.Reader) error {
	file, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_TRUNC, 0o600)
	if err != nil {
		return fmt.Errorf("download: create %s: %w", path, err)
	}
	_, copyErr := io.Copy(file, source)
	closeErr := file.Close()
	if copyErr != nil || closeErr != nil {
		_ = os.Remove(path)
		return fmt.Errorf("download: copy to %s: %w", path, errorsFirst(copyErr, closeErr))
	}
	return nil
}

func (manager *Manager) trackOf(ctx context.Context, videoID string) (music.Track, error) {
	downloads, err := manager.loadDownloads(ctx, `WHERE video_id = ?`, videoID)
	if err != nil {
		return music.Track{}, err
	}
	if len(downloads) == 0 {
		return music.Track{}, fmt.Errorf("download: %s was removed: %w", videoID, errRemoved)
	}
	return downloads[0].item.Track, nil
}

// relocate points the row at the new file, only if the row still names the old
// one; false means the download changed or went away meanwhile.
func (manager *Manager) relocate(ctx context.Context, row moveRow, target Place, stored Stored) (bool, error) {
	result, err := manager.db.ExecContext(ctx,
		`UPDATE download SET storage = ?, file_path = ?, format = ?, size_bytes = ?
		 WHERE video_id = ? AND state = 'done' AND storage = ? AND file_path = ?`,
		string(target), stored.Location, stored.MimeType, stored.SizeBytes, row.videoID, string(row.place), row.location)
	if err != nil {
		return false, fmt.Errorf("download: point %s at its new file: %w", row.videoID, err)
	}
	affected, err := result.RowsAffected()
	if err != nil {
		return false, fmt.Errorf("download: point %s at its new file: %w", row.videoID, err)
	}
	return affected > 0, nil
}

// requeueMissing queues a download again whose file is gone, for instance one
// the user deleted in a file manager, so it comes back in the chosen place.
func (manager *Manager) requeueMissing(ctx context.Context, row moveRow) error {
	_, err := manager.db.ExecContext(ctx,
		`UPDATE download SET state = 'queued', file_path = '', storage = 'private', format = '', size_bytes = 0
		 WHERE video_id = ? AND state = 'done' AND file_path = ?`, row.videoID, row.location)
	if err != nil {
		return fmt.Errorf("download: queue %s again: %w", row.videoID, err)
	}
	manager.wakeUp()
	manager.publish(row.videoID, true)
	return nil
}
