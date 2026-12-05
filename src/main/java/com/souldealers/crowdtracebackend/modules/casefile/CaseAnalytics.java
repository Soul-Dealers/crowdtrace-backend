package com.souldealers.crowdtracebackend.modules.casefile;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.BucketCounts;

import java.time.LocalDateTime;

/** Aggregate case and retention-run counts for admin analytics; every count is computed in the database. */
public interface CaseAnalytics {

    /** Submissions and approvals in the window's range and region, plus the region's current state counts. */
    @RequiresModerator
    CaseCounts cases(AnalyticsWindow window);

    /** DELETE retention runs finished in the range, all regions; the last run ignores the range. */
    @RequiresModerator
    RetentionCounts retention(AnalyticsWindow window);

    record CaseCounts(BucketCounts submitted, BucketCounts approved, CaseSnapshot now) {
    }

    /** Current counts by state, ignoring the range. */
    record CaseSnapshot(long pendingReview, long live, long resolved, long closed, long takenDown,
                        long rejected) {
    }

    record RetentionCounts(long runs, long succeeded, long failed, long casesCleaned, long casesFailed,
                           long objectsDeleted, long objectsFailed, LastRun lastRun) {
    }

    record LastRun(LocalDateTime finishedAt, String outcome) {
    }
}
