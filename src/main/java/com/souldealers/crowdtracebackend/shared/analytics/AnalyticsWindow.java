package com.souldealers.crowdtracebackend.shared.analytics;

import com.souldealers.crowdtracebackend.shared.ValidationException;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * A UTC range {@code [from, to)} for aggregate analytics, its bucket size and an optional region filter.
 *
 * @param region a {@code GhanaRegion} name, or null for all regions
 */
public record AnalyticsWindow(LocalDateTime from, LocalDateTime to, AnalyticsBucket bucket, String region) {
    public static final Duration MAX_RANGE = Duration.ofDays(732);
    private static final Duration DAY_LIMIT = Duration.ofDays(31);
    private static final Duration WEEK_LIMIT = Duration.ofDays(182);

    /** Validates the range and picks the bucket: up to 31 days DAY, up to 26 weeks WEEK, else MONTH. */
    public static AnalyticsWindow of(LocalDateTime from, LocalDateTime to, String region) {
        if (!from.isBefore(to)) {
            throw new ValidationException("from must be before to");
        }
        Duration range = Duration.between(from, to);
        if (range.compareTo(MAX_RANGE) > 0) {
            throw new ValidationException("The range must be at most 732 days");
        }
        AnalyticsBucket bucket = range.compareTo(DAY_LIMIT) <= 0 ? AnalyticsBucket.DAY
                : range.compareTo(WEEK_LIMIT) <= 0 ? AnalyticsBucket.WEEK : AnalyticsBucket.MONTH;
        return new AnalyticsWindow(from, to, bucket, region);
    }

    /** The truncated start of every bucket that overlaps the range, oldest first. */
    public List<LocalDateTime> bucketKeys() {
        List<LocalDateTime> keys = new ArrayList<>();
        for (LocalDateTime key = bucket.truncate(from); key.isBefore(to); key = bucket.next(key)) {
            keys.add(key);
        }
        return keys;
    }
}
