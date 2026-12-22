package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseFileRepository;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditAction;
import com.souldealers.crowdtracebackend.shared.audit.AuditActor;
import com.souldealers.crowdtracebackend.shared.audit.AuditMetadata;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(CaseRetentionServiceTest.Fixtures.class)
class CaseRetentionServiceTest extends CasePostgresTestSupport {
    static final LocalDateTime NOW = LocalDateTime.of(2030, 2, 1, 12, 30);

    @Autowired private CaseRetentionService service;
    @Autowired private CaseRecordRepository cases;
    @Autowired private RecordingFileStorage storage;
    @MockitoSpyBean private AuditRecorder auditRecorder;
    @MockitoSpyBean private CaseFileRepository files;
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
        run();
        storage.reset();
    }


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

        RetentionRunCounts result = run();

        assertThat(result).extracting(RetentionRunCounts::scanned, RetentionRunCounts::cleaned,
                RetentionRunCounts::failed, RetentionRunCounts::objectsDeleted, RetentionRunCounts::objectsFailed)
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

        RetentionRunCounts result = run();

        assertThat(result).extracting(RetentionRunCounts::scanned, RetentionRunCounts::cleaned,
                RetentionRunCounts::failed).containsExactly(2, 1, 1);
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

        RetentionRunCounts first = run();

        assertThat(first).extracting(RetentionRunCounts::cleaned, RetentionRunCounts::objectsDeleted,
                RetentionRunCounts::objectsFailed).containsExactly(1, 0, 1);
        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", Timestamp.valueOf(NOW));
        assertThat(seed.fileRow(report)).containsEntry("deleted_at", Timestamp.valueOf(NOW))
                .containsEntry("storage_deleted_at", null);
        assertThat(storage.contains(key(report))).isTrue();
        int audits = seed.retentionAudits();

        RetentionRunCounts second = run();

        assertThat(second).extracting(RetentionRunCounts::scanned, RetentionRunCounts::cleaned,
                RetentionRunCounts::objectsDeleted, RetentionRunCounts::objectsFailed).containsExactly(0, 0, 1, 0);
        assertThat(storage.contains(key(report))).isFalse();
        assertThat(seed.fileRow(report)).containsEntry("storage_deleted_at", Timestamp.valueOf(NOW));
        assertThat(seed.retentionAudits()).isEqualTo(audits);
    }

    @Test
    void reportRowsDeletedEarlierAreSweptButNotAudited() {
        long active = seed.missing();
        long report = report(active);
        jdbc.update("UPDATE case_files SET deleted_at = ? WHERE id = ?", NOW.minusDays(1), report);

        RetentionRunCounts result = run();

        assertThat(result).extracting(RetentionRunCounts::scanned, RetentionRunCounts::objectsDeleted)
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
        run();
        int audits = seed.retentionAudits();

        RetentionRunCounts second = run();

        assertThat(second).extracting(RetentionRunCounts::scanned, RetentionRunCounts::cleaned,
                RetentionRunCounts::failed, RetentionRunCounts::objectsDeleted, RetentionRunCounts::objectsFailed)
                .containsExactly(0, 0, 0, 0, 0);
        assertThat(seed.retentionAudits()).isEqualTo(audits);
    }

    @Test
    void reopenedBetweenSelectionAndLockIsSkippedNotFailed() {
        long first = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long reopened = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        // While the first case is being cleaned, the second (already selected) is reopened to MISSING.
        doAnswer(invocation -> {
            jdbc.update("UPDATE cases SET case_status = 'MISSING', resolved_at = NULL, version = version + 1 "
                    + "WHERE id = ?", reopened);
            return invocation.callRealMethod();
        }).when(spy()).record(any(AuditActor.class), eq(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED),
                eq(first), any(AuditMetadata.class));

        RetentionRunCounts result = run();

        assertThat(result).extracting(RetentionRunCounts::scanned, RetentionRunCounts::cleaned,
                RetentionRunCounts::failed, RetentionRunCounts::skipped).containsExactly(2, 1, 0, 1);
        assertThat(seed.caseRow(reopened)).containsEntry("sensitive_data_deleted_at", null);
    }

    @Test
    void runRemovesSightingPhotoObjectsToo() {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        long sighting = seed.file(id, CaseFilePurpose.SIGHTING_PHOTO);
        storage.store(key(sighting));

        RetentionRunCounts result = run();

        assertThat(result.objectsDeleted()).isEqualTo(1);
        assertThat(storage.contains(key(sighting))).isFalse();
        assertThat(seed.fileRow(sighting).get("storage_deleted_at")).isNotNull();
    }

    @Test
    void countsSoFarSurviveAnEscapedException() {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        doThrow(new IllegalStateException("database down")).when(files)
                .findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose.REPORT);
        RetentionRunCounts counts = new RetentionRunCounts();

        assertThatThrownBy(() -> service.deleteExpiredSensitiveData(counts))
                .isInstanceOf(IllegalStateException.class);
        assertThat(counts.cleaned()).isEqualTo(1);
        assertThat(seed.caseRow(id).get("sensitive_data_deleted_at")).isNotNull();
    }

    private RetentionRunCounts run() {
        RetentionRunCounts counts = new RetentionRunCounts();
        service.deleteExpiredSensitiveData(counts);
        return counts;
    }

    private AuditRecorder spy() { return AopTestUtils.getUltimateTargetObject(auditRecorder); }
}
