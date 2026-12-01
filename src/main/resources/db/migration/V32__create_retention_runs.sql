-- CT-033: one row per retention run that took the lock. Inserted once, never updated or deleted. Every instance
-- reads the latest DELETE row for its "last run failed" and "last success" gauges.
CREATE TABLE retention_runs (
    run_id          UUID PRIMARY KEY,
    mode            VARCHAR(16) NOT NULL CHECK (mode IN ('DRY_RUN', 'DELETE')),
    started_at      TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    finished_at     TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    scanned         INTEGER NOT NULL,
    cleaned         INTEGER NOT NULL,
    skipped         INTEGER NOT NULL,
    failed          INTEGER NOT NULL,
    objects_deleted INTEGER NOT NULL,
    objects_failed  INTEGER NOT NULL,
    outcome         VARCHAR(16) NOT NULL CHECK (outcome IN ('SUCCEEDED', 'FAILED'))
);

CREATE INDEX idx_retention_runs_mode_finished ON retention_runs (mode, finished_at DESC);
