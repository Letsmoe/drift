-- The version of the importer's song matcher that wrote a row. A "no match"
-- written by an older matcher is searched again, because a better matcher may
-- find the song; rows from before this column count as version 0.
ALTER TABLE import_match ADD COLUMN matcher_version INTEGER NOT NULL DEFAULT 0;
