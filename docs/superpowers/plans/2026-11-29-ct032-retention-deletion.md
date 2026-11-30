# CT-032 Retention Deletion Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Delete each eligible case's sensitive profile and police-report files once its retention window has passed, auditably and safely re-runnable.

**Architecture:** `CaseRetentionService` (casefile public API) runs one pass: it selects eligible case ids, cleans each one in its own transaction through a separate `CaseSensitiveDataCleaner` bean (database work and audit only), then sweeps storage for report objects whose rows are deleted but whose objects are not yet removed. Storage I/O never runs inside a transaction. CT-033 schedules it later.

**Tech Stack:** Spring Boot 4.1, Java 21, Spring Data JPA, Flyway, PostgreSQL (embedded in tests), JUnit 5, AssertJ, Mockito.

**Spec:** `docs/superpowers/specs/2026-11-29-ct032-retention-deletion-design.md`

## Global Constraints

- Windows: resolved (`review_status='APPROVED'`, `resolved_at` set) → `now − 12 months`; taken down (`TAKEN_DOWN`) → `taken_down_at` vs `now − 12 months`; rejected (`REJECTED`) → its `case_reviews` `REJECTED` row's `created_at` vs `now − 7 days`. A timestamp `<=` its cutoff is eligible. `now` = `LocalDateTime.now(clock)` from the injected `Clock`.
- A case with `sensitive_data_deleted_at IS NOT NULL` is never touched again.
- The database work commits before any storage object is deleted. No `FileStorage` call inside a transaction.
- Audit actor is `AuditActor.system()`. Metadata never carries values from the deleted data. Audit rows are append-only: no update/delete paths.
- Logs carry the case or file id and the exception class name only.
- The run id (UUID string) is the MDC `correlationId` (`CorrelationIdFilter.CORRELATION_ID_MDC_KEY`) for the run; the previous value is restored, or the key removed, in `finally`.
- No API response shape changes. No scheduling (CT-033).
- Never edit existing tests or checks to make them pass. Commits: no Claude attribution.

## Review Focus

1. A case that was approved, taken down and then restored: only the status-specific clock decides; a restored case (`APPROVED`, `MISSING`) is skipped. Pinned in Task 2 (`restoredCaseIsSkippedUnderTheLock`).
2. A case with no `case_sensitive_details` row and no report files still gets stamped and audited (`detailsDeleted=false`, `filesDeleted=0`). Pinned in Task 2.
3. Report files already `deleted_at` before the run (none today, but the sweep must not double-audit them): they are swept for storage but get no `CASE_FILE_DELETED` event. Pinned in Task 3.
4. Photos (`purpose='PHOTO'`) on an eligible case keep their rows and objects. Pinned in Task 2/3 field-preservation tests.
5. A thread that already had a request correlation id keeps it after a run, including when the run throws. Pinned in Task 3.

---

## File Structure

| File | Responsibility |
|---|---|
| `src/main/resources/db/migration/V31__add_retention_deletion_markers.sql` | The two timestamp columns |
| `shared/audit/AuditAction.java` (modify) | New `RETENTION_CASE_FILE_DELETED`; `detailsDeleted` on the purge event |
| `casefile/internal/model/CaseRecord.java`, `CaseFile.java` (modify) | New fields; `CaseFile.markDeleted` |
| `casefile/internal/repository/CaseRecordRepository.java`, `CaseFileRepository.java` (modify) | Eligibility and sweep queries |
| `casefile/CaseRetentionService.java`, `casefile/RetentionRunResult.java` | Public API |
| `casefile/internal/retention/RetentionCutoffs.java` | The three cutoffs from `now` |
| `casefile/internal/retention/CaseSensitiveDataCleaner.java` | One case, one transaction |
| `casefile/internal/retention/CaseRetentionServiceImpl.java` | The run: MDC, select, clean loop, storage sweep |

(`shared/...` and `casefile/...` are under `src/main/java/com/souldealers/crowdtracebackend/`, `casefile` = `modules/casefile`.)

---

### Task 1: Schema and audit vocabulary

**Files:**
- Create: `src/main/resources/db/migration/V31__add_retention_deletion_markers.sql`
- Modify: `shared/audit/AuditAction.java:46-47`, `casefile/internal/model/CaseRecord.java`, `casefile/internal/model/CaseFile.java`
- Test: `src/test/java/com/souldealers/crowdtracebackend/shared/audit/AuditActionTest.java` (add cases), `src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/model/CaseFileTest.java` (create if absent)

