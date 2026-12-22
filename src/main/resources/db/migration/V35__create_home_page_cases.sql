-- CT-040: home page sections.

-- One row per feature grant. A renewal ends the current row and adds a new one that keeps the original
-- featured_at, so a renewed case keeps its place. Rows are ended, not deleted: audit events reference them by id
-- for the reason and expiry, which audit metadata cannot hold (CT-020 D6).
CREATE TABLE case_features (
    id          BIGSERIAL PRIMARY KEY,
    case_id     BIGINT       NOT NULL,
    featured_by BIGINT       NOT NULL,
    reason      VARCHAR(200) NOT NULL,
    featured_at TIMESTAMP    NOT NULL,
    granted_at  TIMESTAMP    NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    ended_at    TIMESTAMP,
    CONSTRAINT fk_case_features_case FOREIGN KEY (case_id) REFERENCES cases (id),
    CONSTRAINT fk_case_features_featured_by FOREIGN KEY (featured_by) REFERENCES users (id),
    CONSTRAINT case_features_reason_check CHECK (length(btrim(reason)) > 0),
    CONSTRAINT case_features_window_check CHECK (featured_at <= granted_at AND granted_at < expires_at),
    CONSTRAINT case_features_ended_check CHECK (ended_at IS NULL OR ended_at >= granted_at)
);
-- At most one open grant per case; also serves the featured section's scan of open grants.
CREATE UNIQUE INDEX uq_case_features_open ON case_features (case_id) WHERE ended_at IS NULL;

-- The day a rotation was picked. Its primary key makes concurrent first requests of a day pick one set.
CREATE TABLE home_rotation_days (
    rotation_date DATE      PRIMARY KEY,
    picked_at     TIMESTAMP NOT NULL
);

CREATE TABLE home_rotations (
    rotation_date DATE     NOT NULL,
    case_id       BIGINT   NOT NULL,
    position      SMALLINT NOT NULL,
    PRIMARY KEY (rotation_date, case_id),
    CONSTRAINT fk_home_rotations_day FOREIGN KEY (rotation_date) REFERENCES home_rotation_days (rotation_date),
    CONSTRAINT fk_home_rotations_case FOREIGN KEY (case_id) REFERENCES cases (id)
);
-- Each case's latest rotation, for the "waited longest" order.
CREATE INDEX idx_home_rotations_case ON home_rotations (case_id, rotation_date DESC);

-- Open cases: "Recently missing", the rotation candidates and the open count.
CREATE INDEX idx_cases_home_missing ON cases (last_seen_date DESC, approved_at DESC, id DESC)
    WHERE review_status = 'APPROVED' AND case_status = 'MISSING';
-- "Recently found safe" and the found-safe count.
CREATE INDEX idx_cases_home_found_safe ON cases (resolved_at DESC, id DESC)
    WHERE review_status = 'APPROVED' AND case_status = 'FOUND_SAFE';
