package com.souldealers.lastseen.modules.identity;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

/** Puts an uploaded evidence file row in place, as the upload endpoint would. */
public final class EvidenceUploads {
    private EvidenceUploads() { }

    public static long pdf(JdbcTemplate jdbc, long uploaderId) {
        String key = "verifications/" + UUID.randomUUID();
        jdbc.update("INSERT INTO case_files (uploaded_by, purpose, visibility, storage_key, content_type, size_bytes, "
                + "checksum_sha256, uploaded_at) VALUES (?, 'VERIFICATION_EVIDENCE', 'PRIVATE', ?, 'application/pdf', "
                + "20, ?, CURRENT_TIMESTAMP)", uploaderId, key, "a".repeat(64));
        return jdbc.queryForObject("SELECT id FROM case_files WHERE storage_key = ?", Long.class, key);
    }
}
