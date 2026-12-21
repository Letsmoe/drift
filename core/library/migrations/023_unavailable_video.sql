-- Videos YouTube refused to play for this viewer (a region lock, a removal), so
-- queues can skip them without asking again. A row is believed for a few days
-- after checked_at (licensing changes) and is deleted by the next successful
-- resolve.
CREATE TABLE unavailable_video (
    video_id   TEXT PRIMARY KEY,
    reason     TEXT NOT NULL,
    checked_at TEXT NOT NULL
);
