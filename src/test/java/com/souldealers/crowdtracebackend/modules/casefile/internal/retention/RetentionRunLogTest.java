package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RetentionRunLogTest extends CasePostgresTestSupport {
    static final LocalDateTime T0 = LocalDateTime.of(2030, 2, 1, 3, 30);

    @Autowired private RetentionRunLog runLog;
    @Autowired private MeterRegistry meters;

    /** retention_runs is append-only, so each record lands later than every row an earlier test wrote. */
    private static LocalDateTime clock = T0;

    private static LocalDateTime later() {
        clock = clock.plusDays(1);
        return clock;
    }

    private UUID record(RetentionMode mode, LocalDateTime finishedAt, RetentionRunOutcome outcome) {
        UUID runId = UUID.randomUUID();
        runLog.record(runId, mode, finishedAt.minusMinutes(1), finishedAt, new RetentionRunCounts(), outcome);
        return runId;
    }

    // The gauges are sampled (CT-038): refresh as the scheduler would before reading.
    private double failedGauge() { runLog.refresh(); return meters.get("retention.last_run.failed").gauge().value(); }
    private double successGauge() {
        runLog.refresh();
        return meters.get("retention.last_run.success_timestamp").gauge().value();
    }

    @Test
    @Order(1)
    void noDeleteRunsReportsNotFailedAndNoSuccess() {
        assertThat(failedGauge()).isZero();
        assertThat(successGauge()).isZero();
    }

    @Test
    void rowsCannotBeUpdatedDeletedOrTruncated() {
        UUID runId = record(RetentionMode.DELETE, later(), RetentionRunOutcome.FAILED);

        for (String sql : List.of("UPDATE retention_runs SET outcome = 'SUCCEEDED' WHERE run_id = '" + runId + "'",
                "DELETE FROM retention_runs WHERE run_id = '" + runId + "'", "TRUNCATE retention_runs")) {
            assertThatThrownBy(() -> jdbc.execute(sql)).as(sql).isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("retention_runs is append-only");
        }
        assertThat(jdbc.queryForObject("SELECT outcome FROM retention_runs WHERE run_id = ?", String.class, runId))
                .isEqualTo("FAILED");
    }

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

        LocalDateTime finished = later();
        runLog.record(runId, RetentionMode.DELETE, finished.minusSeconds(5), finished, counts, RetentionRunOutcome.FAILED);

        assertThat(jdbc.queryForMap("SELECT * FROM retention_runs WHERE run_id = ?", runId))
                .containsEntry("mode", "DELETE").containsEntry("outcome", "FAILED")
                .containsEntry("started_at", Timestamp.valueOf(finished.minusSeconds(5)))
                .containsEntry("finished_at", Timestamp.valueOf(finished))
                .containsEntry("scanned", 4).containsEntry("cleaned", 2).containsEntry("skipped", 1)
                .containsEntry("failed", 1).containsEntry("objects_deleted", 1).containsEntry("objects_failed", 1);
    }

    @Test
    void latestFailedDeleteRaisesTheGauge() {
        LocalDateTime succeeded = later();
        record(RetentionMode.DELETE, succeeded, RetentionRunOutcome.SUCCEEDED);
        record(RetentionMode.DELETE, later(), RetentionRunOutcome.FAILED);

        assertThat(failedGauge()).isEqualTo(1.0);
        assertThat(successGauge()).isEqualTo(succeeded.toEpochSecond(ZoneOffset.UTC));
    }

    @Test
    void laterSucceededDeleteClearsItAndSetsTheTimestamp() {
        record(RetentionMode.DELETE, later(), RetentionRunOutcome.FAILED);
        LocalDateTime succeeded = later();
        record(RetentionMode.DELETE, succeeded, RetentionRunOutcome.SUCCEEDED);

        assertThat(failedGauge()).isZero();
        assertThat(successGauge()).isEqualTo(succeeded.toEpochSecond(ZoneOffset.UTC));
    }

    @Test
    void dryRunRowsNeverMoveTheGauges() {
        record(RetentionMode.DELETE, later(), RetentionRunOutcome.FAILED);
        double success = successGauge();
        record(RetentionMode.DRY_RUN, later(), RetentionRunOutcome.SUCCEEDED);

        assertThat(failedGauge()).isEqualTo(1.0);
        assertThat(successGauge()).isEqualTo(success);
    }

    @Test
    void runsFinishingAtTheSameInstantAreOrderedByInsertion() {
        LocalDateTime same = later();
        record(RetentionMode.DELETE, same, RetentionRunOutcome.SUCCEEDED);
        record(RetentionMode.DELETE, same, RetentionRunOutcome.FAILED);

        assertThat(failedGauge()).isEqualTo(1.0);
    }
}
