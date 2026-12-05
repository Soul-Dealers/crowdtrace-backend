package com.souldealers.crowdtracebackend.modules.governance.internal;

import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSql;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;

import java.util.List;

/** Exposes the date-range statements to the analytics query-plan test in another package. */
public final class GovernanceAnalyticsPlans {
    private GovernanceAnalyticsPlans() {
    }

    public static List<AnalyticsSql> rangeStatements(AnalyticsWindow window) {
        return List.of(GovernanceAnalyticsImpl.reviewBucketSql(window), GovernanceAnalyticsImpl.reviewTimeSql(window),
                GovernanceAnalyticsImpl.reportBucketSql(window), GovernanceAnalyticsImpl.reportSummarySql(window));
    }
}
