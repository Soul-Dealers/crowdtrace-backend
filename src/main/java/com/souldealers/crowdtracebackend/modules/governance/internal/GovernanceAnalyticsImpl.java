package com.souldealers.crowdtracebackend.modules.governance.internal;

import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSql;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.KindBuckets;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reads cases, comments and the audit log only through read-only subqueries; never writes. */
@Service
@Transactional(readOnly = true)
class GovernanceAnalyticsImpl implements GovernanceAnalytics {
    private static final String CASE_IN_REGION = "SELECT id FROM cases WHERE region = :region";

    private final JdbcClient jdbc;

    GovernanceAnalyticsImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @RequiresModerator
    public ReviewCounts reviews(AnalyticsWindow window) {
        KindBuckets buckets = new KindBuckets("rejected", "resolved", "takenDown");
        AnalyticsSql bucketSql = reviewBucketSql(window);
        jdbc.sql(bucketSql.text()).params(bucketSql.params()).query(buckets);
        AnalyticsSql timeSql = reviewTimeSql(window);
        Long[] times = jdbc.sql(timeSql.text()).params(timeSql.params())
                .query((rs, row) -> new Long[] {seconds(rs, "median"), seconds(rs, "p90")}).single();
        return new ReviewCounts(buckets.get("rejected"), buckets.get("resolved"), buckets.get("takenDown"),
                times[0], times[1]);
    }

    @Override
    @RequiresModerator
    public ReportCounts reports(AnalyticsWindow window) {
        KindBuckets buckets = new KindBuckets("filed");
        AnalyticsSql filedSql = reportBucketSql(window);
        jdbc.sql(filedSql.text()).params(filedSql.params()).query(buckets);
        AnalyticsSql summarySql = reportSummarySql(window);
        return jdbc.sql(summarySql.text()).params(summarySql.params())
                .query((rs, row) -> new ReportCounts(buckets.get("filed"), rs.getLong("resolved"),
                        seconds(rs, "median"), rs.getLong("open_now"))).single();
    }

    /** Rejections, resolutions and takedowns per bucket, as rows {@code (kind, bucket, n)}. */
    static AnalyticsSql reviewBucketSql(AnalyticsWindow window) {
        String unit = window.bucket().sqlUnit();
        boolean region = window.region() != null;
        String reviewRegion = region ? " AND case_id IN (" + CASE_IN_REGION + ")" : "";
        String auditRegion = region ? " AND target_id IN (" + CASE_IN_REGION + ")" : "";
        return new AnalyticsSql("""
                SELECT 'rejected' AS kind, date_trunc('%1$s', created_at) AS bucket, count(*) AS n
                FROM case_reviews
                WHERE decision = 'REJECTED' AND created_at >= :from AND created_at < :to%2$s GROUP BY 2
                UNION ALL
                SELECT CASE WHEN action = 'CASE.TAKEN_DOWN' THEN 'takenDown' ELSE 'resolved' END,
                       date_trunc('%1$s', occurred_at), count(*)
                FROM audit_events
                WHERE action IN ('CASE.STATUS_CHANGED', 'CASE.TAKEN_DOWN') AND target_type = 'CASE'
                  AND occurred_at >= :from AND occurred_at < :to
                  AND (action = 'CASE.TAKEN_DOWN' OR metadata ->> 'toStatus' IN ('FOUND_SAFE', 'FOUND_DECEASED'))%3$s
                GROUP BY 1, 2""".formatted(unit, reviewRegion, auditRegion), params(window));
    }

    /** Median and p90 of first-decision time for cases whose first decision is in the range. */
    static AnalyticsSql reviewTimeSql(AnalyticsWindow window) {
        String region = window.region() == null ? "" : " AND r.case_id IN (" + CASE_IN_REGION + ")";
        return new AnalyticsSql("""
                SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY t.secs) AS median,
                       percentile_cont(0.9) WITHIN GROUP (ORDER BY t.secs) AS p90
                FROM (SELECT extract(epoch FROM r.created_at
                                     - (SELECT k.submitted_at FROM cases k WHERE k.id = r.case_id)) AS secs
                      FROM case_reviews r
                      WHERE r.created_at >= :from AND r.created_at < :to%s
                        AND r.id = (SELECT e.id FROM case_reviews e WHERE e.case_id = r.case_id
                                    ORDER BY e.created_at, e.id LIMIT 1)) t"""
                .formatted(region), params(window));
    }

    static AnalyticsSql reportBucketSql(AnalyticsWindow window) {
        return new AnalyticsSql("""
                SELECT 'filed' AS kind, date_trunc('%s', created_at) AS bucket, count(*) AS n
                FROM content_reports WHERE created_at >= :from AND created_at < :to%s GROUP BY 2"""
                .formatted(window.bucket().sqlUnit(), reportRegion(window)), params(window));
    }

    /** Reports resolved in the range and their median response time, plus reports open now. */
    static AnalyticsSql reportSummarySql(AnalyticsWindow window) {
        String region = reportRegion(window);
        return new AnalyticsSql("""
                SELECT (SELECT count(*) FROM content_reports WHERE status = 'OPEN'%1$s) AS open_now,
                       count(*) AS resolved,
                       percentile_cont(0.5) WITHIN GROUP (
                           ORDER BY extract(epoch FROM resolved_at - created_at)) AS median
                FROM content_reports WHERE resolved_at >= :from AND resolved_at < :to%1$s"""
                .formatted(region), params(window));
    }

    private static String reportRegion(AnalyticsWindow window) {
        return window.region() == null ? ""
                : " AND comment_id IN (SELECT c.id FROM comments c JOIN cases k ON k.id = c.case_id"
                        + " WHERE k.region = :region)";
    }

    private static Map<String, Object> params(AnalyticsWindow window) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("from", window.from());
        params.put("to", window.to());
        if (window.region() != null) {
            params.put("region", window.region());
        }
        return params;
    }

    private static Long seconds(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : Math.round(value);
    }
}