**Interfaces:**
- Produces: `AuditAction.RETENTION_CASE_FILE_DELETED` (code `"RETENTION.CASE_FILE_DELETED"`, target `AuditTargetType.CASE_FILE`, `required("caseId", AuditValueType.ID)`); `RETENTION_CASE_SENSITIVE_DATA_PURGED` now `required("filesDeleted", COUNT, "detailsDeleted", FLAG)`; `CaseRecord.sensitiveDataDeletedAt` (`LocalDateTime`, getter+setter); `CaseFile.storageDeletedAt` (`LocalDateTime`, getter only, column `storage_deleted_at`); `CaseFile.markDeleted(LocalDateTime at)`.

- [ ] **Step 1: Write the failing tests**

```java
@Test void retentionFileDeletedRequiresCaseId() {
    assertThat(AuditAction.RETENTION_CASE_FILE_DELETED.code()).isEqualTo("RETENTION.CASE_FILE_DELETED");
    assertThat(AuditAction.RETENTION_CASE_FILE_DELETED.targetType()).isEqualTo(AuditTargetType.CASE_FILE);
    assertThatThrownBy(() -> AuditMetadata.of(AuditAction.RETENTION_CASE_FILE_DELETED).build())
            .isInstanceOf(IllegalArgumentException.class);
    assertThat(AuditMetadata.of(AuditAction.RETENTION_CASE_FILE_DELETED).put("caseId", 7L).build()).isNotNull();
}
@Test void purgeEventRequiresDetailsDeletedFlag() {
    assertThatThrownBy(() -> AuditMetadata.of(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED)
            .put("filesDeleted", 1).build()).isInstanceOf(IllegalArgumentException.class);
    assertThat(AuditMetadata.of(AuditAction.RETENTION_CASE_SENSITIVE_DATA_PURGED)
            .put("filesDeleted", 1).put("detailsDeleted", true).build()).isNotNull();
}
// CaseFileTest
@Test void markDeletedSetsTimeOnceAndRefusesTwice() {
    CaseFile file = /* builder/new as existing CaseFile tests construct it */;
    file.markDeleted(T);
    assertThat(file.getDeletedAt()).isEqualTo(T);
    assertThatThrownBy(() -> file.markDeleted(T.plusMinutes(1))).isInstanceOf(IllegalStateException.class);
}
```

Use the accessor names and exception type the existing `AuditActionTest`/`AuditMetadataTest` already assert for a missing required key; match them if they differ from the above.

- [ ] **Step 2: Run to verify failure**

Run: `./mvnw test -Dtest='AuditActionTest,CaseFileTest' -q`
Expected: compilation failure (`RETENTION_CASE_FILE_DELETED`, `markDeleted` undefined).

- [ ] **Step 3: Implement**

V31: `ALTER TABLE cases ADD COLUMN sensitive_data_deleted_at TIMESTAMP WITHOUT TIME ZONE;` and `ALTER TABLE case_files ADD COLUMN storage_deleted_at TIMESTAMP WITHOUT TIME ZONE;` with a one-line comment each. Add the enum constant and flag, the two entity fields (`@Column(name=...)`), and `markDeleted` (throws `IllegalArgumentException` on null, `IllegalStateException` if already deleted). `storageDeletedAt` is written only by the repository update in Task 3.

- [ ] **Step 4: Run to verify pass, plus the audit and casefile model packages**

Run: `./mvnw test -Dtest='AuditActionTest,AuditMetadataTest,CaseFileTest,CaseRecordClockTest' -q`
Expected: PASS (Flyway applies V31 in `CaseRecordClockTest`).

- [ ] **Step 5: Commit**

```bash
git add src/main/resources/db/migration/V31__add_retention_deletion_markers.sql src/main/java/com/souldealers/crowdtracebackend/shared/audit/AuditAction.java src/main/java/com/souldealers/crowdtracebackend/modules/casefile/internal/model src/test/java/com/souldealers/crowdtracebackend/shared/audit/AuditActionTest.java src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/model/CaseFileTest.java
git commit -m "feat(privacy): retention markers and audit actions [CT-032]"
```

---

### Task 2: Eligibility and the per-case cleaner

**Files:**
- Create: `casefile/internal/retention/RetentionCutoffs.java`, `casefile/internal/retention/CaseSensitiveDataCleaner.java`
- Modify: `casefile/internal/repository/CaseRecordRepository.java`, `casefile/internal/repository/CaseFileRepository.java`
- Test: `src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/retention/CaseSensitiveDataCleanerTest.java`, `RetentionCutoffsTest.java`

