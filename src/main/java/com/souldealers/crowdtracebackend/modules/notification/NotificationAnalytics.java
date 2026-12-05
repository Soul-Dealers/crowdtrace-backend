package com.souldealers.crowdtracebackend.modules.notification;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;

/** Aggregate notification counts for admin analytics; every count is computed in the database. */
public interface NotificationAnalytics {

    /**
     * In-app notifications created in the range and region, and of those the read ones; status emails sent in the
     * range (all regions); notification deliveries failed or stuck now (all regions, any time).
     */
    @RequiresModerator
    NotificationCounts counts(AnalyticsWindow window);

    record NotificationCounts(long inApp, long inAppRead, long statusEmailsSent, long deliveriesFailed,
                              long deliveriesPending) {
    }
}
