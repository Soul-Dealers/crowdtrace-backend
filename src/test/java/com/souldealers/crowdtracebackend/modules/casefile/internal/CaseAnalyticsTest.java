package com.souldealers.crowdtracebackend.modules.casefile.internal;

import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.CaseCounts;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.CaseSnapshot;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.LastRun;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.RetentionCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSeed;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@WithMockUser(authorities = "MODERATOR")
class CaseAnalyticsTest extends CasePostgresTestSupport {
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 15, 0, 0);
    private static final AnalyticsWindow WINDOW = AnalyticsWindow.of(FROM, TO, null);

    @Autowired CaseAnalytics analytics;
    AnalyticsSeed seed;

    @BeforeEach
    void seed() {
        seed = new AnalyticsSeed(jdbc);
    }

    @Test
    void countsSubmissionsAndApprovalsPerBucketInsideTheRangeOnly() {
        LocalDateTime longAgo = FROM.minusDays(60);
        seed.submitted("ASHANTI", FROM.minusSeconds(1));
        seed.submitted("ASHANTI", FROM);
        seed.submitted("ASHANTI", TO.minusSeconds(1));
        seed.submitted("ASHANTI", TO);
        seed.approved("ASHANTI", longAgo, FROM.minusSeconds(1));
        seed.approved("ASHANTI", longAgo, FROM);
        seed.approved("ASHANTI", longAgo, TO.minusSeconds(1));
        seed.approved("ASHANTI", longAgo, TO);

        CaseCounts counts = analytics.cases(WINDOW);

        assertThat(counts.submitted().total()).isEqualTo(2);
        assertThat(counts.submitted().at(FROM)).isEqualTo(1);
        assertThat(counts.submitted().at(LocalDateTime.of(2026, 10, 14, 0, 0))).isEqualTo(1);
        assertThat(counts.approved().total()).isEqualTo(2);
        assertThat(counts.approved().at(FROM)).isEqualTo(1);
    }

    @Test
    void regionNarrowsCountsAndSnapshot() {
        seed.submitted("ASHANTI", FROM.plusDays(1));
        seed.submitted("VOLTA", FROM.plusDays(1));
        seed.approved("ASHANTI", FROM, FROM.plusDays(2));
        seed.approved("VOLTA", FROM, FROM.plusDays(2));
        seed.approved("VOLTA", FROM, FROM.plusDays(3));

        CaseCounts counts = analytics.cases(AnalyticsWindow.of(FROM, TO, "VOLTA"));

        assertThat(counts.submitted().total()).isEqualTo(3);
        assertThat(counts.approved().total()).isEqualTo(2);
        assertThat(counts.now()).isEqualTo(new CaseSnapshot(1, 2, 0, 0, 0, 0));
    }

    @Test
    void snapshotCountsEveryStateOnceAndIgnoresTheRange() {
        LocalDateTime outside = FROM.minusDays(90);
        seed.caseRow("OTI", "SUBMITTED", null, outside, null);
        seed.caseRow("OTI", "UNDER_REVIEW", null, outside, null);
        seed.caseRow("OTI", "APPROVED", "MISSING", outside, outside);
        seed.caseRow("OTI", "APPROVED", "FOUND_SAFE", outside, outside);
        seed.caseRow("OTI", "APPROVED", "CLOSED", outside, outside);
        seed.caseRow("OTI", "TAKEN_DOWN", "MISSING", outside, outside);
        seed.caseRow("OTI", "REJECTED", null, outside, null);

        assertThat(analytics.cases(WINDOW).now()).isEqualTo(new CaseSnapshot(2, 1, 1, 1, 1, 1));
    }

    @Test
    void retentionCountsDeleteRunsOnly() {
        seed.retentionRun("DRY_RUN", FROM.plusDays(1), "SUCCEEDED", 9, 9, 9, 9);
        seed.retentionRun("DELETE", FROM.plusDays(2), "SUCCEEDED", 3, 0, 5, 0);
        seed.retentionRun("DELETE", FROM.plusDays(3), "FAILED", 1, 2, 1, 4);
        seed.retentionRun("DELETE", FROM.minusDays(1), "SUCCEEDED", 7, 7, 7, 7);
        seed.retentionRun("DELETE", TO.plusDays(2), "FAILED", 8, 8, 8, 8);
        seed.retentionRun("DRY_RUN", TO.plusDays(3), "SUCCEEDED", 9, 9, 9, 9);

        RetentionCounts retention = analytics.retention(WINDOW);

        assertThat(retention).isEqualTo(new RetentionCounts(2, 1, 1, 4, 2, 6, 4,
                new LastRun(TO.plusDays(2), "FAILED")));
    }

    @Test
    void noRetentionRunGivesNoLastRun() {
        assertThat(analytics.retention(WINDOW)).isEqualTo(new RetentionCounts(0, 0, 0, 0, 0, 0, 0, null));
    }
}