**Interfaces:**
- Consumes: Task 1 fields, `markDeleted`, audit actions; `CaseRecordRepository.findByIdForUpdate(Long)`; `CaseSensitiveDetailsRepository` (PK = case id); `AuditRecorder.record(AuditActor, AuditAction, long, AuditMetadata)`.
- Produces:
  - `record RetentionCutoffs(LocalDateTime resolvedBefore, LocalDateTime takenDownBefore, LocalDateTime rejectedBefore)` with `static RetentionCutoffs at(LocalDateTime now)` → `(now.minusMonths(12), now.minusMonths(12), now.minusDays(7))`.
  - `CaseRecordRepository.findRetentionEligibleIds(LocalDateTime resolvedBefore, LocalDateTime takenDownBefore, LocalDateTime rejectedBefore): List<Long>` (ordered by id) and `isRetentionEligible(Long id, …same three…): boolean`. Both native, sharing one `static final String` eligibility predicate (rules in Global Constraints, plus `sensitive_data_deleted_at IS NULL`; rejected uses `EXISTS (SELECT 1 FROM case_reviews r WHERE r.case_id = c.id AND r.decision = 'REJECTED' AND r.created_at <= :rejectedBefore)`).
  - `CaseFileRepository.findByCaseIdAndPurposeAndDeletedAtIsNull(Long caseId, CaseFilePurpose purpose): List<CaseFile>`.
  - `@Component CaseSensitiveDataCleaner` with `@Transactional(propagation = REQUIRES_NEW, rollbackFor = Exception.class) public boolean clean(long caseId, RetentionCutoffs cutoffs)`: returns `false` (no writes) when the locked case is gone, stamped, or `isRetentionEligible` is false; otherwise does spec "Per case" steps 2–5 with `now = LocalDateTime.now(clock)` and returns `true`.

- [ ] **Step 1: Write the failing tests**

`CaseSensitiveDataCleanerTest extends CasePostgresTestSupport`, `@Transactional(propagation = NOT_SUPPORTED)`, imports a fixture with `@Bean @Primary Clock` fixed at `NOW = 2030-02-01T12:30Z` (as `CaseTakedownTest.Fixtures`). Seed cases with the repository/`jdbc` like neighbouring tests; seed rejections by inserting `case_reviews` rows with explicit `created_at`. `cutoffs = RetentionCutoffs.at(NOW)`.

```java
@Test void resolvedBoundary() {        // resolved_at = cutoff - 1min → selected and cleaned; cutoff + 1min → neither
@Test void takenDownBoundary() {       // taken_down_at ± 1min around now - 12 months
@Test void rejectedBoundary() {        // REJECTED review created_at ± 1min around now - 7 days
@Test void activeCasesAreNeverSelected() { // SUBMITTED, UNDER_REVIEW, APPROVED+MISSING (incl. reopened: resolved_at null), all with old timestamps
    assertThat(cases.findRetentionEligibleIds(c.resolvedBefore(), c.takenDownBefore(), c.rejectedBefore()))
            .doesNotContain(submitted, underReview, missing, reopened);
}
@Test void cleanDeletesDetailsAndReportsAndPreservesEverythingElse() {
    // eligible case with details row, 2 REPORT files, 1 PHOTO file, a comment
    assertThat(cleaner.clean(id, cutoffs)).isTrue();
    // details row gone; both REPORT rows deleted_at = NOW, storage_deleted_at null; PHOTO row untouched
    // cases row: sensitive_data_deleted_at = NOW; every other column equal to before except version, updated_at
    // comment row unchanged
}
@Test void auditsAsSystemWithExactMetadataTypes() {
    // one RETENTION.CASE_FILE_DELETED per REPORT file: actor_role SYSTEM, actor_id null, target CASE_FILE/fileId,
    //   metadata {"caseId": <Long>}
    // one RETENTION.CASE_SENSITIVE_DATA_PURGED: target CASE/caseId, metadata filesDeleted (Integer 2), detailsDeleted (Boolean true)
    // read metadata via jdbc jsonb → Map and assert isInstanceOf(Long/Integer/Boolean)
}
@Test void caseWithNoDetailsAndNoReportsIsStillStampedAndAudited() { // filesDeleted 0, detailsDeleted false
@Test void secondCleanIsANoOp() {      // returns false, audit row count unchanged, version unchanged
@Test void reopenedCaseIsSkippedUnderTheLock() {
    // eligible resolved case; ids selected; reopen to MISSING via CaseLifecycleService (as CaseStatusUpdateTest does)
    assertThat(cleaner.clean(id, cutoffs)).isFalse();  // details + reports intact, no stamp, no audit
}
@Test void restoredCaseIsSkippedUnderTheLock() { // taken-down 13 months ago, restored via restoreAsAdmin, then clean → false
@Test void failureRollsBackTheWholeCase() {
    // @MockitoSpyBean AuditRecorder: doThrow(new RuntimeException()) for RETENTION_CASE_SENSITIVE_DATA_PURGED
    assertThatThrownBy(() -> cleaner.clean(id, cutoffs)).isInstanceOf(RuntimeException.class);
    // details row present, REPORT deleted_at null, no stamp, zero RETENTION.* audit rows for the case or its files
}
```

