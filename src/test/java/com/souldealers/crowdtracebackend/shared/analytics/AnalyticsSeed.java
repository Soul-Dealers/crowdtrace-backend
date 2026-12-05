package com.souldealers.crowdtracebackend.shared.analytics;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Inserts analytics rows with chosen timestamps, satisfying the schema's lifecycle checks. */
public final class AnalyticsSeed {
    private final JdbcTemplate jdbc;
    private Long actor;

    public AnalyticsSeed(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long user() {
        return user("analytics-" + UUID.randomUUID() + "@example.com", "REGISTERED_USER");
    }

    public long user(String email, String role) {
        return jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, display_name, role, account_status)
                VALUES (?, 'x', 'Analytics', ?, 'ACTIVE') RETURNING id
                """, Long.class, email, role);
    }

    private long actor() {
        if (actor == null) {
            actor = user("analytics-moderator-" + UUID.randomUUID() + "@example.com", "MODERATOR");
        }
        return actor;
    }

    /** A pending case submitted at {@code submittedAt}. */
    public long submitted(String region, LocalDateTime submittedAt) {
        return caseRow(region, "SUBMITTED", null, submittedAt, null);
    }

    /** An approved, missing case. */
    public long approved(String region, LocalDateTime submittedAt, LocalDateTime approvedAt) {
        return caseRow(region, "APPROVED", "MISSING", submittedAt, approvedAt);
    }

    public long caseRow(String region, String reviewStatus, String caseStatus, LocalDateTime submittedAt,
                        LocalDateTime approvedAt) {
        return caseRow(region, reviewStatus, caseStatus, submittedAt, approvedAt, "Kofi Mensah", "Slim",
                "Did not return");
    }

    public long caseRow(String region, String reviewStatus, String caseStatus, LocalDateTime submittedAt,
                        LocalDateTime approvedAt, String fullName, String description, String circumstances) {
        boolean ended = caseStatus != null && !caseStatus.equals("MISSING");
        boolean takenDown = reviewStatus.equals("TAKEN_DOWN");
        return jdbc.queryForObject("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status,
                    case_status, submitted_at, approved_at, resolved_at, closed_at, takedown_reason,
                    taken_down_by, taken_down_at)
                VALUES (?, ?, 30, 'MALE', DATE '2026-09-30', ?, 'Madina', ?, 'Blue shirt', ?, '+233200000000',
                    ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, actor(), fullName, region, description, circumstances, reviewStatus, caseStatus,
                ts(submittedAt), ts(approvedAt), ended ? ts(submittedAt) : null,
                "CLOSED".equals(caseStatus) ? ts(submittedAt) : null, takenDown ? "Spam" : null,
                takenDown ? actor() : null, takenDown ? ts(submittedAt) : null);
    }

    public long review(long caseId, String decision, LocalDateTime createdAt) {
        return review(caseId, decision, createdAt, decision.equals("REJECTED") ? "Not a real case" : null);
    }

    public long review(long caseId, String decision, LocalDateTime createdAt, String notes) {
        return jdbc.queryForObject("""
                INSERT INTO case_reviews (case_id, reviewer_id, decision, review_source, review_notes, created_at)
                VALUES (?, ?, ?, 'HUMAN', ?, ?) RETURNING id
                """, Long.class, caseId, actor(), decision, notes, ts(createdAt));
    }

    public void statusChanged(long caseId, String fromStatus, String toStatus, LocalDateTime occurredAt) {
        jdbc.update("""
                INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, metadata, occurred_at)
                VALUES (?, 'MODERATOR', 'CASE.STATUS_CHANGED', 'CASE', ?,
                    jsonb_build_object('fromStatus', ?::text, 'toStatus', ?::text), ?)
                """, actor(), caseId, fromStatus, toStatus, ts(occurredAt));
    }

    public void takenDown(long caseId, LocalDateTime occurredAt) {
        jdbc.update("""
                INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, occurred_at)
                VALUES (?, 'MODERATOR', 'CASE.TAKEN_DOWN', 'CASE', ?, ?)
                """, actor(), caseId, ts(occurredAt));
    }

    public long comment(long caseId, LocalDateTime createdAt, LocalDateTime removedAt) {
        return comment(caseId, createdAt, removedAt, "A sighting near the market");
    }

    public long comment(long caseId, LocalDateTime createdAt, LocalDateTime removedAt, String body) {
        return jdbc.queryForObject("""
                INSERT INTO comments (case_id, author_id, body, moderation_status, created_at, removed_at)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, caseId, actor(), body, removedAt == null ? "VISIBLE" : "REMOVED",
                ts(createdAt), ts(removedAt));
    }

    /** A report by a fresh user; resolved (dismissed) at {@code resolvedAt} when it is not null. */
    public long report(long commentId, LocalDateTime createdAt, LocalDateTime resolvedAt) {
        return report(commentId, createdAt, resolvedAt, "Spam link", "Checked");
    }

    public long report(long commentId, LocalDateTime createdAt, LocalDateTime resolvedAt, String details,
                       String notes) {
        boolean resolved = resolvedAt != null;
        return jdbc.queryForObject("""
                INSERT INTO content_reports (comment_id, reporter_id, reason, details, status, resolution,
                    moderator_id, resolution_notes, created_at, resolved_at)
                VALUES (?, ?, 'OTHER', ?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, commentId, user(), details, resolved ? "RESOLVED" : "OPEN",
                resolved ? "DISMISSED" : null, resolved ? actor() : null, resolved ? notes : null, ts(createdAt),
                ts(resolvedAt));
    }

    public void follow(long caseId, LocalDateTime createdAt) {
        jdbc.update("INSERT INTO case_follows (user_id, case_id, created_at) VALUES (?, ?, ?)", user(), caseId,
                ts(createdAt));
    }

    public void notification(long caseId, LocalDateTime createdAt, LocalDateTime readAt) {
        jdbc.update("""
                INSERT INTO notifications (recipient_id, case_id, type, case_status, event_id, read_at, created_at)
                VALUES (?, ?, 'CASE_STATUS_CHANGED', 'MISSING', ?, ?, ?)
                """, user(), caseId, UUID.randomUUID().toString(), ts(readAt), ts(createdAt));
    }

    public void statusEmail(LocalDateTime sentAt) {
        jdbc.update("INSERT INTO reporter_status_emails (event_id, sent_at) VALUES (?, ?)",
                UUID.randomUUID().toString(), ts(sentAt));
    }

    public void publication(String listenerId, LocalDateTime publishedAt, LocalDateTime completedAt,
                            String status) {
        jdbc.update("""
                INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date,
                    completion_date, status)
                VALUES (?, ?, 'com.example.Event', '{}', ?, ?, ?)
                """, UUID.randomUUID(), listenerId, utc(publishedAt), utc(completedAt), status);
    }

    public void retentionRun(String mode, LocalDateTime finishedAt, String outcome, int cleaned, int failed,
                             int objectsDeleted, int objectsFailed) {
        jdbc.update("""
                INSERT INTO retention_runs (run_id, mode, started_at, finished_at, scanned, cleaned, skipped,
                    failed, objects_deleted, objects_failed, outcome)
                VALUES (?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)
                """, UUID.randomUUID(), mode, ts(finishedAt.minusMinutes(1)), ts(finishedAt), cleaned + failed,
                cleaned, failed, objectsDeleted, objectsFailed, outcome);
    }

    private static Timestamp ts(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }

    private static java.time.OffsetDateTime utc(LocalDateTime t) {
        return t == null ? null : t.atOffset(ZoneOffset.UTC);
    }
}
