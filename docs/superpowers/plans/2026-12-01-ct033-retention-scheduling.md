# CT-033 Retention Scheduling Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Run CT-032's retention cleanup daily, let a Super Admin preview what is due, and record every run so
failures are visible across instances.

**Architecture:** A shared "what's due" query (built from `CaseRecordRepository.RETENTION_ELIGIBLE`) feeds the
admin preview and DRY_RUN runs; DELETE runs call CT-032's cleaner. `RetentionJob` owns the run id, an advisory
lock, logs and counters, and inserts one `retention_runs` row per run; two gauges read that table.

**Tech Stack:** Spring Boot 4.1, Java 21, Spring Modulith, Postgres/Flyway, Micrometer, JUnit 5 + embedded Postgres.

**Spec:** `docs/superpowers/specs/2026-12-01-ct033-retention-scheduling-design.md`

## Global Constraints

- No sensitive values (detail fields, file names, storage keys) in responses, logs or metric tags; ids and counts only.
- Setting `crowdtrace.retention.mode`: `OFF` | `DRY_RUN` | `DELETE`, default `DRY_RUN`; `crowdtrace.retention.cron`
  default `0 30 3 * * *`.
- Endpoint `GET /api/v1/admin/retention/preview`, `@RequiresSuperAdmin`, not audited.
- Meters: `retention.cases{outcome=scanned|cleaned|skipped|failed|would_clean}`, `retention.objects{outcome=deleted|failed}`,
  gauges `retention.last_run.failed`, `retention.last_run.success_timestamp` (DELETE rows only).
- `retention_runs` rows are inserted once and never updated or deleted.
- Tests: `./mvnw test`, real Postgres via `CasePostgresTestSupport`; a changed test must fail without its change.
- Commits: conventional, `[CT-033]` suffix, no attribution lines. Verify gate is off (no trailers).

## Review Focus

1. A case reopened or restored between selection and its lock is counted `skipped`, never `failed` (Task 2).
2. Two instances firing together: exactly one runs, the other writes no row (Task 4).
3. Database failure after some cases committed: ERROR log carries the run id and the counts so far; a FAILED row
   is attempted (Task 4).
4. A restored taken-down case (`APPROVED`, `taken_down_at` kept, `resolved_at` null) never appears in the preview (Task 1).
5. Preview JSON contains no detail values or storage keys, even for a case with both (Task 5).

---

### Task 1: What's-due query and `preview()`

**Files:**
- Modify: `src/main/java/com/souldealers/crowdtracebackend/modules/casefile/internal/repository/CaseRecordRepository.java` (path as found; it holds `RETENTION_ELIGIBLE`)
- Modify: `CaseFileRepository.java` (same package)
- Create in `modules/casefile/`: `RetentionReason.java`, `RetentionDueCase.java`, `RetentionPreview.java`
- Modify: `modules/casefile/CaseRetentionService.java`, `modules/casefile/internal/retention/CaseRetentionServiceImpl.java`
- Test: `src/test/java/.../modules/casefile/internal/retention/RetentionPreviewTest.java` (same setup as `CaseRetentionServiceTest`: fixed clock 2030-02-01T12:30, `RetentionFixtures`, `RecordingFileStorage`, spy `AuditRecorder`)

**Interfaces:**
- Produces: `enum RetentionReason { RESOLVED, TAKEN_DOWN, REJECTED }`;
  `record RetentionDueCase(long caseId, RetentionReason reason, LocalDateTime dueSince, boolean hasDetails, int reportFiles)`;
  `record RetentionPreview(RetentionCutoffsView cutoffs, List<RetentionDueCase> cases, int pendingObjectRemovals)` where
  `record RetentionCutoffsView(LocalDateTime resolvedBefore, LocalDateTime takenDownBefore, LocalDateTime rejectedBefore)` (public, `casefile`);
  `RetentionPreview CaseRetentionService.preview()`.
- Repository: `List<RetentionDueRow> findRetentionDue(resolvedBefore, takenDownBefore, rejectedBefore)` (interface projection,
  native SQL `... WHERE " + RETENTION_ELIGIBLE + " ORDER BY c.id"`; reason by `CASE c.review_status`; `dueSince` =
  `resolved_at` / `taken_down_at` / `MAX(created_at)` of REJECTED reviews; `hasDetails` = EXISTS details row;
  `reportFiles` = count of REPORT files with `deleted_at IS NULL`);
  `long countByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull(CaseFilePurpose)`.