`RetentionCutoffsTest`: `at(2030-02-01T12:30)` → `(2029-02-01T12:30, 2029-02-01T12:30, 2030-01-25T12:30)`.

- [ ] **Step 2: Run to verify failure**

Run: `./mvnw test -Dtest='CaseSensitiveDataCleanerTest,RetentionCutoffsTest' -q`
Expected: compilation failure (types undefined).

- [ ] **Step 3: Implement** the Interfaces above. The cleaner records `CASE_FILE_DELETED` per file and the purge event last; it never calls `FileStorage`.

- [ ] **Step 4: Run to verify pass**

Run: `./mvnw test -Dtest='CaseSensitiveDataCleanerTest,RetentionCutoffsTest' -q`
Expected: PASS.

- [ ] **Step 5: Revert check** — temporarily drop `rollbackFor`/the lock re-check, confirm `failureRollsBackTheWholeCase` / `reopenedCaseIsSkippedUnderTheLock` fail, restore. (Runtime exceptions roll back anyway; if dropping `rollbackFor` does not fail the test, that is expected and the attribute stays per spec.)

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/souldealers/crowdtracebackend/modules/casefile/internal src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/retention
git commit -m "feat(privacy): delete expired sensitive case data per case [CT-032]"
```

---

### Task 3: The retention run and storage sweep

**Files:**
- Create: `casefile/CaseRetentionService.java`, `casefile/RetentionRunResult.java`, `casefile/internal/retention/CaseRetentionServiceImpl.java`
- Modify: `casefile/internal/repository/CaseFileRepository.java`
- Test: `src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/retention/CaseRetentionServiceTest.java` (integration), `CaseRetentionServiceImplTest.java` (Mockito unit), test fixture `RecordingFileStorage.java` in the same test package

**Interfaces:**
- Consumes: Task 2 `RetentionCutoffs.at`, `findRetentionEligibleIds`, `CaseSensitiveDataCleaner.clean`; `FileStorage.delete(StorageKey) throws IOException`; `StorageKey.parse(String, CaseFilePurpose)`.
- Produces:
  - `public interface CaseRetentionService { RetentionRunResult deleteExpiredSensitiveData(); }`
  - `public record RetentionRunResult(String runId, int scanned, int cleaned, int failed, int objectsDeleted, int objectsFailed)`
  - `CaseFileRepository.findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose purpose): List<CaseFile>`
  - `CaseFileRepository.markStorageDeleted(Long id, LocalDateTime at): int` — `@Modifying @Transactional @Query("UPDATE CaseFile f SET f.storageDeletedAt = :at WHERE f.id = :id AND f.storageDeletedAt IS NULL")`.
  - `CaseRetentionServiceImpl` is **not** `@Transactional`. `scanned` = ids selected; `cleaned` = `clean` returned true; `failed` = `clean` threw (catch `RuntimeException`, log id + class name, continue). Sweep: per file, `delete(StorageKey.parse(key, REPORT))` then `markStorageDeleted`; a thrown `IOException`/`RuntimeException` increments `objectsFailed` and continues.
- `RecordingFileStorage implements FileStorage` (test, `@Primary` bean in the test's fixture): wraps `InMemoryFileStorage`, records deleted keys, `failNextDelete(StorageKey)` makes the next delete of that key throw `new IOException("simulated")`.

- [ ] **Step 1: Write the failing tests**

```java
// CaseRetentionServiceTest (fixed Clock NOW, RecordingFileStorage, NOT_SUPPORTED)
@Test void runCleansEligibleCasesAndRemovesReportObjects() {
    RetentionRunResult r = service.deleteExpiredSensitiveData();
    assertThat(r).extracting("scanned", "cleaned", "failed", "objectsDeleted", "objectsFailed").containsExactly(2, 2, 0, 3, 0);
    // report keys recorded as deleted; rows deleted_at and storage_deleted_at = NOW; photo key not deleted
}
@Test void oneCaseFailingDoesNotStopTheOthers() {
    // two eligible cases; @MockitoSpyBean AuditRecorder throws on the purge event for case A only
    // result scanned 2, cleaned 1, failed 1; A unchanged and its report object still stored; B cleaned
}
@Test void storageFailureIsRetriedNextRunWithoutNewAudit() {
    storage.failNextDelete(reportKey);
    RetentionRunResult first = service.deleteExpiredSensitiveData();
    // first: cleaned 1, objectsFailed 1; case stamped; purge audit present; that file storage_deleted_at null; object present
    long auditRows = retentionAuditCount();
    RetentionRunResult second = service.deleteExpiredSensitiveData();
    // second: scanned 0, cleaned 0, objectsDeleted 1, objectsFailed 0; object gone; storage_deleted_at = NOW
    assertThat(retentionAuditCount()).isEqualTo(auditRows);
}
@Test void alreadyDeletedReportRowsAreSweptButNotAudited() {
    // REPORT row with deleted_at set by jdbc, storage_deleted_at null, on a case that is NOT eligible
    // run → object deleted, storage_deleted_at set, zero RETENTION.CASE_FILE_DELETED rows for it
}
@Test void secondRunDoesNothing() { // all counts 0, audit count unchanged
@Test void auditRowsCarryTheRunIdAndThreadCorrelationIdIsRestored() {
    MDC.put(CorrelationIdFilter.CORRELATION_ID_MDC_KEY, "outer");
    RetentionRunResult r = service.deleteExpiredSensitiveData();
    // every RETENTION.* audit row of the run has correlation_id = r.runId(); runId parses as UUID
    assertThat(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)).isEqualTo("outer");
    MDC.clear();
}

