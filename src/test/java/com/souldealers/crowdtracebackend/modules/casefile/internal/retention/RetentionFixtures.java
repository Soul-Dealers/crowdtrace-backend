package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.Gender;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.files.StorageKey;
import com.souldealers.crowdtracebackend.modules.casefile.internal.model.CaseRecord;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/** Seeds cases in each retention state directly, so the clocks can be set to any instant. */
record RetentionFixtures(JdbcTemplate jdbc, CaseRecordRepository cases, LocalDateTime now) {

    long user() {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, display_name, role, account_status) "
                + "VALUES (?, 'x', 'Person', 'MODERATOR', 'ACTIVE') RETURNING id", Long.class,
                "retention-" + UUID.randomUUID() + "@example.com");
    }

    CaseRecord.CaseRecordBuilder base(long reporter) {
        return CaseRecord.builder().reporterId(reporter).fullName("Ama Owusu").age(31).gender(Gender.FEMALE)
                .lastSeenDate(LocalDate.of(2028, 1, 1)).region(GhanaRegion.ASHANTI).lastSeenLocation("Kumasi")
                .physicalDescription("Tall").clothing("Red dress").circumstances("Left for market")
                .publicContactNumber("+233200000001").submittedAt(now.minusYears(3)).createdAt(now.minusYears(3))
                .updatedAt(now.minusYears(3));
    }

    long resolved(CaseStatus status, LocalDateTime resolvedAt) {
        return cases.saveAndFlush(base(user()).reviewStatus(ReviewStatus.APPROVED).caseStatus(status)
                .approvedAt(resolvedAt.minusDays(1)).resolvedAt(resolvedAt)
                .closedAt(status == CaseStatus.CLOSED ? resolvedAt : null).build()).getId();
    }

    long missing() {
        return cases.saveAndFlush(base(user()).reviewStatus(ReviewStatus.APPROVED).caseStatus(CaseStatus.MISSING)
                .approvedAt(now.minusYears(2)).build()).getId();
    }

    long pending(ReviewStatus status) {
        return cases.saveAndFlush(base(user()).reviewStatus(status).build()).getId();
    }

    long takenDown(LocalDateTime takenDownAt) {
        long moderator = user();
        return cases.saveAndFlush(base(user()).reviewStatus(ReviewStatus.TAKEN_DOWN).caseStatus(CaseStatus.MISSING)
                .approvedAt(takenDownAt.minusDays(1)).takedownReason("Hoax").takenDownBy(moderator)
                .takenDownAt(takenDownAt).build()).getId();
    }

    long rejected(LocalDateTime rejectedAt) {
        long id = cases.saveAndFlush(base(user()).reviewStatus(ReviewStatus.REJECTED).build()).getId();
        jdbc.update("INSERT INTO case_reviews (case_id, reviewer_id, decision, review_source, review_notes, created_at) "
                + "VALUES (?, ?, 'REJECTED', 'HUMAN', 'Not enough detail', ?)", id, user(), rejectedAt);
        return id;
    }

    void details(long caseId) {
        jdbc.update("INSERT INTO case_sensitive_details (case_id, reporter_relationship, medical_conditions) "
                + "VALUES (?, 'Sister', 'Asthma')", caseId);
    }

    long file(long caseId, CaseFilePurpose purpose) {
        return jdbc.queryForObject("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, uploaded_at, attached_at)
                VALUES (?, (SELECT reporter_id FROM cases WHERE id = ?), ?, ?, ?, 'application/pdf', 10, ?, ?, ?)
                RETURNING id""", Long.class, caseId, caseId, purpose.name(),
                purpose.visibility().name(), StorageKey.generate(purpose).value(),
                "a".repeat(64), now.minusYears(3), now.minusYears(3));
    }

    long comment(long caseId) {
        return jdbc.queryForObject("INSERT INTO comments (case_id, author_id, body) VALUES (?, ?, 'Seen her') "
                + "RETURNING id", Long.class, caseId, user());
    }

    Map<String, Object> caseRow(long id) {
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM cases WHERE id = ?", id);
        // A JDBC array equals only itself; as text it compares by content.
        row.compute("additional_contact_numbers", (column, numbers) -> String.valueOf(numbers));
        return row;
    }

    Map<String, Object> fileRow(long id) { return jdbc.queryForMap("SELECT * FROM case_files WHERE id = ?", id); }
    Map<String, Object> commentRow(long id) { return jdbc.queryForMap("SELECT * FROM comments WHERE id = ?", id); }

    boolean hasDetails(long caseId) {
        return jdbc.queryForObject("SELECT count(*) FROM case_sensitive_details WHERE case_id = ?", Integer.class,
                caseId) == 1;
    }

    int retentionAudits() {
        return jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE action LIKE 'RETENTION.%'", Integer.class);
    }
}
