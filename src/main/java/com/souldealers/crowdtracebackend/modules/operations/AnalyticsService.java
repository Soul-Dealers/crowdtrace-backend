package com.souldealers.crowdtracebackend.modules.operations;

import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.CaseCounts;
import com.souldealers.crowdtracebackend.modules.casefile.CaseAnalytics.RetentionCounts;
import com.souldealers.crowdtracebackend.modules.casefile.GhanaRegion;
import com.souldealers.crowdtracebackend.modules.community.CommunityAnalytics;
import com.souldealers.crowdtracebackend.modules.community.CommunityAnalytics.CommunityCounts;
import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics;
import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics.ReportCounts;
import com.souldealers.crowdtracebackend.modules.governance.GovernanceAnalytics.ReviewCounts;
import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.modules.notification.NotificationAnalytics;
import com.souldealers.crowdtracebackend.modules.notification.NotificationAnalytics.NotificationCounts;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.Cases;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.Community;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.LastRun;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.Notifications;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.Now;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.Retention;
import com.souldealers.crowdtracebackend.modules.operations.AnalyticsOverviewResponse.SeriesPoint;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/** Assembles the analytics overview from each module's aggregate queries; a fixed number of statements. */
@Service
public class AnalyticsService {
    static final Duration DEFAULT_RANGE = Duration.ofDays(30);

    private final CaseAnalytics cases;
    private final GovernanceAnalytics governance;
    private final CommunityAnalytics community;
    private final NotificationAnalytics notifications;
    private final Clock clock;

    AnalyticsService(CaseAnalytics cases, GovernanceAnalytics governance, CommunityAnalytics community,
                     NotificationAnalytics notifications, Clock clock) {
        this.cases = cases;
        this.governance = governance;
        this.community = community;
        this.notifications = notifications;
        this.clock = clock;
    }

    /**
     * @param from inclusive, UTC; null means 30 days before {@code to}
     * @param to   exclusive, UTC; null means now
     * @throws com.souldealers.crowdtracebackend.shared.ValidationException when {@code from} is not before
     *         {@code to} or the range is longer than 732 days
     */
    @RequiresModerator
    @Transactional(readOnly = true)
    public AnalyticsOverviewResponse overview(LocalDateTime from, LocalDateTime to, GhanaRegion region) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime end = to == null ? now : to;
        LocalDateTime start = from == null ? end.minus(DEFAULT_RANGE) : from;
        AnalyticsWindow window = AnalyticsWindow.of(start, end, region == null ? null : region.name());

        CaseCounts caseCounts = cases.cases(window);
        RetentionCounts retentionCounts = cases.retention(window);
        ReviewCounts reviews = governance.reviews(window);
        ReportCounts reports = governance.reports(window);
        CommunityCounts communityCounts = community.counts(window);
        NotificationCounts notificationCounts = notifications.counts(window);

        long approved = caseCounts.approved().total();
        long rejected = reviews.rejected().total();
        long comments = communityCounts.comments().total();
        long filed = reports.filed().total();
        var snapshot = caseCounts.now();
        Cases caseSection = new Cases(caseCounts.submitted().total(), approved, rejected,
                approved + rejected == 0 ? null : (double) approved / (approved + rejected),
                reviews.medianReviewSeconds(), reviews.p90ReviewSeconds(), reviews.resolved().total(),
                reviews.takenDown().total(), new Now(snapshot.pendingReview(), snapshot.live(),
                snapshot.resolved(), snapshot.closed(), snapshot.takenDown(), snapshot.rejected()));
        Community communitySection = new Community(comments, filed, comments == 0 ? null : filed * 100.0 / comments,
                communityCounts.removed().total(), reports.resolved(), reports.medianResponseSeconds(),
                reports.openNow(), communityCounts.follows().total(), communityCounts.followsNow());
        Notifications notificationSection = new Notifications(notificationCounts.inApp(),
                notificationCounts.inAppRead(), notificationCounts.statusEmailsSent(),
                notificationCounts.deliveriesFailed(), notificationCounts.deliveriesPending());
        Retention retention = new Retention(retentionCounts.runs(), retentionCounts.succeeded(),
                retentionCounts.failed(), retentionCounts.casesCleaned(), retentionCounts.casesFailed(),
                retentionCounts.objectsDeleted(), retentionCounts.objectsFailed(),
                retentionCounts.lastRun() == null ? null
                        : new LastRun(retentionCounts.lastRun().finishedAt(), retentionCounts.lastRun().outcome()));
        List<SeriesPoint> series = window.bucketKeys().stream().map(key -> new SeriesPoint(
                key.isBefore(start) ? start : key, caseCounts.submitted().at(key), caseCounts.approved().at(key),
                reviews.rejected().at(key), reviews.resolved().at(key), reviews.takenDown().at(key),
                communityCounts.comments().at(key), reports.filed().at(key), communityCounts.removed().at(key),
                communityCounts.follows().at(key))).toList();
        return new AnalyticsOverviewResponse(start, end, region, window.bucket(), now, caseSection,
                communitySection, notificationSection, retention, series);
    }
}
