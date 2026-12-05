package com.souldealers.crowdtracebackend.modules.notification;

import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.notification.NotificationAnalytics.NotificationCounts;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsSeed;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.test.context.support.WithMockUser;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@WithMockUser(authorities = "MODERATOR")
class NotificationAnalyticsTest extends CasePostgresTestSupport {
    private static final LocalDateTime FROM = LocalDateTime.of(2026, 10, 1, 0, 0);
    private static final LocalDateTime TO = LocalDateTime.of(2026, 10, 15, 0, 0);
    private static final AnalyticsWindow WINDOW = AnalyticsWindow.of(FROM, TO, null);
    private static final String PKG = "com.souldealers.crowdtracebackend.modules.";

    @Autowired NotificationAnalytics analytics;
    AnalyticsSeed seed;

    @BeforeEach
    void seed() {
        seed = new AnalyticsSeed(jdbc);
    }

    @Test
    void inAppCountsAndReadInRange() {
        long volta = seed.approved("VOLTA", FROM, FROM);
        long ashanti = seed.approved("ASHANTI", FROM, FROM);
        seed.notification(volta, FROM, FROM.plusHours(1));
        seed.notification(volta, FROM.plusDays(1), null);
        seed.notification(volta, FROM.minusSeconds(1), FROM.plusHours(1));
        seed.notification(ashanti, FROM.plusDays(1), FROM.plusDays(2));

        NotificationCounts all = analytics.counts(WINDOW);
        NotificationCounts inVolta = analytics.counts(AnalyticsWindow.of(FROM, TO, "VOLTA"));

        assertThat(all.inApp()).isEqualTo(3);
        assertThat(all.inAppRead()).isEqualTo(2);
        assertThat(inVolta.inApp()).isEqualTo(2);
        assertThat(inVolta.inAppRead()).isEqualTo(1);
    }

    @Test
    void statusEmailsCountedBySentAtInAllRegions() {
        seed.statusEmail(FROM.minusSeconds(1));
        seed.statusEmail(FROM);
        seed.statusEmail(TO.minusSeconds(1));
        seed.statusEmail(TO);

        assertThat(analytics.counts(WINDOW).statusEmailsSent()).isEqualTo(2);
        assertThat(analytics.counts(AnalyticsWindow.of(FROM, TO, "VOLTA")).statusEmailsSent()).isEqualTo(2);
    }

    @Test
    void failedAndStuckCountNotificationListenersOnly() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String event = "(" + PKG + "notification.CaseStatusChangedEvent)";
        seed.publication(PKG + "governance.internal.ReporterNotifier.on" + event, now.minusDays(400), null,
                "FAILED");
        seed.publication(PKG + "casefile.internal.duplicates.DuplicateDetectionListener.on" + event,
                now.minusHours(1), null, "FAILED");
        seed.publication(PKG + "community.internal.FollowerNotifier.on" + event, now.minusMinutes(20), null,
                "PUBLISHED");
        seed.publication(PKG + "community.internal.ReplyNotifier.on" + event, now.minusMinutes(5), null,
                "PUBLISHED");
        seed.publication(PKG + "casefile.internal.duplicates.DuplicateDetectionListener.on" + event,
                now.minusMinutes(20), null, "PUBLISHED");
        seed.publication(PKG + "notification.internal.ReporterStatusEmailer.on" + event, now.minusMinutes(30),
                now.minusMinutes(29), "COMPLETED");

        NotificationCounts counts = analytics.counts(AnalyticsWindow.of(FROM, TO, "VOLTA"));

        assertThat(counts.deliveriesFailed()).isEqualTo(1);
        assertThat(counts.deliveriesPending()).isEqualTo(1);
    }
}
