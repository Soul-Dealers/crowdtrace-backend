package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.BucketCounts;

/** Aggregate review, lifecycle and report counts for admin analytics; every count is computed in the database. */
public interface GovernanceAnalytics {

    /**
     * Rejections, review time (each case's first decision), and resolutions and takedowns from the audit log, in
     * the window's range and region.
     */
    @RequiresModerator
    ReviewCounts reviews(AnalyticsWindow window);

    /** Reports filed and resolved in the range, and open now, in the region (through each report's comment). */
    @RequiresModerator
    ReportCounts reports(AnalyticsWindow window);

    /** Durations are whole seconds, null when nothing was decided in the range. */
    record ReviewCounts(BucketCounts rejected, BucketCounts resolved, BucketCounts takenDown,
                        Long medianReviewSeconds, Long p90ReviewSeconds) {
    }

    record ReportCounts(BucketCounts filed, long resolved, Long medianResponseSeconds, long openNow) {
    }
}