- [ ] **Step 1: Write failing tests** in `RetentionPreviewTest`:
  - `previewListsEachDueCaseWithReasonDueSinceDetailsAndReportCount`: seed resolved CLOSED 2 years ago with details + 2 reports,
    taken down 13 months ago, rejected 30 days ago, plus missing, resolved 6 months ago, rejected 3 days ago. Assert exactly
    the three due cases, ordered by id, with reasons RESOLVED/TAKEN_DOWN/REJECTED, `dueSince` equal to the seeded
    timestamps, `hasDetails` true/false as seeded, `reportFiles` 2/0/0.
  - `restoredTakenDownCaseIsNotDue`: taken down 13 months ago, then `UPDATE cases SET review_status='APPROVED'` → absent.
  - `previewWritesNothing`: after `preview()`, `sensitive_data_deleted_at` still null on all, details row still present,
    `verifyNoInteractions` on the audit target, storage keys unchanged.
  - `previewMatchesWhatTheRunThenCleans`: ids from `preview()` equal ids stamped by the following run.
  - `previewCountsPendingObjectRemovals`: one REPORT row with `deleted_at` set and `storage_deleted_at` null → 1.
  - `previewReportsTheCutoffsUsed`: cutoffs equal `RetentionCutoffs.at(NOW)`.
  Make the per-test `@BeforeEach` drain earlier cases the same way `CaseRetentionServiceTest` does.
- [ ] **Step 2: Run** `./mvnw test -Dtest=RetentionPreviewTest` → compile failure / FAIL.
- [ ] **Step 3: Implement** the types, repository methods and `preview()` (cutoffs from `RetentionCutoffs.at(LocalDateTime.now(clock))`).
- [ ] **Step 4: Run** `./mvnw test -Dtest='RetentionPreviewTest,CaseRetentionServiceTest'` → PASS.
- [ ] **Step 5: Commit** `feat(privacy): preview cases due for retention cleanup [CT-033]`.

### Task 2: Caller-owned run counts

**Files:**
- Create: `modules/casefile/RetentionRunCounts.java`
- Delete: `modules/casefile/RetentionRunResult.java`
- Modify: `CaseRetentionService.java`, `CaseRetentionServiceImpl.java`, `CaseRetentionServiceTest.java`, `RetentionPreviewTest.java`
- Delete: `CaseRetentionServiceImplTest.java` (its MDC tests move to Task 4, where the job owns the MDC)

**Interfaces:**
- Produces: `public final class RetentionRunCounts` with `int scanned()`, `cleaned()`, `failed()`, `skipped()`
  (= scanned − cleaned − failed), `objectsDeleted()`, `objectsFailed()`, and public incrementers
  `scanned(int)`, `caseCleaned()`, `caseFailed()`, `objectDeleted()`, `objectFailed()`.
  `void CaseRetentionService.deleteExpiredSensitiveData(RetentionRunCounts counts)`: fills `counts` as it goes, so a
  caller still has the counts so far if it throws; no longer touches the MDC.

- [ ] **Step 1: Update tests**: `CaseRetentionServiceTest` calls a helper `RetentionRunCounts run()` and asserts the same
  numbers as before plus `skipped()`. Add `reopenedBetweenSelectionAndLockIsSkippedNotFailed` (use the existing race
  pattern from `CaseSensitiveDataCleanerTest`: case due at selection, reopened before its clean; expect
  scanned 1, cleaned 0, failed 0, skipped 1) and `countsSoFarSurviveAnEscapedException` (storage listing throws:
  spy `CaseFileRepository.findByPurposeAndDeletedAtIsNotNullAndStorageDeletedAtIsNull` to throw after one case
  cleaned; assert the exception propagates and `counts.cleaned() == 1`).
- [ ] **Step 2: Run** `./mvnw test -Dtest='CaseRetentionServiceTest'` → compile failure.
- [ ] **Step 3: Implement** the class and new signature; remove run-id/MDC code from the impl.
- [ ] **Step 4: Run** `./mvnw test -Dtest='CaseRetentionServiceTest,RetentionPreviewTest,CaseSensitiveDataCleanerTest'` → PASS.
- [ ] **Step 5: Commit** `refactor(privacy): let the caller own retention run counts [CT-033]`.

### Task 3: Run record and gauges

**Files:**
- Create: `src/main/resources/db/migration/V32__create_retention_runs.sql`
- Create in `modules/casefile/internal/retention/`: `RetentionMode.java`, `RetentionRunOutcome.java`, `RetentionRunLog.java`
- Test: `.../internal/retention/RetentionRunLogTest.java`

