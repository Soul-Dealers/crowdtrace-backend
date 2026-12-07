package com.souldealers.crowdtracebackend.modules.casefile.internal.retention;

import com.souldealers.crowdtracebackend.modules.casefile.CaseFilePurpose;
import com.souldealers.crowdtracebackend.modules.casefile.CaseSensitiveDataPurgedEvent;
import com.souldealers.crowdtracebackend.modules.casefile.CaseStatus;
import com.souldealers.crowdtracebackend.modules.casefile.ReviewStatus;
import com.souldealers.crowdtracebackend.modules.casefile.internal.repository.CasePostgresTestSupport;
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
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RecordApplicationEvents
@Import(CaseSensitiveDataCleanerTest.Fixtures.class)
class CaseSensitiveDataCleanerTest extends CasePostgresTestSupport {
    static final LocalDateTime NOW = LocalDateTime.of(2030, 2, 1, 12, 30);
    private static final RetentionCutoffs CUTOFFS = RetentionCutoffs.at(NOW);

    @Autowired private CaseSensitiveDataCleaner cleaner;
    @Autowired private CaseRecordRepository cases;
    @Autowired private ApplicationEvents applicationEvents;
    @MockitoSpyBean private AuditRecorder auditRecorder;
    private RetentionFixtures seed;

