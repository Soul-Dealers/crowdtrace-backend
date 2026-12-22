package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseRetentionService;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionDueCase;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionPreview;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionReason;
import com.souldealers.crowdtracebackend.modules.casefile.RetentionRunCounts;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CaseRecordRepository;
import com.souldealers.crowdtracebackend.shared.audit.AuditRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import(CaseRetentionServiceTest.Fixtures.class)
class RetentionPreviewTest extends CasePostgresTestSupport {
    static final LocalDateTime NOW = CaseRetentionServiceTest.NOW;

    @Autowired private CaseRetentionService service;
    @Autowired private CaseRecordRepository cases;
    @Autowired private RecordingFileStorage storage;
    @MockitoSpyBean private AuditRecorder auditRecorder;
    private RetentionFixtures seed;

    @BeforeEach
    void seed() {
        seed = new RetentionFixtures(jdbc, cases, NOW);
        // Each test owns the whole table: earlier tests' due cases are cleaned here.
        service.deleteExpiredSensitiveData(new RetentionRunCounts());
        storage.reset();
    }

    private long report(long caseId) {
        long id = seed.file(caseId, CaseFilePurpose.REPORT);
        storage.store((String) seed.fileRow(id).get("storage_key"));
        return id;
    }

    @Test
    void previewListsEachDueCaseWithReasonDueSinceDetailsAndReportCount() {
        long resolved = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        seed.details(resolved);
        report(resolved);
        report(resolved);
        long takenDown = seed.takenDown(NOW.minusMonths(13));
        long rejected = seed.rejected(NOW.minusDays(30));
        seed.missing();
        seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusMonths(6));
        seed.rejected(NOW.minusDays(3));

        List<RetentionDueCase> due = service.preview().cases();

        assertThat(due).containsExactly(
                new RetentionDueCase(resolved, RetentionReason.RESOLVED, NOW.minusYears(2), true, 2),
                new RetentionDueCase(takenDown, RetentionReason.TAKEN_DOWN, NOW.minusMonths(13), false, 0),
                new RetentionDueCase(rejected, RetentionReason.REJECTED, NOW.minusDays(30), false, 0));
    }

    @Test
    void restoredTakenDownCaseIsNotDue() {
        long restored = seed.takenDown(NOW.minusMonths(13));
        // A real restore only flips review_status; the takedown fields stay.
        jdbc.update("UPDATE cases SET review_status = 'APPROVED', version = version + 1 WHERE id = ?", restored);

        assertThat(service.preview().cases()).extracting(RetentionDueCase::caseId).doesNotContain(restored);
    }

    @Test
    void previewWritesNothing() {
        long resolved = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        seed.details(resolved);
        long file = report(resolved);

        service.preview();

        assertThat(seed.caseRow(resolved).get("sensitive_data_deleted_at")).isNull();
        assertThat(seed.hasDetails(resolved)).isTrue();
        assertThat(seed.fileRow(file).get("deleted_at")).isNull();
        assertThat(storage.contains((String) seed.fileRow(file).get("storage_key"))).isTrue();
        verifyNoInteractions(AopTestUtils.<AuditRecorder>getUltimateTargetObject(auditRecorder));
    }

    @Test
    void previewMatchesWhatTheRunThenCleans() {
        long resolved = seed.resolved(CaseStatus.FOUND_DECEASED, NOW.minusMonths(13));
        long rejected = seed.rejected(NOW.minusDays(8));
        seed.resolved(CaseStatus.CLOSED, NOW.minusMonths(11));

        List<Long> previewed = service.preview().cases().stream().map(RetentionDueCase::caseId).toList();
        service.deleteExpiredSensitiveData(new RetentionRunCounts());

        List<Long> stamped = jdbc.queryForList(
                "SELECT id FROM cases WHERE sensitive_data_deleted_at IS NOT NULL AND id IN (?, ?) ORDER BY id",
                Long.class, resolved, rejected);
        assertThat(previewed).containsExactly(resolved, rejected).isEqualTo(stamped);
    }

    @Test
    void previewCountsPendingObjectRemovals() {
        long resolved = seed.resolved(CaseStatus.CLOSED, NOW.minusMonths(2));
        long file = report(resolved);
        jdbc.update("UPDATE case_files SET deleted_at = ? WHERE id = ?", NOW.minusDays(1), file);

        RetentionPreview preview = service.preview();

        assertThat(preview.pendingObjectRemovals()).isEqualTo(1);
        assertThat(preview.cases()).isEmpty();
    }

    @Test
    void previewReportsTheCutoffsUsed() {
        RetentionCutoffs expected = RetentionCutoffs.at(NOW);

        RetentionPreview preview = service.preview();

        assertThat(preview.cutoffs().resolvedBefore()).isEqualTo(expected.resolvedBefore());
        assertThat(preview.cutoffs().takenDownBefore()).isEqualTo(expected.takenDownBefore());
        assertThat(preview.cutoffs().rejectedBefore()).isEqualTo(expected.rejectedBefore());
    }
}