**Interfaces:**
- Table `retention_runs(run_id UUID PRIMARY KEY, mode VARCHAR(16) NOT NULL CHECK (mode IN ('DRY_RUN','DELETE')),
  started_at TIMESTAMP NOT NULL, finished_at TIMESTAMP NOT NULL, scanned INT NOT NULL, cleaned INT NOT NULL,
  skipped INT NOT NULL, failed INT NOT NULL, objects_deleted INT NOT NULL, objects_failed INT NOT NULL,
  outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('SUCCEEDED','FAILED')))`, index `(mode, finished_at DESC)`.
- Produces: `enum RetentionMode { OFF, DRY_RUN, DELETE }`; `enum RetentionRunOutcome { SUCCEEDED, FAILED }`;
  `@Component RetentionRunLog` with `void record(UUID runId, RetentionMode mode, LocalDateTime startedAt,
  LocalDateTime finishedAt, RetentionRunCounts counts, RetentionRunOutcome outcome)` (JdbcTemplate insert, own
  transaction via `@Transactional(REQUIRES_NEW)`), and gauges registered in its constructor:
  `retention.last_run.failed` = 1 if the latest DELETE row by `finished_at` is FAILED else 0;
  `retention.last_run.success_timestamp` = epoch seconds (UTC) of the latest SUCCEEDED DELETE row, 0 if none.

- [ ] **Step 1: Write failing tests** in `RetentionRunLogTest` (extends `CasePostgresTestSupport`, `NOT_SUPPORTED`
  transactions, reads gauges from the context `MeterRegistry`):
  - `recordsOneRowPerRun`: row fields equal the arguments.
  - `noDeleteRunsReportsNotFailedAndNoSuccess`: gauges 0 and 0.
  - `latestFailedDeleteRaisesTheGauge`, `laterSucceededDeleteClearsItAndSetsTheTimestamp`.
  - `dryRunRowsNeverMoveTheGauges`: FAILED DELETE then SUCCEEDED DRY_RUN → failed still 1, timestamp unchanged.
- [ ] **Step 2: Run** `./mvnw test -Dtest=RetentionRunLogTest` → FAIL.
- [ ] **Step 3: Implement** migration, enums, `RetentionRunLog`.
- [ ] **Step 4: Run** `./mvnw test -Dtest=RetentionRunLogTest` → PASS.
- [ ] **Step 5: Commit** `feat(privacy): record retention runs and expose run gauges [CT-033]`.

### Task 4: Scheduled `RetentionJob`