    @TestConfiguration
    static class Fixtures {
        @Bean @Primary Clock retentionTestClock() { return Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC); }
    }

    @BeforeEach
    void seed() { seed = new RetentionFixtures(jdbc, cases, NOW); }

    private List<Long> eligible() {
        return cases.findRetentionEligibleIds(CUTOFFS.resolvedBefore(), CUTOFFS.takenDownBefore(),
                CUTOFFS.rejectedBefore());
    }

    @Test
    void resolvedCasesBecomeEligibleTwelveMonthsAfterResolution() {
        for (CaseStatus status : List.of(CaseStatus.FOUND_SAFE, CaseStatus.FOUND_DECEASED, CaseStatus.CLOSED)) {
            long due = seed.resolved(status, CUTOFFS.resolvedBefore().minusMinutes(1));
            long early = seed.resolved(status, CUTOFFS.resolvedBefore().plusMinutes(1));
            assertThat(eligible()).as(status.name()).contains(due).doesNotContain(early);
            assertThat(cleaner.clean(early, CUTOFFS)).isFalse();
            assertThat(cleaner.clean(due, CUTOFFS)).isTrue();
        }
    }

    @Test
    void takenDownCasesBecomeEligibleTwelveMonthsAfterTakedown() {
        long due = seed.takenDown(CUTOFFS.takenDownBefore().minusMinutes(1));
        long early = seed.takenDown(CUTOFFS.takenDownBefore().plusMinutes(1));
        assertThat(eligible()).contains(due).doesNotContain(early);
        assertThat(cleaner.clean(early, CUTOFFS)).isFalse();
        assertThat(cleaner.clean(due, CUTOFFS)).isTrue();
    }

    @Test
    void rejectedCasesBecomeEligibleSevenDaysAfterRejection() {
        long due = seed.rejected(CUTOFFS.rejectedBefore().minusMinutes(1));
        long early = seed.rejected(CUTOFFS.rejectedBefore().plusMinutes(1));
        assertThat(eligible()).contains(due).doesNotContain(early);
        assertThat(cleaner.clean(early, CUTOFFS)).isFalse();
        assertThat(cleaner.clean(due, CUTOFFS)).isTrue();
    }

    @Test
    void activeCasesAreNeverEligible() {
        long submitted = seed.pending(ReviewStatus.SUBMITTED);
        long underReview = seed.pending(ReviewStatus.UNDER_REVIEW);
        long missing = seed.missing();
        assertThat(eligible()).doesNotContain(submitted, underReview, missing);
        for (long id : List.of(submitted, underReview, missing)) {
            assertThat(cleaner.clean(id, CUTOFFS)).isFalse();
        }
    }

    @Test
    void cleaningDeletesDetailsAndReportsAndKeepsEverythingElse() {
        long id = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        seed.details(id);
        long report1 = seed.file(id, CaseFilePurpose.REPORT);
        long report2 = seed.file(id, CaseFilePurpose.REPORT);
        long photo = seed.file(id, CaseFilePurpose.PHOTO);
        long comment = seed.comment(id);
        Map<String, Object> caseBefore = seed.caseRow(id);
        Map<String, Object> photoBefore = seed.fileRow(photo);
        Map<String, Object> commentBefore = seed.commentRow(comment);

        assertThat(cleaner.clean(id, CUTOFFS)).isTrue();

        assertThat(seed.hasDetails(id)).isFalse();
        for (long report : List.of(report1, report2)) {
            assertThat(seed.fileRow(report)).containsEntry("deleted_at", java.sql.Timestamp.valueOf(NOW))
                    .containsEntry("storage_deleted_at", null);
        }
        assertThat(seed.fileRow(photo)).isEqualTo(photoBefore);
        assertThat(seed.commentRow(comment)).isEqualTo(commentBefore);
        Map<String, Object> caseAfter = seed.caseRow(id);
        assertThat(caseAfter.get("sensitive_data_deleted_at")).isEqualTo(java.sql.Timestamp.valueOf(NOW));
        for (String column : List.of("sensitive_data_deleted_at", "version", "updated_at")) {
            caseBefore.remove(column);
            caseAfter.remove(column);
        }
        assertThat(caseAfter).isEqualTo(caseBefore);
    }

    @Test
    void purgingACaseSoftDeletesSightingPhotosAndPublishesThePurgeEvent() {
        long id = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        long report = seed.file(id, CaseFilePurpose.REPORT);
        long sighting = seed.file(id, CaseFilePurpose.SIGHTING_PHOTO);
        long photo = seed.file(id, CaseFilePurpose.PHOTO);

        assertThat(cleaner.clean(id, CUTOFFS)).isTrue();

        for (long deleted : List.of(report, sighting)) {
            assertThat(seed.fileRow(deleted)).containsEntry("deleted_at", java.sql.Timestamp.valueOf(NOW));
        }
        assertThat(seed.fileRow(photo)).containsEntry("deleted_at", null);
        assertThat(jdbc.queryForObject("""
                SELECT metadata->>'filesDeleted' FROM audit_events
                WHERE action = 'RETENTION.CASE_SENSITIVE_DATA_PURGED' AND target_id = ?""", String.class, id))
                .isEqualTo("2");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_events
                WHERE action = 'RETENTION.CASE_FILE_DELETED' AND target_id IN (?, ?)""", Integer.class, report,
                sighting)).isEqualTo(2);
        assertThat(applicationEvents.stream(CaseSensitiveDataPurgedEvent.class))
                .containsExactly(new CaseSensitiveDataPurgedEvent(id));
    }

    @Test
    void cleaningIsAuditedAsTheSystemWithoutAnyDeletedValue() {
        long id = seed.resolved(CaseStatus.CLOSED, NOW.minusYears(2));
        seed.details(id);
        long report1 = seed.file(id, CaseFilePurpose.REPORT);
        long report2 = seed.file(id, CaseFilePurpose.REPORT);

        cleaner.clean(id, CUTOFFS);

        List<Map<String, Object>> fileEvents = jdbc.queryForList("""
                SELECT actor_id, actor_role, target_id, metadata->>'caseId' AS case_id,
                       jsonb_typeof(metadata->'caseId') AS case_id_type, metadata::text AS metadata
                FROM audit_events WHERE action = 'RETENTION.CASE_FILE_DELETED' AND target_type = 'CASE_FILE'
                  AND target_id IN (?, ?) ORDER BY target_id""", report1, report2);
        assertThat(fileEvents).extracting(e -> e.get("target_id")).containsExactly(report1, report2);
        for (Map<String, Object> event : fileEvents) {
            assertThat(event).containsEntry("actor_id", null).containsEntry("actor_role", "SYSTEM")
                    .containsEntry("case_id", Long.toString(id)).containsEntry("case_id_type", "number");
            assertThat((String) event.get("metadata")).doesNotContain("Asthma", "Sister", "reports/");
        }
        Map<String, Object> purge = jdbc.queryForMap("""
                SELECT actor_id, actor_role, metadata->>'filesDeleted' AS files,
                       jsonb_typeof(metadata->'filesDeleted') AS files_type,
                       metadata->>'detailsDeleted' AS details, jsonb_typeof(metadata->'detailsDeleted') AS details_type,
                       metadata::text AS metadata
                FROM audit_events WHERE action = 'RETENTION.CASE_SENSITIVE_DATA_PURGED' AND target_type = 'CASE'
                  AND target_id = ?""", id);
        assertThat(purge).containsEntry("actor_id", null).containsEntry("actor_role", "SYSTEM")
                .containsEntry("files", "2").containsEntry("files_type", "number")
                .containsEntry("details", "true").containsEntry("details_type", "boolean");
        assertThat((String) purge.get("metadata")).doesNotContain("Asthma", "Sister");
    }

    @Test
    void caseWithNothingToDeleteIsStillStampedAndAudited() {
        long id = seed.rejected(NOW.minusDays(8));

        assertThat(cleaner.clean(id, CUTOFFS)).isTrue();

        assertThat(seed.caseRow(id).get("sensitive_data_deleted_at")).isEqualTo(java.sql.Timestamp.valueOf(NOW));
        assertThat(jdbc.queryForMap("""
                SELECT metadata->>'filesDeleted' AS files, metadata->>'detailsDeleted' AS details FROM audit_events
                WHERE action = 'RETENTION.CASE_SENSITIVE_DATA_PURGED' AND target_id = ?""", id))
                .containsEntry("files", "0").containsEntry("details", "false");
    }

    @Test
    void cleaningTwiceDoesNothingTheSecondTime() {
        long id = seed.takenDown(NOW.minusYears(2));
        seed.file(id, CaseFilePurpose.REPORT);
        cleaner.clean(id, CUTOFFS);
        Map<String, Object> afterFirst = seed.caseRow(id);
        int audits = seed.retentionAudits();

        assertThat(cleaner.clean(id, CUTOFFS)).isFalse();

        assertThat(seed.caseRow(id)).isEqualTo(afterFirst);
        assertThat(seed.retentionAudits()).isEqualTo(audits);
        assertThat(eligible()).doesNotContain(id);
    }

    @Test
    void reopenedCaseIsSkippedUnderTheLock() {
        long id = seed.resolved(CaseStatus.FOUND_SAFE, NOW.minusYears(2));
        seed.details(id);
        long report = seed.file(id, CaseFilePurpose.REPORT);
        assertThat(eligible()).contains(id);
        jdbc.update("UPDATE cases SET case_status = 'MISSING', resolved_at = NULL, version = version + 1 WHERE id = ?", id);

        assertThat(cleaner.clean(id, CUTOFFS)).isFalse();

        assertUntouched(id, report);
    }

    @Test
    void restoredCaseIsSkippedUnderTheLock() {
        long id = seed.takenDown(NOW.minusYears(2));
        seed.details(id);
        long report = seed.file(id, CaseFilePurpose.REPORT);
        assertThat(eligible()).contains(id);
        // As restoreAsAdmin does: the takedown fields stay, so the old takedown clock is still on the row.
        jdbc.update("UPDATE cases SET review_status = 'APPROVED', version = version + 1 WHERE id = ?", id);

        assertThat(cleaner.clean(id, CUTOFFS)).isFalse();

        assertUntouched(id, report);
    }

    @Test
    void aFailureRollsBackTheWholeCase() {
        long id = seed.resolved(CaseStatus.FOUND_DECEASED, NOW.minusYears(2));
        seed.details(id);
        long report = seed.file(id, CaseFilePurpose.REPORT);
        doThrow(new IllegalStateException("audit down")).when(spy()).record(any(AuditActor.class),
                eq(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED), anyLong(), any(AuditMetadata.class));

        assertThatThrownBy(() -> cleaner.clean(id, CUTOFFS)).isInstanceOf(IllegalStateException.class);

        assertUntouched(id, report);
    }

    /** The audit bean is transactional: stub the spy behind its proxy, or stubbing runs the proxy's checks. */
    private AuditRecorder spy() { return AopTestUtils.getUltimateTargetObject(auditRecorder); }

    private void assertUntouched(long id, long report) {
        assertThat(seed.hasDetails(id)).isTrue();
        assertThat(seed.fileRow(report)).containsEntry("deleted_at", null);
        assertThat(seed.caseRow(id)).containsEntry("sensitive_data_deleted_at", null);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM audit_events WHERE action LIKE 'RETENTION.%'
                  AND ((target_type = 'CASE' AND target_id = ?) OR (target_type = 'CASE_FILE' AND target_id = ?))""",
                Integer.class, id, report)).isZero();
    }
}
