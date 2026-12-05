package com.souldealers.crowdtracebackend.shared.analytics;

import org.springframework.jdbc.core.RowCallbackHandler;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Collects {@code (kind, bucket, n)} rows from one {@code UNION ALL} of bucketed counts into per-kind counts. */
public final class KindBuckets implements RowCallbackHandler {
    private final Map<String, Map<LocalDateTime, Long>> byKind = new LinkedHashMap<>();

    public KindBuckets(String... kinds) {
        for (String kind : kinds) {
            byKind.put(kind, new HashMap<>());
        }
    }

    @Override
    public void processRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        byKind.get(rs.getString("kind")).put(rs.getTimestamp("bucket").toLocalDateTime(), rs.getLong("n"));
    }

    public BucketCounts get(String kind) {
        return new BucketCounts(byKind.get(kind));
    }
}
