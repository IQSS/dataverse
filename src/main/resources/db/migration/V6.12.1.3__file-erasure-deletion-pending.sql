-- An erasure is pending until the content has been deleted from storage. Existing records are of completed erasures.
ALTER TABLE fileerasure ADD COLUMN IF NOT EXISTS deletionpending BOOLEAN NOT NULL DEFAULT false;
