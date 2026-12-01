-- CT-033: one row per retention run that took the lock. Append-only, like audit_events: a run is history, and
-- editing it could hide a failed deletion. Every instance reads the latest DELETE row for its "last run failed"
-- and "last success" gauges; seq breaks ties between runs finishing in the same instant.
CREATE TABLE retention_runs (
    run_id          UUID PRIMARY KEY,
    seq             BIGINT GENERATED ALWAYS AS IDENTITY UNIQUE,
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

CREATE INDEX idx_retention_runs_mode_finished ON retention_runs (mode, finished_at DESC, seq DESC);

CREATE FUNCTION reject_retention_run_mutation()
    RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'retention_runs is append-only; record a new run instead'
        USING ERRCODE = 'restrict_violation';
END;
$$;

CREATE TRIGGER retention_runs_reject_update_or_delete
    BEFORE UPDATE OR DELETE ON retention_runs
    FOR EACH ROW
    EXECUTE FUNCTION reject_retention_run_mutation();

CREATE TRIGGER retention_runs_reject_truncate
    BEFORE TRUNCATE ON retention_runs
    FOR EACH STATEMENT
    EXECUTE FUNCTION reject_retention_run_mutation();
