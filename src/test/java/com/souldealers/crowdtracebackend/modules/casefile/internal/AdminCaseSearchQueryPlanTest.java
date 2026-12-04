package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSearchQuery;
import com.souldealers.crowdtracebackend.modules.casefile.AdminCaseSort;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.shared.SortDirection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The admin case table must page through indexes, never read the whole table, at a realistic size. */
class AdminCaseSearchQueryPlanTest extends CasePostgresTestSupport {
    @Autowired JdbcClient client;

    private long reporter;

    @BeforeEach
    void seed() {
        jdbc.update("""
                INSERT INTO users (email, password_hash, display_name, role, account_status)
                SELECT 'plan' || g || '@example.com', 'x', 'Reporter', 'REGISTERED_USER', 'ACTIVE'
                FROM generate_series(1, 50) g
                """);
        reporter = jdbc.queryForObject("SELECT id FROM users WHERE email = 'plan7@example.com'", Long.class);
        jdbc.update("""
                INSERT INTO cases (reporter_id, full_name, age, gender, last_seen_date, region, last_seen_location,
                    physical_description, clothing, circumstances, public_contact_number, review_status, case_status,
                    submitted_at, approved_at, resolved_at, closed_at, updated_at)
                SELECT (SELECT id FROM users WHERE email = 'plan' || (1 + g % 50) || '@example.com'),
                    'Person ' || g || ' ' || md5(g::text), g % 90, (ARRAY['MALE','FEMALE','UNKNOWN'])[1 + g % 3],
                    date '2025-01-01' + (g % 600), (ARRAY['ASHANTI','GREATER_ACCRA','VOLTA','NORTHERN'])[1 + g % 4],
                    'Somewhere', 'Slim', 'Shirt', 'Missing', '+233200000000',
                    (ARRAY['SUBMITTED','APPROVED','APPROVED','APPROVED','REJECTED'])[1 + g % 5],
                    (ARRAY[NULL,'MISSING','FOUND_SAFE','CLOSED',NULL])[1 + g % 5],
                    s, CASE WHEN g % 5 IN (1,2,3) THEN s + interval '1 day' END,
                    CASE WHEN g % 5 IN (2,3) THEN s + interval '9 days' END,
                    CASE WHEN g % 5 = 3 THEN s + interval '10 days' END, s + interval '2 days'
                FROM generate_series(1, 20000) g, LATERAL (SELECT timestamp '2025-01-01' + g * interval '17 minutes') t(s)
                """);
        jdbc.execute("ANALYZE cases");
    }

    @Test
    void defaultSortUsesAnIndex() {
        assertIndexed(query(null, null, null, null, null));
    }

    @Test
    void everySortWithAStatusFilterUsesAnIndex() {
        for (AdminCaseSort sort : AdminCaseSort.values()) {
            for (SortDirection direction : SortDirection.values()) {
                assertIndexed(query(sort, direction, Set.of(ReviewStatus.APPROVED), null, null));
            }
        }
    }

    @Test
    void nameSearchUsesAnIndex() {
        assertIndexed(query(null, null, null, "person 1234", null));
    }

    @Test
    void reporterSearchUsesAnIndex() {
        assertIndexed(query(null, null, null, null, reporter));
    }

    @Test
    void fileLookupForCaseHistoryUsesAnIndexIncludingDeletedFiles() {
        jdbc.update("""
                INSERT INTO case_files (case_id, uploaded_by, purpose, visibility, storage_key, content_type,
                    size_bytes, checksum_sha256, attached_at, deleted_at)
                SELECT c.id, c.reporter_id, 'PHOTO', 'PUBLIC', 'plan/' || c.id || '/' || n, 'image/jpeg', 10,
                    repeat('a', 64), now(), CASE WHEN n = 1 THEN now() END
                FROM cases c, generate_series(1, 2) n
                """);
        jdbc.execute("ANALYZE case_files");
        long caseId = jdbc.queryForObject("SELECT min(id) FROM cases", Long.class);

        String plan = client.sql("EXPLAIN (FORMAT JSON) " + AdminCaseSearchServiceImpl.FILE_IDS_SQL)
                .param("caseId", caseId).query(String.class).single();
        assertThat(plan).as(plan).doesNotContain("Seq Scan");
    }

    private static AdminCaseSearchQuery query(AdminCaseSort sort, SortDirection direction, Set<ReviewStatus> statuses,
                                              String q, Long reporterId) {
        return new AdminCaseSearchQuery(sort, direction, statuses, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, q, reporterId);
    }

    private void assertIndexed(AdminCaseSearchQuery query) {
        AdminCaseSearchServiceImpl.Sql sql = AdminCaseSearchServiceImpl.sqlFor(query, null, 26);
        String plan = client.sql("EXPLAIN (FORMAT JSON) " + sql.text()).params(sql.params()).query(String.class)
                .single();
        assertThat(plan).as("%s %s q=%s reporter=%s%n%s", query.sort(), query.direction(), query.q(),
                query.reporterId(), plan).doesNotContain("Seq Scan");
    }
}
