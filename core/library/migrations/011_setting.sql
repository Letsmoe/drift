-- Small values the core keeps for the user across restarts (for example how
-- recommendations are steered). One row per key; the value is opaque text,
-- usually JSON.
CREATE TABLE setting (
    key   TEXT PRIMARY KEY,
    value TEXT NOT NULL
);
