-- CT-032 retention: when a case's sensitive profile and police reports were deleted. Set once, never cleared.
ALTER TABLE cases ADD COLUMN sensitive_data_deleted_at TIMESTAMP WITHOUT TIME ZONE;

-- When a deleted file's object was removed from storage. Null with deleted_at set means removal is still pending.
ALTER TABLE case_files ADD COLUMN storage_deleted_at TIMESTAMP WITHOUT TIME ZONE;