**Files:**
- Create: `modules/casefile/internal/retention/RetentionJob.java`
- Modify: `src/main/resources/application.yaml` (add `crowdtrace.retention.mode: DRY_RUN`, `crowdtrace.retention.cron: "0 30 3 * * *"`)
- Test: `.../internal/retention/RetentionJobTest.java` (Postgres, `@ExtendWith(OutputCaptureExtension.class)`,
  `@TestPropertySource` per mode via nested classes or `ReflectionTestUtils` on the mode field — implementer's choice),
  `.../internal/retention/RetentionJobLockFailureTest.java` (Mockito unit test)

**Interfaces:**
- Consumes: `preview()` (Task 1), `deleteExpiredSensitiveData(RetentionRunCounts)` (Task 2), `RetentionRunLog` (Task 3).
- Produces: `@Component RetentionJob` with `@Scheduled(cron = "${crowdtrace.retention.cron:0 30 3 * * *}") void run()`;
  mode from `${crowdtrace.retention.mode:DRY_RUN}`; advisory lock key `0x726574656E74L` ("retent").
- Behaviour per spec "Scheduled job": OFF returns immediately; lock held → DEBUG, no row; run id `UUID` in MDC
  `CorrelationIdFilter.CORRELATION_ID_MDC_KEY`, previous value restored; DRY_RUN → `would_clean` counter += due
  cases, row with `scanned` = due count; DELETE → counters per outcome, row; any failed case/object or escaped
  exception (including connection/lock SQL failure) → ERROR `Retention run failed: run={} scanned={} cleaned={}
  skipped={} failed={} objectsDeleted={} objectsFailed={}` and outcome FAILED; otherwise INFO summary, SUCCEEDED.
  An exception while recording the row is logged ERROR (class name only) and swallowed.

- [ ] **Step 1: Write failing tests** in `RetentionJobTest`:
  - `offDoesNothing`: no row, due case untouched.
  - `dryRunDeletesNothingAndRecordsADryRunRow`: due case untouched, row DRY_RUN/SUCCEEDED with scanned = 1,
    `retention.cases{outcome=would_clean}` +1.
  - `deleteCleansAndRecordsASucceededRow`: case stamped, row DELETE/SUCCEEDED, counters cleaned/scanned +1,
    audit rows' `correlation_id` equals the row's `run_id`.
  - `aFailedCaseFailsTheRunAndLogsError` (stub cleaner target to throw, as in CT-032 tests): FAILED row, ERROR line
    with the run id, `retention.last_run.failed` = 1.
  - `aFailedObjectRemovalFailsTheRun` (`RecordingFileStorage.failNextDelete`).
  - `anEscapedExceptionLogsRunIdAndCountsSoFar` (spy the service to throw after cleaning one case): ERROR line
    contains the run id and `cleaned=1`, FAILED row.
  - `aHeldLockSkipsTheRun`: hold `pg_advisory_lock(key)` on a separate connection → no row, case untouched.
  - `restoresThePreviousCorrelationId` and `clearsTheCorrelationIdWhenThereWasNone` (moved from the deleted
    `CaseRetentionServiceImplTest`).
  - `logsCarryNoSensitiveValues`: captured output after a DELETE run contains none of the seeded detail values or storage keys.
  In `RetentionJobLockFailureTest`: `DataSource.getConnection()` throws `SQLException` → ERROR `Retention run failed`
  logged and `RetentionRunLog.record(..., FAILED)` called.
- [ ] **Step 2: Run** `./mvnw test -Dtest='RetentionJobTest,RetentionJobLockFailureTest'` → FAIL.
- [ ] **Step 3: Implement** `RetentionJob` and the config keys.
- [ ] **Step 4: Run** `./mvnw test -Dtest='RetentionJob*,CaseRetentionServiceTest,RetentionRunLogTest'` → PASS.
- [ ] **Step 5: Commit** `feat(privacy): schedule retention runs with dry-run mode [CT-033]`.

### Task 5: Preview endpoint and docs

**Files:**
- Create: `modules/casefile/RetentionAdminController.java`, `modules/casefile/RetentionPreviewResponse.java`
- Modify: `src/test/java/.../RouteAuthorizationMatrixTest.java` (add `entry("GET /api/v1/admin/retention/preview", Access.SUPER_ADMIN)`),
  OpenAPI schema registration as other admin responses do (check `OpenApiContractTest`)
- Test: `.../modules/casefile/internal/RetentionPreviewEndpointTest.java` (pattern of `CaseFileAccessEndpointTest`)
- Docs: `docs/tasks/phase_6_privacy.md` (CT-033 depends on CT-032 only; alert routing noted under CT-038 in
  `docs/tasks/phase_7_operations.md`, and CT-038 keeps CT-033 as a dependency), `docs/changelog.md`,
  `docs/privacy/policy-references.md` retention row.

**Interfaces:**
- Consumes: `preview()`; mode via `${crowdtrace.retention.mode:DRY_RUN}`.
- Produces: `record RetentionPreviewResponse(RetentionMode mode, RetentionCutoffsView cutoffs, Map<RetentionReason, Integer> totals,
  List<RetentionDueCase> cases, int pendingObjectRemovals)` (`RetentionMode` moves to `casefile` public package if the
  controller cannot see it — ruling allowed); `ApiResponse.success(..., "Retention preview retrieved successfully")`.

- [ ] **Step 1: Write failing tests**: `superAdminSeesDueCasesWithTotals` (one RESOLVED and one REJECTED due →
  totals `{RESOLVED:1, TAKEN_DOWN:0, REJECTED:1}`, mode `DRY_RUN`), `moderatorIsForbidden` (403),
  `anonymousIsUnauthorized` (401), `responseCarriesNoSensitiveValues` (a due case with details and a report: body
  contains neither detail values nor its storage key nor file names); add the matrix entry.
- [ ] **Step 2: Run** `./mvnw test -Dtest='RetentionPreviewEndpointTest,RouteAuthorizationMatrixTest,OpenApiContractTest'` → FAIL.
- [ ] **Step 3: Implement** controller and response, OpenAPI annotations like `AdminUserController`; update docs.
- [ ] **Step 4: Run** full suite `./mvnw test` → 0 failures, 0 errors (read `target/surefire-reports`).
- [ ] **Step 5: Commit** `feat(privacy): super admin retention preview endpoint [CT-033]` and
  `docs(privacy): record CT-033 [CT-033]`.
