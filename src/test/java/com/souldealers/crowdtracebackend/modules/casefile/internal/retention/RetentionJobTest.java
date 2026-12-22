package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionMode;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditMetadata;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(CaseRetentionServiceTest.Fixtures.class)
@ExtendWith(OutputCaptureExtension.class)
class RetentionJobTest extends CasePostgresTestSupport {
    static final LocalDateTime NOW = CaseRetentionServiceTest.NOW;
    private static final String MDC_KEY = CorrelationIdFilter.CORRELATION_ID_MDC_KEY;

    @Autowired private RetentionJob job;
    @Autowired private CaseRetentionService service;
    @Autowired private CaseRecordRepository cases;
    @Autowired private RecordingFileStorage storage;
    @Autowired private MeterRegistry meters;
    @Autowired private DataSource dataSource;
    @MockitoSpyBean private AuditRecorder auditRecorder;
    @MockitoSpyBean private CaseFileRepository files;
    private RetentionFixtures seed;
    private long earlierRuns;

    @BeforeEach
    void seed() {
        seed = new RetentionFixtures(jdbc, cases, NOW);
        service.deleteExpiredSensitiveData(new RetentionRunCounts());
        storage.reset();
        // retention_runs is append-only: each test reads only the rows written after this point.
        earlierRuns = jdbc.queryForObject("SELECT count(*) FROM retention_runs", Long.class);
    }

    @AfterEach
    void reset() {
        ReflectionTestUtils.setField(job, "mode", RetentionMode.DRY_RUN);
        MDC.clear();
    }

    private void runIn(RetentionMode mode) {
        ReflectionTestUtils.setField(job, "mode", mode);
        job.run();
    }

    private List<Map<String, Object>> runs() {
        return jdbc.queryForList("SELECT * FROM retention_runs ORDER BY seq OFFSET ?", earlierRuns);
    }

    private double cases(String outcome) { return meters.counter("retention.cases", "outcome", outcome).count(); }

    private long dueCaseWithReport() {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long report = seed.file(id, CaseFilePurpose.REPORT);
        storage.store(key(report));
        return id;
    }

    private String key(long fileId) { return (String) seed.fileRow(fileId).get("storage_key"); }

    private AuditRecorder spy() { return AopTestUtils.getUltimateTargetObject(auditRecorder); }

    @Test
    void offDoesNothing() {
        long id = dueCaseWithReport();

        runIn(RetentionMode.OFF);

        assertThat(runs()).isEmpty();
        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", null);
    }

