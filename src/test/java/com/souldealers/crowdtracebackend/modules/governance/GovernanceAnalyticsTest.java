package com.souldealers.crowdtracebackend.modules.governance;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics.ReportCounts;
import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics.ReviewCounts;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSeed;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@WithMockUser(authorities = "MODERATOR")
class GovernanceAnalyticsTest extends CasePostgresTestSupport {
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 15, 0, 0);
    private static final AnalyticsWindow WINDOW = AnalyticsWindow.of(FROM, TO, null);

    @Autowired GovernanceAnalytics analytics;
    AnalyticsSeed seed;

    @BeforeEach
    void seed() {
        seed = new AnalyticsSeed(jdbc);
    }

    @Test
    void firstReviewOnlyCountsTowardReviewTime() {
        LocalDateTime submitted = FROM.plusDays(1);
        long caseId = seed.submitted("ASHANTI", submitted);
        seed.review(caseId, "APPROVED", submitted.plusHours(2));
        seed.review(caseId, "REJECTED", submitted.plusHours(10));

        ReviewCounts reviews = analytics.reviews(WINDOW);

        assertThat(reviews.medianReviewSeconds()).isEqualTo(7200);
        assertThat(reviews.p90ReviewSeconds()).isEqualTo(7200);
        assertThat(reviews.rejected().total()).isEqualTo(1);
    }

    @Test
    void firstReviewBeforeTheRangeIsNotCounted() {
        long caseId = seed.submitted("ASHANTI", FROM.minusDays(3));
        seed.review(caseId, "APPROVED", FROM.minusDays(2));
        seed.review(caseId, "REJECTED", FROM.plusDays(1));

        assertThat(analytics.reviews(WINDOW).medianReviewSeconds()).isNull();
    }

    @Test
    void medianAndP90AcrossCases() {
        for (int hours = 1; hours <= 10; hours++) {
            long caseId = seed.submitted("ASHANTI", FROM);
            seed.review(caseId, "APPROVED", FROM.plusHours(hours));
        }

        ReviewCounts reviews = analytics.reviews(WINDOW);

        assertThat(reviews.medianReviewSeconds()).isEqualTo(19800);
        // percentile_cont(0.9) over 1h..10h interpolates at position 8.1: 9h + 0.1h.
        assertThat(reviews.p90ReviewSeconds()).isEqualTo(32760);
    }

    @Test
    void resolutionsAndTakedownsComeFromTheAuditLog() {
        long caseId = seed.approved("ASHANTI", FROM.minusDays(5), FROM.minusDays(4));
        seed.statusChanged(caseId, "MISSING", "FOUND_SAFE", FROM.plusDays(1));
        seed.statusChanged(caseId, "FOUND_SAFE", "MISSING", FROM.plusDays(2));
        seed.statusChanged(caseId, "MISSING", "FOUND_DECEASED", FROM.plusDays(3));
        seed.statusChanged(caseId, "FOUND_DECEASED", "CLOSED", FROM.plusDays(4));
        seed.statusChanged(caseId, "MISSING", "FOUND_SAFE", TO);
        seed.takenDown(caseId, FROM.plusDays(5));
        seed.takenDown(caseId, FROM.minusSeconds(1));

        ReviewCounts reviews = analytics.reviews(WINDOW);

        assertThat(reviews.resolved().total()).isEqualTo(2);
        assertThat(reviews.resolved().at(FROM.plusDays(1))).isEqualTo(1);
        assertThat(reviews.takenDown().total()).isEqualTo(1);
    }

    @Test
    void regionNarrowsReviewsAndLifecycleEvents() {
        long volta = seed.submitted("VOLTA", FROM);
        long ashanti = seed.submitted("ASHANTI", FROM);
        seed.review(volta, "REJECTED", FROM.plusHours(1));
        seed.review(ashanti, "REJECTED", FROM.plusHours(3));
        seed.statusChanged(volta, "MISSING", "FOUND_SAFE", FROM.plusDays(1));
        seed.statusChanged(ashanti, "MISSING", "FOUND_SAFE", FROM.plusDays(1));
        seed.takenDown(ashanti, FROM.plusDays(1));

        ReviewCounts reviews = analytics.reviews(AnalyticsWindow.of(FROM, TO, "VOLTA"));

        assertThat(reviews.rejected().total()).isEqualTo(1);
        assertThat(reviews.medianReviewSeconds()).isEqualTo(3600);
        assertThat(reviews.resolved().total()).isEqualTo(1);
        assertThat(reviews.takenDown().total()).isZero();
    }

    @Test
    void reportsFilterByRegionThroughTheirComment() {
        long volta = seed.approved("VOLTA", FROM, FROM);
        long ashanti = seed.approved("ASHANTI", FROM, FROM);
        seed.report(seed.comment(volta, FROM, null), FROM.plusHours(1), null);
        seed.report(seed.comment(ashanti, FROM, null), FROM.plusHours(1), null);

        assertThat(analytics.reports(AnalyticsWindow.of(FROM, TO, "VOLTA")).filed().total()).isEqualTo(1);
        assertThat(analytics.reports(WINDOW).filed().total()).isEqualTo(2);
    }

    @Test
    void moderationResponseAndOpenNow() {
        long caseId = seed.approved("ASHANTI", FROM, FROM);
        long comment = seed.comment(caseId, FROM, null);
        seed.report(comment, FROM.plusDays(1), FROM.plusDays(1).plusHours(1));
        seed.report(comment, FROM.plusDays(2), FROM.plusDays(2).plusHours(3));
        seed.report(comment, FROM.minusDays(2), FROM.minusDays(1));
        seed.report(comment, FROM.minusDays(30), null);

        ReportCounts reports = analytics.reports(WINDOW);

        assertThat(reports.filed().total()).isEqualTo(2);
        assertThat(reports.resolved()).isEqualTo(2);
        assertThat(reports.medianResponseSeconds()).isEqualTo(7200);
        assertThat(reports.openNow()).isEqualTo(1);
    }

    @Test
    void nothingInRangeGivesNullMedians() {
        ReviewCounts reviews = analytics.reviews(WINDOW);
        ReportCounts reports = analytics.reports(WINDOW);

        assertThat(reviews.medianReviewSeconds()).isNull();
        assertThat(reviews.p90ReviewSeconds()).isNull();
        assertThat(reviews.rejected().total()).isZero();
        assertThat(reports.medianResponseSeconds()).isNull();
        assertThat(reports.resolved()).isZero();
        assertThat(reports.openNow()).isZero();
    }
}
