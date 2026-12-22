package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionDueCase;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionPreview;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionReason;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Runs retention cleanup on a schedule (CT-033). The job owns the run: its id is the correlation id of every log
 * line and audit row the run writes, and one {@code retention_runs} row records how it went. One run at a time
 * across all instances, under a Postgres advisory lock held on its own connection.
 * <p>
 * DRY_RUN reports what is due and deletes nothing; DELETE cleans it through CT-032. Any failed case or object, or
 * an exception escaping the run (including not getting the lock's connection), fails the run: ERROR log with the
 * run id and counts so far, and a FAILED row. Failed items are retried by the next run. Logs carry ids and counts
 * only.
 */
@Component
@Slf4j
class RetentionJob {
    /** Advisory lock key: the ASCII of "retent". */
    static final long LOCK_KEY = 0x726574656E74L;
    static final String MODE_GAUGE = "crowdtrace.retention.mode";
    private static final String MDC_KEY = CorrelationIdFilter.CORRELATION_ID_MDC_KEY;

    private final CaseRetentionService service;
    private final RetentionRunLog runLog;
    private final DataSource dataSource;
    private final Clock clock;
    private final MeterRegistry meters;
    private RetentionMode mode;

    RetentionJob(CaseRetentionService service, RetentionRunLog runLog, DataSource dataSource, Clock clock,
                 MeterRegistry meters, @Value("${crowdtrace.retention.mode:DRY_RUN}") RetentionMode mode) {
        this.service = service;
        this.runLog = runLog;
        this.dataSource = dataSource;
        this.clock = clock;
        this.meters = meters;
        this.mode = mode;
        for (RetentionMode each : RetentionMode.values()) {
            Gauge.builder(MODE_GAUGE, this, job -> job.mode == each ? 1 : 0)
                    .tag("mode", each.name()).description("1 for the configured retention mode").register(meters);
        }
    }

    @Scheduled(cron = "${crowdtrace.retention.cron:0 30 3 * * *}")
    void run() {
        if (mode == RetentionMode.OFF) return;
        RetentionMode runMode = mode;
        UUID runId = UUID.randomUUID();
        String previous = MDC.get(MDC_KEY);
        MDC.put(MDC_KEY, runId.toString());
        LocalDateTime startedAt = LocalDateTime.now(clock);
        RetentionRunCounts counts = new RetentionRunCounts();
        try (Connection lock = dataSource.getConnection()) {
            if (!advisory(lock, "SELECT pg_try_advisory_lock(?)")) {
                log.debug("Retention run skipped, another instance holds it");
                return;
            }
            try {
                execute(runId, runMode, startedAt, counts);
            } finally {
                unlock(lock);
            }
        } catch (SQLException | RuntimeException e) {
            log.error("Retention run failed: run={} {} cause={}", runId, counts, e.getClass().getSimpleName());
            record(runId, runMode, startedAt, counts, RetentionRunOutcome.FAILED);
        } finally {
            if (previous == null) {
                MDC.remove(MDC_KEY);
            } else {
                MDC.put(MDC_KEY, previous);
            }
        }
    }

    private void execute(UUID runId, RetentionMode runMode, LocalDateTime startedAt, RetentionRunCounts counts) {
        if (runMode == RetentionMode.DRY_RUN) {
            RetentionPreview preview = service.preview();
            counts.scanned(preview.cases().size());
            meters.counter("retention.cases", "outcome", "would_clean").increment(preview.cases().size());
            Map<RetentionReason, Long> byReason = preview.cases().stream()
                    .collect(Collectors.groupingBy(RetentionDueCase::reason, Collectors.counting()));
            log.info("Retention dry run: run={} due={} byReason={} pendingObjectRemovals={}", runId,
                    preview.cases().size(), byReason, preview.pendingObjectRemovals());
            record(runId, runMode, startedAt, counts, RetentionRunOutcome.SUCCEEDED);
            return;
        }
        try {
            service.deleteExpiredSensitiveData(counts);
        } finally {
            count(counts);
        }
        if (counts.failed() > 0 || counts.objectsFailed() > 0) {
            log.error("Retention run failed: run={} {}", runId, counts);
            record(runId, runMode, startedAt, counts, RetentionRunOutcome.FAILED);
        } else {
            log.info("Retention run completed: run={} {}", runId, counts);
            record(runId, runMode, startedAt, counts, RetentionRunOutcome.SUCCEEDED);
        }
    }

    private void count(RetentionRunCounts counts) {
        Map<String, Function<RetentionRunCounts, Integer>> cases = Map.of("scanned", RetentionRunCounts::scanned,
                "cleaned", RetentionRunCounts::cleaned, "skipped", RetentionRunCounts::skipped,
                "failed", RetentionRunCounts::failed);
        cases.forEach((outcome, value) -> meters.counter("retention.cases", "outcome", outcome)
                .increment(value.apply(counts)));
        meters.counter("retention.objects", "outcome", "deleted").increment(counts.objectsDeleted());
        meters.counter("retention.objects", "outcome", "failed").increment(counts.objectsFailed());
    }

    /** A failed insert must not hide the run's own outcome, which is already logged. */
    private void record(UUID runId, RetentionMode runMode, LocalDateTime startedAt, RetentionRunCounts counts,
                        RetentionRunOutcome outcome) {
        try {
            runLog.record(runId, runMode, startedAt, LocalDateTime.now(clock), counts, outcome);
            runLog.refresh(); // alerts see this run now, not at the next sample
        } catch (RuntimeException e) {
            log.error("Retention run could not be recorded: run={} cause={}", runId, e.getClass().getSimpleName());
        }
    }

    /**
     * The lock belongs to the database session, and closing a pooled connection keeps the session alive. If the
     * release cannot be confirmed, the connection is evicted so the pool ends the session and the lock with it;
     * otherwise every later run would skip. Not a run failure: the run itself finished and is already recorded.
     */
    private void unlock(Connection lock) {
        try {
            advisory(lock, "SELECT pg_advisory_unlock(?)");
        } catch (SQLException e) {
            log.warn("Retention lock release failed, evicting its connection: {}", e.getClass().getSimpleName());
            evict(lock);
        }
    }

    private void evict(Connection lock) {
        try {
            if (dataSource.isWrapperFor(HikariDataSource.class)) {
                dataSource.unwrap(HikariDataSource.class).evictConnection(lock);
            } else {
                lock.abort(Runnable::run);
            }
        } catch (SQLException e) {
            log.error("Retention lock connection could not be evicted: {}", e.getClass().getSimpleName());
        }
    }

    private static boolean advisory(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, LOCK_KEY);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }
}
