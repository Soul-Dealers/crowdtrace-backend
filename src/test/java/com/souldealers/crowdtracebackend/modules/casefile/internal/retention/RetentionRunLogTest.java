package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RetentionRunLogTest extends CasePostgresTestSupport {
    static final LocalDateTime T0 = LocalDateTime.of(2030, 2, 1, 3, 30);

    @Autowired private RetentionRunLog runLog;
    @Autowired private MeterRegistry meters;

    @BeforeEach
    void empty() { jdbc.update("DELETE FROM retention_runs"); }

    private UUID record(RetentionMode mode, LocalDateTime finishedAt, RetentionRunOutcome outcome) {
        UUID runId = UUID.randomUUID();
        runLog.record(runId, mode, finishedAt.minusMinutes(1), finishedAt, new RetentionRunCounts(), outcome);
        return runId;
    }

    private double failedGauge() { return meters.get("retention.last_run.failed").gauge().value(); }
    private double successGauge() { return meters.get("retention.last_run.success_timestamp").gauge().value(); }

    @Test
    void recordsOneRowPerRun() {
        UUID runId = UUID.randomUUID();
        RetentionRunCounts counts = new RetentionRunCounts();
        counts.scanned(4);
        counts.caseCleaned();
        counts.caseCleaned();
        counts.caseFailed();
        counts.objectDeleted();
        counts.objectFailed();

        runLog.record(runId, RetentionMode.DELETE, T0, T0.plusSeconds(5), counts, RetentionRunOutcome.FAILED);

        assertThat(jdbc.queryForMap("SELECT * FROM retention_runs WHERE run_id = ?", runId))
                .containsEntry("mode", "DELETE").containsEntry("outcome", "FAILED")
                .containsEntry("started_at", Timestamp.valueOf(T0))
                .containsEntry("finished_at", Timestamp.valueOf(T0.plusSeconds(5)))
                .containsEntry("scanned", 4).containsEntry("cleaned", 2).containsEntry("skipped", 1)
                .containsEntry("failed", 1).containsEntry("objects_deleted", 1).containsEntry("objects_failed", 1);
    }

    @Test
    void noDeleteRunsReportsNotFailedAndNoSuccess() {
        assertThat(failedGauge()).isZero();
        assertThat(successGauge()).isZero();
    }

    @Test
    void latestFailedDeleteRaisesTheGauge() {
        record(RetentionMode.DELETE, T0, RetentionRunOutcome.SUCCEEDED);
        record(RetentionMode.DELETE, T0.plusDays(1), RetentionRunOutcome.FAILED);

        assertThat(failedGauge()).isEqualTo(1.0);
        assertThat(successGauge()).isEqualTo(T0.toEpochSecond(ZoneOffset.UTC));
    }

    @Test
    void laterSucceededDeleteClearsItAndSetsTheTimestamp() {
        record(RetentionMode.DELETE, T0, RetentionRunOutcome.FAILED);
        record(RetentionMode.DELETE, T0.plusDays(1), RetentionRunOutcome.SUCCEEDED);

        assertThat(failedGauge()).isZero();
        assertThat(successGauge()).isEqualTo(T0.plusDays(1).toEpochSecond(ZoneOffset.UTC));
    }

    @Test
    void dryRunRowsNeverMoveTheGauges() {
        record(RetentionMode.DELETE, T0, RetentionRunOutcome.FAILED);
        record(RetentionMode.DRY_RUN, T0.plusDays(1), RetentionRunOutcome.SUCCEEDED);

        assertThat(failedGauge()).isEqualTo(1.0);
        assertThat(successGauge()).isZero();
    }
}
