-- "More of this" and "Less like this" on a track. Unlike a rating this is
-- feedback about what to recommend, not about the track itself, and unlike a
-- block it is a taste signal. One row per track holds the latest verdict and
-- how many times in a row it was given.
CREATE TABLE recommendation_feedback (
    video_id   TEXT PRIMARY KEY REFERENCES track (video_id) ON DELETE CASCADE,
    kind       TEXT NOT NULL CHECK (kind IN ('more', 'less')),
    count      INTEGER NOT NULL DEFAULT 1,
    updated_at TEXT NOT NULL
);
