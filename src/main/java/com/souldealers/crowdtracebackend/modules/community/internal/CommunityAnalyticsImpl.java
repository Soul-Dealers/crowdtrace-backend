package com.souldealers.crowdtracebackend.modules.community.internal;

import com.souldealers.crowdtracebackend.modules.community.CommunityAnalytics;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.KindBuckets;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Transactional(readOnly = true)
class CommunityAnalyticsImpl implements CommunityAnalytics {
    private final JdbcClient jdbc;

    CommunityAnalyticsImpl(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A statement and its named parameters; package-visible so the query-plan test can EXPLAIN it. */
    record Sql(String text, Map<String, Object> params) {
    }

    @Override
    @RequiresModerator
    public CommunityCounts counts(AnalyticsWindow window) {
        KindBuckets buckets = new KindBuckets("comments", "removed", "follows");
        Sql bucketSql = bucketSql(window);
        jdbc.sql(bucketSql.text()).params(bucketSql.params()).query(buckets);
        Sql nowSql = followsNowSql(window);
        long followsNow = jdbc.sql(nowSql.text()).params(nowSql.params()).query(Long.class).single();
        return new CommunityCounts(buckets.get("comments"), buckets.get("removed"), buckets.get("follows"),
                followsNow);
    }

    /** Comments, removals and follows per bucket, as rows {@code (kind, bucket, n)}. */
    static Sql bucketSql(AnalyticsWindow window) {
        return new Sql("""
                SELECT 'comments' AS kind, date_trunc('%1$s', created_at) AS bucket, count(*) AS n
                FROM comments WHERE created_at >= :from AND created_at < :to%2$s GROUP BY 2
                UNION ALL
                SELECT 'removed', date_trunc('%1$s', removed_at), count(*)
                FROM comments WHERE removed_at >= :from AND removed_at < :to%2$s GROUP BY 2
                UNION ALL
                SELECT 'follows', date_trunc('%1$s', created_at), count(*)
                FROM case_follows WHERE created_at >= :from AND created_at < :to%2$s GROUP BY 2"""
                .formatted(window.bucket().sqlUnit(), region(window)), params(window, true));
    }

    static Sql followsNowSql(AnalyticsWindow window) {
        String where = window.region() == null ? "" : " WHERE true" + region(window);
        return new Sql("SELECT count(*) FROM case_follows" + where, params(window, false));
    }

    private static String region(AnalyticsWindow window) {
        return window.region() == null ? "" : " AND case_id IN (SELECT id FROM cases WHERE region = :region)";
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
