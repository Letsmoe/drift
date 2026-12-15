-- Playlists defined by rules instead of picks. The rules are JSON (match all or
-- any, conditions, sort, limit); the tracks are worked out from the library each
-- time they are asked for.
CREATE TABLE smart_playlist (
    id         TEXT PRIMARY KEY,
    name       TEXT NOT NULL,
    rules      TEXT NOT NULL,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);
