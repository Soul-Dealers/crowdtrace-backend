package com.souldealers.crowdtracebackend.modules.operations;

import com.souldealers.crowdtracebackend.modules.casefile.internal.CaseAnalyticsPlans;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.community.internal.CommunityAnalyticsPlans;
import com.souldealers.crowdtracebackend.modules.governance.internal.GovernanceAnalyticsPlans;
import com.souldealers.crowdtracebackend.modules.notification.internal.NotificationAnalyticsPlans;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSql;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.LocalDateTime;
import java.util.List;


/** A 30-day analytics window over two years of data must read through indexes, never a whole table. */
class AnalyticsQueryPlanTest extends CasePostgresTestSupport {
    private static final AnalyticsWindow WINDOW = AnalyticsWindow.of(LocalDateTime.of(2026, 1, 1, 0, 0),
            LocalDateTime.of(2026, 1, 31, 0, 0), null);

    @Autowired JdbcClient client;

    @BeforeEach
    void seed() {
        long actor = jdbc.queryForObject("""
                INSERT INTO users (email, password_hash, display_name, role, account_status)
                VALUES ('plan-moderator@example.com', 'x', 'Moderator', 'MODERATOR', 'ACTIVE') RETURNING id
                """, Long.class);
        jdbc.update("""
                INSERT INTO users (email, password_hash, display_name, role, account_status)
                SELECT 'plan-' || g || '@example.com', 'x', 'User', 'REGISTERED_USER', 'ACTIVE'
                FROM generate_series(1, 200) g""");
        jdbc.update("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status,
                    case_status, submitted_at, approved_at)
                SELECT ?, 'Case', 30, 'MALE', DATE '2025-01-01', (ARRAY['AHAFO','ASHANTI','BONO','BONO_EAST',
                    'CENTRAL','EASTERN','GREATER_ACCRA','NORTH_EAST','NORTHERN','OTI','SAVANNAH','UPPER_EAST',
                    'UPPER_WEST','VOLTA','WESTERN','WESTERN_NORTH'])[1 + g % 16], 'Town', 'd', 'c', 'c', '+2330',
                    'APPROVED', 'MISSING', timestamp '2025-01-01' + g * interval '52 minutes',
                    timestamp '2025-01-01' + g * interval '52 minutes' + interval '1 hour'
                FROM generate_series(1, 20000) g""", actor);
        jdbc.update("""
                INSERT INTO case_reviews (case_id, reviewer_id, decision, review_source, review_notes, created_at)
                SELECT id, ?, CASE WHEN id % 10 = 0 THEN 'REJECTED' ELSE 'APPROVED' END, 'HUMAN', 'n',
                    approved_at FROM cases""", actor);
        jdbc.update("""
                INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, metadata, occurred_at)
                SELECT ?, 'MODERATOR', (ARRAY['CASE.STATUS_CHANGED','CASE.TAKEN_DOWN','CASE.APPROVED'])[1 + g % 3],
                    'CASE', g % 20000, jsonb_build_object('toStatus', 'FOUND_SAFE'),
                    timestamp '2025-01-01' + g * interval '20 minutes'
                FROM generate_series(1, 50000) g""", actor);
        jdbc.update("""
                INSERT INTO comments (case_id, author_id, body, moderation_status, created_at, removed_at)
                SELECT k.min + g % 20000, ?, 'c', CASE WHEN g % 20 = 0 THEN 'REMOVED' ELSE 'VISIBLE' END,
                    timestamp '2025-01-01' + g * interval '20 minutes',
                    CASE WHEN g % 20 = 0 THEN timestamp '2025-01-01' + g * interval '20 minutes' + interval '1 hour' END
                FROM generate_series(1, 50000) g, (SELECT min(id) AS min FROM cases) k""", actor);
        jdbc.update("""
                INSERT INTO content_reports (comment_id, reporter_id, reason, status, resolution, moderator_id,
                    created_at, resolved_at)
                SELECT c.min + g, ?, 'SPAM', CASE WHEN g % 1000 = 0 THEN 'OPEN' ELSE 'RESOLVED' END,
                    CASE WHEN g % 1000 = 0 THEN NULL ELSE 'DISMISSED' END,
                    CASE WHEN g % 1000 = 0 THEN NULL ELSE ? END,
                    timestamp '2025-01-01' + g * interval '50 minutes',
                    CASE WHEN g % 1000 = 0 THEN NULL
                         ELSE timestamp '2025-01-01' + g * interval '50 minutes' + interval '2 hours' END
                FROM generate_series(1, 20000) g, (SELECT min(id) AS min FROM comments) c""", actor, actor);
        jdbc.update("""
                INSERT INTO case_follows (user_id, case_id, created_at)
                SELECT u.min + g % 200, k.min + g / 200, timestamp '2025-01-01' + g * interval '20 minutes'
                FROM generate_series(0, 49999) g,
                     (SELECT min(id) AS min FROM users WHERE email LIKE 'plan-%%') u,
                     (SELECT min(id) AS min FROM cases) k""");
        jdbc.update("""
                INSERT INTO notifications (recipient_id, case_id, type, case_status, event_id, created_at)
                SELECT u.min + g % 200, k.min + g % 20000, 'CASE_STATUS_CHANGED', 'MISSING', 'e' || g,
                    timestamp '2025-01-01' + g * interval '20 minutes'
                FROM generate_series(1, 50000) g,
                     (SELECT min(id) AS min FROM users WHERE email LIKE 'plan-%%') u,
                     (SELECT min(id) AS min FROM cases) k""");
        jdbc.update("""
                INSERT INTO reporter_status_emails (event_id, sent_at)
                SELECT 's' || g, timestamp '2025-01-01' + g * interval '50 minutes'
                FROM generate_series(1, 20000) g""");
        jdbc.execute("ANALYZE");
    }

    @Test
    void caseRangeQueriesUseIndexes() {
        assertIndexed(CaseAnalyticsPlans.rangeStatements(WINDOW));
    }

    @Test
    void governanceRangeQueriesUseIndexes() {
        assertIndexed(GovernanceAnalyticsPlans.rangeStatements(WINDOW));
    }

    @Test
    void communityRangeQueriesUseIndexes() {
        assertIndexed(CommunityAnalyticsPlans.rangeStatements(WINDOW));
    }

    @Test
    void notificationRangeQueriesUseIndexes() {
        assertIndexed(NotificationAnalyticsPlans.rangeStatements(WINDOW));
    }

    private void assertIndexed(List<AnalyticsSql> statements) {
        SoftAssertions.assertSoftly(softly -> {
            for (AnalyticsSql sql : statements) {
                String plan = client.sql("EXPLAIN (FORMAT JSON) " + sql.text()).params(sql.params())
                        .query(String.class).single();
                softly.assertThat(plan).as("%s%n%s", sql.text(), plan).doesNotContain("Seq Scan");
            }
        });
    }
}
