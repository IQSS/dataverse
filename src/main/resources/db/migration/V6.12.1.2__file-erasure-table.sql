-- Create the fileerasure table to track file erasure audit records.
-- The names must be those of the FileErasure entity, as the table may already have been created by EclipseLink.
CREATE TABLE IF NOT EXISTS fileerasure (
    id BIGINT PRIMARY KEY GENERATED ALWAYS AS IDENTITY,
    datafile_id BIGINT NOT NULL UNIQUE REFERENCES datafile(id),
    erased_by_id BIGINT REFERENCES authenticateduser(id),
    erasedon TIMESTAMP NOT NULL,
    reason TEXT,
    manuallydeleted BOOLEAN NOT NULL DEFAULT false
);

CREATE INDEX IF NOT EXISTS idx_fileerasure_erasedon ON fileerasure (erasedon);
