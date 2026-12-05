package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.BucketCounts;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Transactional(readOnly = true)
class CaseAnalyticsImpl implements CaseAnalytics {
    static final String RETENTION_SQL = """
            SELECT count(*) AS runs,
                   count(*) FILTER (WHERE outcome = 'SUCCEEDED') AS succeeded,
                   count(*) FILTER (WHERE outcome = 'FAILED') AS failed,
                   coalesce(sum(cleaned), 0) AS cleaned, coalesce(sum(failed), 0) AS cases_failed,
                   coalesce(sum(objects_deleted), 0) AS objects_deleted,
                   coalesce(sum(objects_failed), 0) AS objects_failed
            FROM retention_runs
            WHERE mode = 'DELETE' AND finished_at >= :from AND finished_at < :to""";
    static final String LAST_RUN_SQL = """
            SELECT finished_at, outcome FROM retention_runs WHERE mode = 'DELETE'
            ORDER BY finished_at DESC, seq DESC LIMIT 1""";

    private final JdbcClient jdbc;

    CaseAnalyticsImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A statement and its named parameters; package-visible so the query-plan test can EXPLAIN it. */
    record Sql(String text, Map<String, Object> params) {
    }

    @Override
    @RequiresModerator
    public CaseCounts cases(AnalyticsWindow window) {
        Map<String, Map<LocalDateTime, Long>> byKind = Map.of("submitted", new HashMap<>(),
                "approved", new HashMap<>());
        Sql buckets = bucketSql(window);
        jdbc.sql(buckets.text()).params(buckets.params()).query(rs -> {
            byKind.get(rs.getString("kind")).put(rs.getTimestamp("bucket").toLocalDateTime(), rs.getLong("n"));
        });
        Sql snapshot = snapshotSql(window);
        CaseSnapshot now = jdbc.sql(snapshot.text()).params(snapshot.params()).query((rs, row) -> new CaseSnapshot(
                rs.getLong("pending"), rs.getLong("live"), rs.getLong("resolved"), rs.getLong("closed"),
                rs.getLong("taken_down"), rs.getLong("rejected"))).single();
        return new CaseCounts(new BucketCounts(byKind.get("submitted")), new BucketCounts(byKind.get("approved")),
                now);
    }

    @Override
    @RequiresModerator
    public RetentionCounts retention(AnalyticsWindow window) {
        LastRun last = jdbc.sql(LAST_RUN_SQL).query((rs, row) -> new LastRun(
                rs.getTimestamp("finished_at").toLocalDateTime(), rs.getString("outcome"))).optional().orElse(null);
        return jdbc.sql(RETENTION_SQL).param("from", window.from()).param("to", window.to())
                .query((rs, row) -> new RetentionCounts(rs.getLong("runs"), rs.getLong("succeeded"),
                        rs.getLong("failed"), rs.getLong("cleaned"), rs.getLong("cases_failed"),
                        rs.getLong("objects_deleted"), rs.getLong("objects_failed"), last)).single();
    }

    /** Submitted and approved counts per bucket, as rows {@code (kind, bucket, n)}. */
    static Sql bucketSql(AnalyticsWindow window) {
        String unit = window.bucket().sqlUnit();
        String region = window.region() == null ? "" : " AND region = :region";
        return new Sql("""
                SELECT 'submitted' AS kind, date_trunc('%1$s', submitted_at) AS bucket, count(*) AS n
                FROM cases WHERE submitted_at >= :from AND submitted_at < :to%2$s GROUP BY 2
                UNION ALL
                SELECT 'approved', date_trunc('%1$s', approved_at), count(*)
                FROM cases WHERE approved_at >= :from AND approved_at < :to%2$s GROUP BY 2"""
                .formatted(unit, region), params(window, true));
    }

    static Sql snapshotSql(AnalyticsWindow window) {
        String region = window.region() == null ? "" : " WHERE region = :region";
        return new Sql("""
                SELECT count(*) FILTER (WHERE review_status IN ('SUBMITTED', 'UNDER_REVIEW')) AS pending,
                       count(*) FILTER (WHERE review_status = 'APPROVED' AND case_status = 'MISSING') AS live,
                       count(*) FILTER (WHERE review_status = 'APPROVED'
                           AND case_status IN ('FOUND_SAFE', 'FOUND_DECEASED')) AS resolved,
                       count(*) FILTER (WHERE review_status = 'APPROVED' AND case_status = 'CLOSED') AS closed,
                       count(*) FILTER (WHERE review_status = 'TAKEN_DOWN') AS taken_down,
                       count(*) FILTER (WHERE review_status = 'REJECTED') AS rejected
                FROM cases""" + region, params(window, false));
    }

    private static Map<String, Object> params(AnalyticsWindow window, boolean range) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (range) {
            params.put("from", window.from());
            params.put("to", window.to());
        }
        if (window.region() != null) {
            params.put("region", window.region());
        }
        return params;
    }
}
