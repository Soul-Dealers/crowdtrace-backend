package com.souldealers.crowdtracebackend.modules.notification.internal;

import com.souldealers.crowdtracebackend.modules.identity.RequiresModerator;
import com.souldealers.crowdtracebackend.modules.notification.NotificationAnalytics;
import com.souldealers.crowdtracebackend.shared.analytics.AnalyticsWindow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
@Transactional(readOnly = true)
class NotificationAnalyticsImpl implements NotificationAnalytics {
    /**
     * Notification-module listeners ({@code ReporterNotifier}, {@code FollowerNotifier}, {@code ReplyNotifier},
     * {@code ReporterStatusEmailer}); other listeners such as duplicate detection are not deliveries.
     */
    static final String NOTIFICATION_LISTENER = "\\.[A-Za-z]+(Notifier|Emailer)\\.";

    /** Stuck matches {@link NotificationRetryJob}: incomplete and untouched for longer than stuck-after. */
    static final String DELIVERIES_SQL = """
            SELECT count(*) FILTER (WHERE status = 'FAILED') AS failed,
                   count(*) FILTER (WHERE status IS DISTINCT FROM 'FAILED'
                       AND COALESCE(last_resubmission_date, publication_date) < :stuckBefore) AS pending
            FROM event_publication
            WHERE completion_date IS NULL AND listener_id ~ :listener""";

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration stuckAfter;

    NotificationAnalyticsImpl(JdbcClient jdbc, Clock clock,
                              @Value("${notification.retry.stuck-after:PT15M}") Duration stuckAfter) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.stuckAfter = stuckAfter;
    }

    /** A statement and its named parameters; package-visible so the query-plan test can EXPLAIN it. */
    record Sql(String text, Map<String, Object> params) {
    }

    @Override
    @RequiresModerator
    public NotificationCounts counts(AnalyticsWindow window) {
        Sql inApp = inAppSql(window);
        long[] sent = jdbc.sql(inApp.text()).params(inApp.params()).query((rs, row) -> new long[] {
                rs.getLong("in_app"), rs.getLong("in_app_read"), rs.getLong("emails")}).single();
        long[] deliveries = jdbc.sql(DELIVERIES_SQL).param("listener", NOTIFICATION_LISTENER)
                .param("stuckBefore", Timestamp.from(clock.instant().minus(stuckAfter)))
                .query((rs, row) -> new long[] {rs.getLong("failed"), rs.getLong("pending")}).single();
        return new NotificationCounts(sent[0], sent[1], sent[2], deliveries[0], deliveries[1]);
    }

    /** In-app notifications created in the range and region, read ones among them, and status emails sent. */
    static Sql inAppSql(AnalyticsWindow window) {
        String region = window.region() == null ? ""
                : " AND case_id IN (SELECT id FROM cases WHERE region = :region)";
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("from", window.from());
        params.put("to", window.to());
        if (window.region() != null) {
            params.put("region", window.region());
        }
        return new Sql("""
                SELECT count(*) AS in_app, count(read_at) AS in_app_read,
                       (SELECT count(*) FROM reporter_status_emails
                        WHERE sent_at >= :from AND sent_at < :to) AS emails
                FROM notifications WHERE created_at >= :from AND created_at < :to%s""".formatted(region), params);
    }
}
