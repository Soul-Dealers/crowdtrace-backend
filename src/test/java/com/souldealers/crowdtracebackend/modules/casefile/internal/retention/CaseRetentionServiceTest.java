package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunResult;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditMetadata;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import com.souldealers.crowdtracebackend.shared.config.CorrelationIdFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(CaseRetentionServiceTest.Fixtures.class)
class CaseRetentionServiceTest extends CasePostgresTestSupport {
    static final LocalDateTime NOW = LocalDateTime.of(2030, 2, 1, 12, 30);

    @Autowired private CaseRetentionService service;
    @Autowired private CaseRecordRepository cases;
    @Autowired private RecordingFileStorage storage;
    @MockitoSpyBean private AuditRecorder auditRecorder;
    private RetentionFixtures seed;

    @TestConfiguration
    static class Fixtures {
        @Bean @Primary Clock retentionTestClock() { return Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC); }
        @Bean @Primary RecordingFileStorage recordingFileStorage() { return new RecordingFileStorage(); }
    }

    @BeforeEach
    void seed() {
        seed = new RetentionFixtures(jdbc, cases, NOW);
        // Each test owns the whole table: earlier tests' eligible cases are already cleaned.
        service.deleteExpiredSensitiveData();
        storage.reset();
    }

    @AfterEach
    void clearMdc() { MDC.clear(); }

    private long report(long caseId) {
        long id = seed.file(caseId, CaseFilePurpose.REPORT);
        storage.store(key(id));
        return id;
    }

    private String key(long fileId) { return (String) seed.fileRow(fileId).get("storage_key"); }

    @Test
    void runCleansEligibleCasesAndRemovesTheirReportObjects() {
        long resolved = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long rejected = seed.rejected(NOW.minusDays(30));
        long active = seed.missing();
        long r1 = report(resolved);
        long r2 = report(resolved);
        long r3 = report(rejected);
        long kept = report(active);
        long photo = seed.file(resolved, CaseFilePurpose.PHOTO);
        storage.store(key(photo));

        RetentionRunResult result = service.deleteExpiredSensitiveData();

        assertThat(result).extracting(RetentionRunResult::scanned, RetentionRunResult::cleaned,
                RetentionRunResult::failed, RetentionRunResult::objectsDeleted, RetentionRunResult::objectsFailed)
                .containsExactly(2, 2, 0, 3, 0);
        for (long report : List.of(r1, r2, r3)) {
            assertThat(storage.contains(key(report))).isFalse();
            assertThat(seed.fileRow(report)).containsEntry("deleted_at", Timestamp.valueOf(NOW))
                    .containsEntry("storage_deleted_at", Timestamp.valueOf(NOW));
        }
        assertThat(storage.contains(key(kept))).isTrue();
        assertThat(storage.contains(key(photo))).isTrue();
        assertThat(seed.fileRow(photo)).containsEntry("deleted_at", null);
    }

    @Test
    void oneCaseFailingDoesNotStopTheOthers() {
        long failing = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        long healthy = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        long failingReport = report(failing);
        long healthyReport = report(healthy);
        doThrow(new IllegalStateException("audit down")).when(spy()).record(any(AuditActor.class),
                eq(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED), eq(failing), any(AuditMetadata.class));

        RetentionRunResult result = service.deleteExpiredSensitiveData();

        assertThat(result).extracting(RetentionRunResult::scanned, RetentionRunResult::cleaned,
                RetentionRunResult::failed).containsExactly(2, 1, 1);
        assertThat(seed.caseRow(failing)).containsEntry("sensitive_data_deleted_at", null);
        assertThat(seed.fileRow(failingReport)).containsEntry("deleted_at", null);
        assertThat(storage.contains(key(failingReport))).isTrue();
        assertThat(seed.caseRow(healthy)).containsEntry("sensitive_data_deleted_at", Timestamp.valueOf(NOW));
        assertThat(storage.contains(key(healthyReport))).isFalse();
    }

    @Test
    void aStorageFailureIsRetriedNextRunWithoutNewAudit() {
        long id = seed.takenDown(NOW.minusYears(2));
        long report = report(id);
        storage.failNextDelete(key(report));

        RetentionRunResult first = service.deleteExpiredSensitiveData();

        assertThat(first).extracting(RetentionRunResult::cleaned, RetentionRunResult::objectsDeleted,
                RetentionRunResult::objectsFailed).containsExactly(1, 0, 1);
        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", Timestamp.valueOf(NOW));
        assertThat(seed.fileRow(report)).containsEntry("deleted_at", Timestamp.valueOf(NOW))
                .containsEntry("storage_deleted_at", null);
        assertThat(storage.contains(key(report))).isTrue();
        int audits = seed.retentionAudits();

        RetentionRunResult second = service.deleteExpiredSensitiveData();

        assertThat(second).extracting(RetentionRunResult::scanned, RetentionRunResult::cleaned,
                RetentionRunResult::objectsDeleted, RetentionRunResult::objectsFailed).containsExactly(0, 0, 1, 0);
        assertThat(storage.contains(key(report))).isFalse();
        assertThat(seed.fileRow(report)).containsEntry("storage_deleted_at", Timestamp.valueOf(NOW));
        assertThat(seed.retentionAudits()).isEqualTo(audits);
    }

    @Test
    void reportRowsDeletedEarlierAreSweptButNotAudited() {
        long active = seed.missing();
        long report = report(active);
        jdbc.update("UPDATE case_files SET deleted_at = ? WHERE id = ?", NOW.minusDays(1), report);

        RetentionRunResult result = service.deleteExpiredSensitiveData();

        assertThat(result).extracting(RetentionRunResult::scanned, RetentionRunResult::objectsDeleted)
                .containsExactly(0, 1);
        assertThat(storage.contains(key(report))).isFalse();
        assertThat(seed.fileRow(report)).containsEntry("storage_deleted_at", Timestamp.valueOf(NOW));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_events WHERE action = 'RETENTION.CASE_FILE_DELETED' "
                + "AND target_id = ?", Integer.class, report)).isZero();
    }

    @Test
    void aSecondRunDoesNothing() {
        long id = seed.resolved(CaseStatus.FOUND_DECEASED, NOW.minusYears(2));
        report(id);
        service.deleteExpiredSensitiveData();
        int audits = seed.retentionAudits();

        RetentionRunResult second = service.deleteExpiredSensitiveData();

        assertThat(second).extracting(RetentionRunResult::scanned, RetentionRunResult::cleaned,
                RetentionRunResult::failed, RetentionRunResult::objectsDeleted, RetentionRunResult::objectsFailed)
                .containsExactly(0, 0, 0, 0, 0);
        assertThat(seed.retentionAudits()).isEqualTo(audits);
    }

    @Test
    void auditRowsCarryTheRunIdAndTheThreadKeepsItsCorrelationId() {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long report = report(id);
        MDC.put(CorrelationIdFilter.CORRELATION_ID_MDC_KEY, "outer");

        RetentionRunResult result = service.deleteExpiredSensitiveData();

        assertThat(UUID.fromString(result.runId())).isNotNull();
        assertThat(jdbc.queryForList("""
                SELECT correlation_id FROM audit_events WHERE action LIKE 'RETENTION.%'
                  AND ((target_type = 'CASE' AND target_id = ?) OR (target_type = 'CASE_FILE' AND target_id = ?))""",
                String.class, id, report)).hasSize(2).containsOnly(result.runId());
        assertThat(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)).isEqualTo("outer");
    }

    private AuditRecorder spy() { return AopTestUtils.getUltimateTargetObject(auditRecorder); }
}