    @Test
    void dryRunDeletesNothingAndRecordsADryRunRow() {
        long id = dueCaseWithReport();
        seed.details(id);
        double wouldClean = cases("would_clean");

        runIn(RetentionMode.DRY_RUN);

        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", null);
        assertThat(seed.hasDetails(id)).isTrue();
        assertThat(runs()).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("mode", "DRY_RUN").containsEntry("outcome", "SUCCEEDED")
                .containsEntry("scanned", 1).containsEntry("cleaned", 0).containsEntry("skipped", 0)
                .containsEntry("failed", 0));
        assertThat(cases("would_clean")).isEqualTo(wouldClean + 1);
    }

    @Test
    void deleteCleansAndRecordsASucceededRowUnderItsRunId() {
        long id = dueCaseWithReport();
        double cleaned = cases("cleaned");
        double scanned = cases("scanned");

        runIn(RetentionMode.DELETE);

        assertThat(seed.caseRow(id).get("sensitive_data_deleted_at")).isNotNull();
        Map<String, Object> row = runs().getFirst();
        assertThat(row).containsEntry("mode", "DELETE").containsEntry("outcome", "SUCCEEDED")
                .containsEntry("cleaned", 1).containsEntry("objects_deleted", 1);
        assertThat(cases("cleaned")).isEqualTo(cleaned + 1);
        assertThat(cases("scanned")).isEqualTo(scanned + 1);
        assertThat(jdbc.queryForList("""
                SELECT correlation_id FROM audit_events WHERE action LIKE 'RETENTION.%'
                  AND target_type = 'CASE' AND target_id = ?""", String.class, id))
                .containsExactly(row.get("run_id").toString());
        assertThat(meters.get(RetentionRunLog.FAILED_GAUGE).gauge().value()).isZero();
    }

    @Test
    void aFailedCaseFailsTheRunAndLogsError(CapturedOutput output) {
        long id = dueCaseWithReport();
        doThrow(new IllegalStateException("audit down")).when(spy()).record(any(AuditActor.class),
                eq(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED), eq(id), any(AuditMetadata.class));

        runIn(RetentionMode.DELETE);

        Map<String, Object> row = runs().getFirst();
        assertThat(row).containsEntry("outcome", "FAILED").containsEntry("failed", 1);
        assertThat(output.getOut()).contains("Retention run failed: run=" + row.get("run_id"));
        assertThat(meters.get(RetentionRunLog.FAILED_GAUGE).gauge().value()).isEqualTo(1.0);
    }

    @Test
    void aFailedObjectRemovalFailsTheRun(CapturedOutput output) {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long report = seed.file(id, CaseFilePurpose.REPORT);
        storage.store(key(report));
        storage.failNextDelete(key(report));

        runIn(RetentionMode.DELETE);

        assertThat(runs().getFirst()).containsEntry("outcome", "FAILED").containsEntry("objects_failed", 1);
        assertThat(output.getOut()).contains("Retention run failed");
    }

    @Test
    void anEscapedExceptionLogsRunIdAndCountsSoFar(CapturedOutput output) {
        dueCaseWithReport();
        doThrow(new IllegalStateException("database down")).when(files)
                .findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose.REPORT);

        runIn(RetentionMode.DELETE);

        Map<String, Object> row = runs().getFirst();
        assertThat(row).containsEntry("outcome", "FAILED").containsEntry("cleaned", 1);
        assertThat(output.getOut()).contains("Retention run failed: run=" + row.get("run_id"), "cleaned=1");
    }

    @Test
    void aHeldLockSkipsTheRun() throws Exception {
        long id = dueCaseWithReport();
        try (Connection other = dataSource.getConnection()) {
            try (PreparedStatement lock = other.prepareStatement("SELECT pg_advisory_lock(?)")) {
                lock.setLong(1, RetentionJob.LOCK_KEY);
                lock.execute();
            }

            runIn(RetentionMode.DELETE);

            try (PreparedStatement unlock = other.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                unlock.setLong(1, RetentionJob.LOCK_KEY);
                unlock.execute();
            }
        }
        assertThat(runs()).isEmpty();
        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", null);
    }

    @Test
    void restoresThePreviousCorrelationId() {
        MDC.put(MDC_KEY, "outer");

        runIn(RetentionMode.DRY_RUN);

        assertThat(MDC.get(MDC_KEY)).isEqualTo("outer");
    }

    @Test
    void clearsTheCorrelationIdWhenThereWasNone() {
        runIn(RetentionMode.DRY_RUN);

        assertThat(MDC.get(MDC_KEY)).isNull();
    }

    @Test
    void logsCarryNoSensitiveValues(CapturedOutput output) {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        seed.details(id);
        long report = seed.file(id, CaseFilePurpose.REPORT);
        String storageKey = key(report);
        storage.store(storageKey);
        storage.failNextDelete(storageKey);

        runIn(RetentionMode.DRY_RUN);
        runIn(RetentionMode.DELETE);

        assertThat(output.getOut()).contains("Retention run").doesNotContain("Sister", "Asthma", storageKey);
    }

    @Test
    void modeGaugeMarksOnlyTheConfiguredMode() {
        ReflectionTestUtils.setField(job, "mode", RetentionMode.DELETE);

        assertThat(meters.get(RetentionJob.MODE_GAUGE).tag("mode", "DELETE").gauge().value()).isEqualTo(1.0);
        assertThat(meters.get(RetentionJob.MODE_GAUGE).tag("mode", "DRY_RUN").gauge().value()).isZero();
        assertThat(meters.get(RetentionJob.MODE_GAUGE).tag("mode", "OFF").gauge().value()).isZero();
    }
}
