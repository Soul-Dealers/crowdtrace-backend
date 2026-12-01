package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Records each retention run in {@code retention_runs} and reports the latest DELETE run as two gauges. The gauges
 * read the table on every scrape, so all instances agree and a restart loses nothing. DRY_RUN rows never move them:
 * a clean preview run cannot hide a failed deletion. A DRY_RUN row holds the would-clean count in {@code scanned}
 * and zeros elsewhere: nothing was skipped, because nothing was attempted.
 */
@Component
class RetentionRunLog {
    static final String FAILED_GAUGE = "retention.last_run.failed";
    static final String SUCCESS_GAUGE = "retention.last_run.success_timestamp";

    private final JdbcTemplate jdbc;

    RetentionRunLog(JdbcTemplate jdbc, MeterRegistry meters) {
        this.jdbc = jdbc;
        Gauge.builder(FAILED_GAUGE, this, RetentionRunLog::lastDeleteFailed)
                .description("1 if the latest retention DELETE run failed, else 0").register(meters);
        Gauge.builder(SUCCESS_GAUGE, this, RetentionRunLog::lastDeleteSuccess)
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

    private double lastDeleteFailed() {
        List<String> latest = jdbc.queryForList("""
                SELECT outcome FROM retention_runs WHERE mode = 'DELETE'
                ORDER BY finished_at DESC, seq DESC LIMIT 1""", String.class);
        return !latest.isEmpty() && latest.getFirst().equals(RetentionRunOutcome.FAILED.name()) ? 1 : 0;
    }

    private double lastDeleteSuccess() {
        Timestamp at = jdbc.queryForObject("""
                SELECT MAX(finished_at) FROM retention_runs WHERE mode = 'DELETE' AND outcome = 'SUCCEEDED'""",
                Timestamp.class);
        return at == null ? 0 : at.toLocalDateTime().toEpochSecond(ZoneOffset.UTC);
    }
}
