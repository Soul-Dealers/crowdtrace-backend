package com.souldealers.crowdtracebackend.modules.community;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.community.CommunityAnalytics.CommunityCounts;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSeed;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@WithMockUser(authorities = "MODERATOR")
class CommunityAnalyticsTest extends CasePostgresTestSupport {
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 15, 0, 0);
    private static final AnalyticsWindow WINDOW = AnalyticsWindow.of(FROM, TO, null);

    @Autowired CommunityAnalytics analytics;
    AnalyticsSeed seed;

    @BeforeEach
    void seed() {
        seed = new AnalyticsSeed(jdbc);
    }

    @Test
    void countsCommentsRemovalsAndFollowsInRange() {
        long caseId = seed.approved("ASHANTI", FROM.minusDays(10), FROM.minusDays(10));
        seed.comment(caseId, FROM.minusSeconds(1), null);
        seed.comment(caseId, FROM, null);
        seed.comment(caseId, FROM.plusDays(2), FROM.plusDays(3));
        seed.comment(caseId, TO, null);
        seed.follow(caseId, FROM.minusDays(1));
        seed.follow(caseId, FROM.plusDays(1));
        seed.follow(caseId, TO.minusSeconds(1));

        CommunityCounts counts = analytics.counts(WINDOW);

        assertThat(counts.comments().total()).isEqualTo(2);
        assertThat(counts.comments().at(FROM)).isEqualTo(1);
        assertThat(counts.removed().total()).isEqualTo(1);
        assertThat(counts.removed().at(FROM.plusDays(3))).isEqualTo(1);
        assertThat(counts.follows().total()).isEqualTo(2);
        assertThat(counts.followsNow()).isEqualTo(3);
    }

    @Test
    void removedIsCountedWhenRemovedNotWhenPosted() {
        long caseId = seed.approved("ASHANTI", FROM.minusDays(10), FROM.minusDays(10));
        seed.comment(caseId, FROM.minusDays(5), FROM.plusDays(1));

        CommunityCounts counts = analytics.counts(WINDOW);

        assertThat(counts.comments().total()).isZero();
        assertThat(counts.removed().total()).isEqualTo(1);
    }

    @Test
    void regionNarrowsAll() {
        long volta = seed.approved("VOLTA", FROM.minusDays(10), FROM.minusDays(10));
        long ashanti = seed.approved("ASHANTI", FROM.minusDays(10), FROM.minusDays(10));
        for (long caseId : new long[] {volta, ashanti}) {
            seed.comment(caseId, FROM.plusDays(1), null);
            seed.comment(caseId, FROM.plusDays(1), FROM.plusDays(2));
            seed.follow(caseId, FROM.plusDays(1));
            seed.follow(caseId, FROM.minusDays(1));
        }

        CommunityCounts counts = analytics.counts(AnalyticsWindow.of(FROM, TO, "VOLTA"));

        assertThat(counts.comments().total()).isEqualTo(2);
        assertThat(counts.removed().total()).isEqualTo(1);
        assertThat(counts.follows().total()).isEqualTo(1);
        assertThat(counts.followsNow()).isEqualTo(2);
    }
}
