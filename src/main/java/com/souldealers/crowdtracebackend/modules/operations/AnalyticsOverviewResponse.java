package com.souldealers.crowdtracebackend.modules.operations;

import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsBucket;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Aggregate platform analytics for {@code [from, to)}: counts, durations in seconds, rates and bucket dates only.
 * Status emails, deliveries and retention ignore {@code region}.
 */
public record AnalyticsOverviewResponse(LocalDateTime from, LocalDateTime to, GhanaRegion region,
                                        AnalyticsBucket bucket, LocalDateTime generatedAt, Cases cases,
                                        Community community, Notifications notifications, Retention retention,
                                        List<SeriesPoint> series) {

    public record Cases(long submitted, long approved, long rejected, Double approvalRate,
                        Long medianReviewSeconds, Long p90ReviewSeconds, long resolved, long takenDown, Now now) {
    }

    public record Now(long pendingReview, long live, long resolved, long closed, long takenDown, long rejected) {
    }

    public record Community(long comments, long reports, Double reportsPer100Comments, long removed,
                            long reportsResolved, Long medianModerationResponseSeconds, long openReportsNow,
                            long follows, long followsNow) {
    }

    public record Notifications(long inApp, long inAppRead, long statusEmailsSent, long deliveriesFailed,
                                long deliveriesPending) {
    }

    public record Retention(long runs, long succeeded, long failed, long casesCleaned, long casesFailed,
                            long objectsDeleted, long objectsFailed, LastRun lastRun) {
    }

    public record LastRun(LocalDateTime finishedAt, String outcome) {
    }

    public record SeriesPoint(LocalDateTime start, long submitted, long approved, long rejected, long resolved,
                              long takenDown, long comments, long reports, long removed, long follows) {
    }
}
