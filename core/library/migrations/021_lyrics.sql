-- Lyrics per video, so the lyrics view, the lyrics search and the share card read
-- them once, and downloaded tracks keep theirs offline. with_lrclib says whether
-- the answer was looked up with LRCLIB allowed, so switching that setting asks
-- again. found is 0 for "no source has lyrics" (kept shortly, so a miss is not
-- asked again on every play). Rows expire, except those of downloaded videos.
CREATE TABLE lyrics (
    video_id    TEXT NOT NULL,
    with_lrclib INTEGER NOT NULL,
    found       INTEGER NOT NULL,
    lyrics      TEXT NOT NULL,
    fetched_at  TEXT NOT NULL,
    expires_at  TEXT NOT NULL,
    PRIMARY KEY (video_id, with_lrclib)
);

CREATE INDEX lyrics_expires ON lyrics (expires_at);