// CaseRetentionServiceImplTest (mocks: CaseRecordRepository, CaseFileRepository, cleaner, FileStorage; fixed Clock)
@Test void removesCorrelationIdWhenSelectionThrows() {
    when(caseRepository.findRetentionEligibleIds(any(), any(), any())).thenThrow(new IllegalStateException());
    assertThatThrownBy(service::deleteExpiredSensitiveData).isInstanceOf(IllegalStateException.class);
    assertThat(MDC.get(CorrelationIdFilter.CORRELATION_ID_MDC_KEY)).isNull();
}
@Test void restoresPreviousCorrelationIdWhenSelectionThrows() { // MDC "outer" before → "outer" after
```

- [ ] **Step 2: Run to verify failure**

Run: `./mvnw test -Dtest='CaseRetentionServiceTest,CaseRetentionServiceImplTest' -q`
Expected: compilation failure.

- [ ] **Step 3: Implement** the Interfaces above.

- [ ] **Step 4: Run to verify pass**

Run: `./mvnw test -Dtest='CaseRetentionServiceTest,CaseRetentionServiceImplTest,CaseSensitiveDataCleanerTest' -q`
Expected: PASS.

- [ ] **Step 5: Revert check** — move the sweep before the clean loop, or drop the `finally` restore; confirm `storageFailureIsRetriedNextRunWithoutNewAudit` / the MDC tests fail; restore.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/com/souldealers/crowdtracebackend/modules/casefile src/test/java/com/souldealers/crowdtracebackend/modules/casefile/internal/retention
git commit -m "feat(privacy): retention run with storage sweep [CT-032]"
```

---

### Task 4: Docs and full suite

**Files:**
- Modify: `docs/product-spec.md:300-305` (§7.1), `docs/product-spec.md:537` (acceptance line), `docs/privacy/policy-references.md:22`

- [ ] **Step 1: Update docs**

§7.1: add "Rejected cases: sensitive fields and police reports are deleted 7 days after rejection." and "Taken-down cases: deleted 12 months after takedown (an admin may restore them in that time)." Keep the existing resolved rule. Acceptance line 537: add matching rejected/taken-down criteria. `policy-references.md` row 22: status → built in CT-032 (scheduling CT-033), evidence → `CaseSensitiveDataCleaner`, `CaseRetentionServiceImpl`, `CaseSensitiveDataCleanerTest`, `CaseRetentionServiceTest`; open item → confirm the three windows.

- [ ] **Step 2: Run the full suite**

Run: `./mvnw test -q > target/ct032-suite.log 2>&1; tail -30 target/ct032-suite.log`
Expected: BUILD SUCCESS, including the Modulith structure test (`casefile` exposes only `CaseRetentionService` and `RetentionRunResult`).

- [ ] **Step 3: Commit**

```bash
git add docs/product-spec.md docs/privacy/policy-references.md
git commit -m "docs(privacy): retention windows for rejected and taken-down cases [CT-032]"
```
