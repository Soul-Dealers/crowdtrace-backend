-- The sender may see how their sighting was judged, with an optional fixed reason when it was not a match.
ALTER TABLE sightings
    ADD COLUMN reason varchar(32)
        CHECK (reason IN ('SOMEONE_ELSE', 'NOT_ENOUGH_DETAIL', 'ALREADY_REPORTED')),
    ADD CONSTRAINT ck_sightings_reason_verdict CHECK (reason IS NULL OR verdict = 'NOT_CREDIBLE');

-- A sender's own sightings across cases, newest first.
CREATE INDEX idx_sightings_submitter_recent ON sightings (submitted_by, created_at DESC, id DESC);

ALTER TABLE notifications
    DROP CONSTRAINT ck_notifications_type,
    ADD CONSTRAINT ck_notifications_type
        CHECK (type IN ('NEW_COMMENT', 'COMMENT_REPLY', 'CASE_STATUS_CHANGED', 'COMMENT_REMOVED',
                        'NEW_SIGHTING', 'SIGHTING_VERDICT_CHANGED', 'SIGHTING_CHECKED'));
