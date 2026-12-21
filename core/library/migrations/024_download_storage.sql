-- Where a finished download's audio lives: 'private' is a file in the app's
-- downloads directory (file_path is its path), 'public' is a file in the shared
-- music folder that the platform manages (file_path is its location there).
ALTER TABLE download ADD COLUMN storage TEXT NOT NULL DEFAULT 'private';
