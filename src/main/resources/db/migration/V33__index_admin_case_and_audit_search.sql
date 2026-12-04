-- CT-035: the admin case table pages by (sort column, id). One index per sort; partial where the column is
-- null until a lifecycle step sets it, since sorting by it lists only the cases where it is set. LAST_SEEN uses
-- V13's idx_cases_last_seen (last_seen_date, id).
CREATE INDEX idx_cases_admin_submitted ON cases (submitted_at, id);
CREATE INDEX idx_cases_admin_approved ON cases (approved_at, id) WHERE approved_at IS NOT NULL;
CREATE INDEX idx_cases_admin_resolved ON cases (resolved_at, id) WHERE resolved_at IS NOT NULL;
CREATE INDEX idx_cases_admin_closed ON cases (closed_at, id) WHERE closed_at IS NOT NULL;
CREATE INDEX idx_cases_admin_updated ON cases (updated_at, id);

-- CT-035: audit search pages newest first, optionally by action. V17 dropped these until a reader needed them.
CREATE INDEX idx_audit_events_occurred ON audit_events (occurred_at, id);
CREATE INDEX idx_audit_events_action ON audit_events (action, occurred_at, id);

-- CT-035: a case's audit history includes events on its files, deleted ones too; idx_case_files_case covers only
-- live files.
CREATE INDEX idx_case_files_case_all ON case_files (case_id, id);
