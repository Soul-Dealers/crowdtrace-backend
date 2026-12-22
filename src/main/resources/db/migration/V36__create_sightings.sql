-- CT-041: credible, family-checked sightings, with private photos.
ALTER TABLE case_files
    DROP CONSTRAINT case_files_purpose_check,
    DROP CONSTRAINT case_files_purpose_visibility_check,
    ADD CONSTRAINT case_files_purpose_check CHECK (purpose IN ('REPORT', 'PHOTO', 'SIGHTING_PHOTO')),
    ADD CONSTRAINT case_files_purpose_visibility_check CHECK (
        (purpose = 'REPORT' AND visibility = 'PRIVATE') OR (purpose = 'PHOTO' AND visibility = 'PUBLIC')
        OR (purpose = 'SIGHTING_PHOTO' AND visibility = 'PRIVATE'));

CREATE TABLE sightings (
    id          bigserial PRIMARY KEY,
    case_id     bigint        NOT NULL REFERENCES cases (id),
    submitted_by bigint       NOT NULL REFERENCES users (id),
    seen_on     date          NOT NULL,
    region      varchar(32)   NOT NULL,
    area        varchar(80)   NOT NULL,
    details     varchar(1000) NOT NULL,
    verdict     varchar(16)   NOT NULL DEFAULT 'UNCHECKED'
        CHECK (verdict IN ('UNCHECKED', 'CREDIBLE', 'NOT_CREDIBLE')),
    public_area varchar(60),
    checked_by  bigint REFERENCES users (id),
    checked_at  timestamp,
    created_at  timestamp     NOT NULL,
    CHECK ((verdict = 'CREDIBLE') = (public_area IS NOT NULL))
);

CREATE TABLE sighting_photos (
    sighting_id bigint   NOT NULL REFERENCES sightings (id) ON DELETE CASCADE,
    file_id     bigint   NOT NULL REFERENCES case_files (id),
    position    smallint NOT NULL,
    PRIMARY KEY (sighting_id, file_id),
    UNIQUE (file_id)
);

CREATE TABLE case_sighting_settings (
    case_id      bigint  PRIMARY KEY REFERENCES cases (id),
    areas_hidden boolean NOT NULL
);

CREATE INDEX idx_sightings_case_credible ON sightings (case_id, seen_on DESC, id DESC) WHERE verdict = 'CREDIBLE';
CREATE INDEX idx_sightings_unchecked ON sightings (created_at, id) WHERE verdict = 'UNCHECKED';
CREATE INDEX idx_sightings_case ON sightings (case_id, created_at DESC);
CREATE INDEX idx_sightings_submitter ON sightings (submitted_by, case_id);

ALTER TABLE notifications
    DROP CONSTRAINT ck_notifications_type,
    ADD CONSTRAINT ck_notifications_type
        CHECK (type IN ('NEW_COMMENT', 'COMMENT_REPLY', 'CASE_STATUS_CHANGED', 'COMMENT_REMOVED',
                        'NEW_SIGHTING', 'SIGHTING_VERDICT_CHANGED'));
