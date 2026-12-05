package com.souldealers.crowdtracebackend.modules.notification.internal;

import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSql;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;

import java.util.List;

/** Exposes the date-range statements to the analytics query-plan test in another package. */
public final class NotificationAnalyticsPlans {
    private NotificationAnalyticsPlans() {
    }

    public static List<AnalyticsSql> rangeStatements(AnalyticsWindow window) {
        return List.of(NotificationAnalyticsImpl.inAppSql(window));
    }
}
