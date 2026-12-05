package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import com.souldealers.crowdtracebackend.shared.analytics.BucketCounts;

/** Aggregate comment and follow counts for admin analytics; every count is computed in the database. */
public interface CommunityAnalytics {

    /**
     * Comments posted, comments removed and follows made in the window's range and region. Unfollowing deletes
     * the row, so follows are those still active; {@code followsNow} is every active follow in the region.
     */
    @RequiresModerator
    CommunityCounts counts(AnalyticsWindow window);

    record CommunityCounts(BucketCounts comments, BucketCounts removed, BucketCounts follows, long followsNow) {
    }
}
