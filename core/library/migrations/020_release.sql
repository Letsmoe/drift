-- Albums and singles of followed and favourite artists, as the artist pages
-- showed them. first_seen_at is when Drift first met the release, which is what
-- "new" means; seen_at is when the user looked at it (NULL until then) and
-- notified_at when a notification announced it.
CREATE TABLE release (
    id            TEXT PRIMARY KEY,
    kind          TEXT NOT NULL,
    title         TEXT NOT NULL,
    artist_id     TEXT NOT NULL,
    artist_name   TEXT NOT NULL,
    year          INTEGER NOT NULL DEFAULT 0,
    thumbnails    TEXT NOT NULL,
    first_seen_at TEXT NOT NULL,
    seen_at       TEXT,
    notified_at   TEXT
);

CREATE INDEX release_first_seen ON release (first_seen_at);
