-- Applicants upload a badge photo or certificate instead of describing it. Older requests and badges a Super Admin
-- grants directly keep their written evidence.
ALTER TABLE case_files
    DROP CONSTRAINT case_files_purpose_check,
    DROP CONSTRAINT case_files_purpose_visibility_check,
    ADD CONSTRAINT case_files_purpose_check
        CHECK (purpose IN ('REPORT', 'PHOTO', 'SIGHTING_PHOTO', 'VERIFICATION_EVIDENCE')),
    ADD CONSTRAINT case_files_purpose_visibility_check CHECK (
        (purpose = 'REPORT' AND visibility = 'PRIVATE') OR (purpose = 'PHOTO' AND visibility = 'PUBLIC')
        OR (purpose = 'SIGHTING_PHOTO' AND visibility = 'PRIVATE')
        OR (purpose = 'VERIFICATION_EVIDENCE' AND visibility = 'PRIVATE'));

ALTER TABLE verification_requests
    ALTER COLUMN evidence_reference DROP NOT NULL,
    ADD COLUMN evidence_file_id BIGINT,
    ADD COLUMN evidence_content_type VARCHAR(100),
    ADD CONSTRAINT fk_verification_requests_evidence_file FOREIGN KEY (evidence_file_id) REFERENCES case_files (id),
    ADD CONSTRAINT ck_verification_requests_evidence CHECK (
        (evidence_reference IS NULL) <> (evidence_file_id IS NULL)
        AND (evidence_file_id IS NULL) = (evidence_content_type IS NULL));
