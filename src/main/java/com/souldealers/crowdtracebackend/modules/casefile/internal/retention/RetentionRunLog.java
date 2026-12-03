package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.SqlProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Records each retention run in {@code retention_runs} and reports the latest DELETE run as two gauges. The gauges
 * are sampled from the table every 30 s and after each run (CT-038), never on a scrape, so all instances agree, a
 * restart loses nothing, and a dead database cannot stall a scrape; they read NaN until the first sample and keep
 * their last value while the database is unreachable. DRY_RUN rows never move them:
 * a clean preview run cannot hide a failed deletion. A DRY_RUN row holds the would-clean count in {@code scanned}
 * and zeros elsewhere: nothing was skipped, because nothing was attempted.
 */
@Component
class RetentionRunLog {
    static final String FAILED_GAUGE = "retention.last_run.failed";
    static final String SUCCESS_GAUGE = "retention.last_run.success_timestamp";

    private final JdbcTemplate jdbc;
    private volatile double failed = Double.NaN;
    private volatile double success = Double.NaN;

    RetentionRunLog(JdbcTemplate jdbc, MeterRegistry meters) {
        this.jdbc = jdbc;
        Gauge.builder(FAILED_GAUGE, this, log -> log.failed)
                .description("1 if the latest retention DELETE run failed, else 0").register(meters);
        Gauge.builder(SUCCESS_GAUGE, this, log -> log.success)
                .description("Epoch seconds (UTC) of the latest successful retention DELETE run, 0 if none")
                .register(meters);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID runId, RetentionMode mode, LocalDateTime startedAt, LocalDateTime finishedAt,
                       RetentionRunCounts counts, RetentionRunOutcome outcome) {
        jdbc.update("""
                INSERT INTO retention_runs (run_id, mode, started_at, finished_at, scanned, cleaned, skipped, failed,
                    objects_deleted, objects_failed, outcome)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", runId, mode.name(), Timestamp.valueOf(startedAt),
                Timestamp.valueOf(finishedAt), counts.scanned(), counts.cleaned(),
                mode == RetentionMode.DRY_RUN ? 0 : counts.skipped(), counts.failed(),
                counts.objectsDeleted(), counts.objectsFailed(), outcome.name());
    }

    @Scheduled(fixedDelayString = "${crowdtrace.monitoring.sample-interval:PT30S}")
    void refresh() {
        try {
            double latestFailed = lastDeleteFailed();
            success = lastDeleteSuccess();
            failed = latestFailed;
        } catch (DataAccessException e) {
            // Keep the last values; the database alert reports the outage.
        }
    }

    /** Sampling queries give up after this long, so a stalled database cannot hold the scheduler. */
    static final int QUERY_TIMEOUT_SECONDS = 5;

    private <T> List<T> sample(String sql, Class<T> type) {
        return jdbc.query(new TimedQuery(sql), (rs, row) -> rs.getObject(1, type));
    }

    private record TimedQuery(String sql) implements PreparedStatementCreator, SqlProvider {
        @Override
        public PreparedStatement createPreparedStatement(Connection connection) throws SQLException {
            PreparedStatement statement = connection.prepareStatement(sql);
            statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            return statement;
        }

        @Override
        public String getSql() {
            return sql;
        }
    }

    private double lastDeleteFailed() {
        List<String> latest = sample("""
                SELECT outcome FROM retention_runs WHERE mode = 'DELETE'
                ORDER BY finished_at DESC, seq DESC LIMIT 1""", String.class);
        return !latest.isEmpty() && latest.getFirst().equals(RetentionRunOutcome.FAILED.name()) ? 1 : 0;
    }

    private double lastDeleteSuccess() {
        Timestamp at = sample("""
                SELECT MAX(finished_at) FROM retention_runs WHERE mode = 'DELETE' AND outcome = 'SUCCEEDED'""",
                Timestamp.class).getFirst();
        return at == null ? 0 : at.toLocalDateTime().toEpochSecond(ZoneOffset.UTC);
    }
}
