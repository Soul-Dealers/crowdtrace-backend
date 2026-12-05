package com.souldealers.crowdtracebackend.shared.analytics;

import java.time.LocalDateTime;
import java.util.Map;

/** Counts per bucket start, as {@code GROUP BY date_trunc(...)} returns them; buckets without rows are absent. */
public record BucketCounts(Map<LocalDateTime, Long> byBucket) {
    public BucketCounts {
        byBucket = Map.copyOf(byBucket);
    }

    public long total() {
        return byBucket.values().stream().mapToLong(Long::longValue).sum();
    }

    public long at(LocalDateTime key) {
        return byBucket.getOrDefault(key, 0L);
    }
}
