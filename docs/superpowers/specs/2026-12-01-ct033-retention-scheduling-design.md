# CT-033 — Retention scheduling, preview, metrics and failure alerting (design)

**Status:** draft 2026-12-01, reviewed by Codex. Task: `docs/tasks/phase_6_privacy.md` § CT-033. Builds on CT-032
(`docs/superpowers/specs/2026-11-29-ct032-retention-deletion-design.md`).

## Intent

CT-032 can delete expired sensitive case data, but nothing calls it. CT-033 runs it every day, lets a Super Admin
see what the next run would delete before trusting it, and makes a failed run visible so somebody acts on it.
Deleting sensitive data is irreversible, so the operator has to be able to check before deletion is switched on.

## Decided by Edem

- Super Admins preview the cleanup with a button (an admin endpoint; the screen comes with CT-035).
- A setting also lets the scheduled job run in preview mode (logs and counts, deletes nothing).
- Approach: one shared "what's due" query used by the preview, the preview-mode run and the real run.
- Production is one server now, several behind a load balancer later, so run status lives in Postgres, not in
  instance memory.

## Goals

- The job runs daily, on one instance at a time.
- A Super Admin can list what the next run would clean, without locking or writing anything.
- In preview mode the scheduled job reports what it would do and deletes nothing.
- Each run is identified by its run id (logs, and the audit rows CT-032 already tags through the correlation id).
- Counters distinguish checked, cleaned, skipped and failed cases, and deleted/failed storage objects.
- A run with any failure logs an ERROR and raises a "last run failed" gauge; failed items are retried by the
  next run (CT-032 is already idempotent).

## Non-goals

- Routing alerts (Prometheus, paging, email): CT-038 consumes the gauge and ERROR log.
- A "run now" button or admin screen.
- Changing the retention windows or what gets deleted (CT-032).
- Retrying within a run or capping retries per case.

## Anti-goals

- Deletion starting in an environment before anyone chose it.
- A preview that disagrees with what the run then deletes.
- Sensitive values (details, report names, storage keys) in the preview response, logs or metrics.

## Approaches considered

1. **Shared "what's due" query (chosen).** One native query reuses CT-032's `RETENTION_ELIGIBLE` predicate and
   returns, per due case, the reason and counts. Preview endpoint returns it; preview-mode run counts and logs it;
   real run passes the ids to CT-032's cleaner, which re-checks each under a row lock. Same rules, no locks.
2. **Preview inside the cleaner with rollback.** Most faithful, but each button press locks live case rows and
   must suppress audit writes and storage deletes. Rejected.
3. **Button starts an async preview run; results read later.** Needs stored preview results. Rejected.

## Design

### Setting

`crowdtrace.retention.mode`: `OFF` | `DRY_RUN` | `DELETE`. Default `DRY_RUN` in every profile, so no environment
deletes until someone sets `DELETE` after previewing (my call). `crowdtrace.retention.cron` defaults to
`0 30 3 * * *` (03:30 daily, UTC as the server runs). `OFF` skips the job entirely. The preview endpoint works in
every mode.

### What's due (shared)

`CaseRetentionService.preview()` returns `RetentionPreview`:
- `cutoffs` (resolvedBefore, takenDownBefore, rejectedBefore) used,
- `cases`: list of `{caseId, reason (RESOLVED | TAKEN_DOWN | REJECTED), dueSince, hasDetails, reportFiles}` ordered
  by caseId, where `dueSince` is the timestamp that started the window (`resolved_at`, `taken_down_at`, or the
  rejecting review's `created_at`) and `reportFiles` counts live REPORT files,
- `pendingObjectRemovals`: REPORT files already marked deleted whose storage object is not yet removed.

The case query is built from `CaseRecordRepository.RETENTION_ELIGIBLE`, so the preview and the run apply the same
rules. The preview is a snapshot of what is due now: a later run uses later cutoffs (more cases may be due) and
skips any case reopened or restored in between (counted as `skipped`). No case content beyond the id is returned.

### Scheduled job

`RetentionJob` (casefile internal) runs on the cron:
- The job owns the run: it generates the run id, puts it in the MDC (restored afterwards) and passes it to the
  service, so every log line, audit row and failure report carries it, including a run that throws part-way.
  The service keeps running counts the job can read when an exception escapes.
- Takes a Postgres advisory lock on its own connection (same mechanics as `NotificationRetryJob`); if held, skip
  with a DEBUG log. Unlike that job, failing to get a connection or the lock is a run failure (ERROR log and a FAILED row),
  not a WARN.
- `DRY_RUN`: calls `preview()`, logs one INFO line with run id, counts by reason and pending removals; records the
  `would_clean` counter. Nothing else.
- `DELETE`: calls `deleteExpiredSensitiveData()` (CT-032), records the counters, logs one INFO summary line.
- Any per-case or per-object failure, or an exception escaping the run (e.g. database down), logs ERROR
  `Retention run failed` with run id and counts so far.
- At the end of every run that got the lock, the job inserts one `retention_runs` row in its own transaction
  (below). If the database is down that insert fails too; the ERROR log still stands, and CT-038's database
  health check covers that case.

### Run record (V32)

`retention_runs`: `run_id UUID PRIMARY KEY`, `mode` (`DRY_RUN` | `DELETE`), `started_at`, `finished_at`,
`scanned`, `cleaned`, `skipped`, `failed`, `objects_deleted`, `objects_failed` (DRY_RUN rows hold the would-clean
count in `scanned` and zeros elsewhere), `outcome` (`SUCCEEDED` | `FAILED`). Inserted once per run, never updated
or deleted. Index on `(mode, finished_at DESC)`. Any instance can answer "how did the last run go?" from it, and
CT-035 can list run history from it later.

`RetentionRunResult` gains `skipped` (= scanned − cleaned − failed: due at selection, not due under the lock).

### Metrics (Micrometer, registered against the app's `MeterRegistry`)

| Meter | Type | Tags |
|---|---|---|
| `retention.cases` | counter | `outcome` = scanned, cleaned, skipped, failed, would_clean |
| `retention.objects` | counter | `outcome` = deleted, failed |
| `retention.last_run.failed` | gauge | — 1 if the latest DELETE row is FAILED, else 0 |
| `retention.last_run.success_timestamp` | gauge | — epoch seconds of the latest SUCCEEDED DELETE row |

Counters are per instance and summed by whatever scrapes them. The two gauges are read from `retention_runs` on
each scrape, so every instance reports the same cluster-wide state and a restart loses nothing. DRY_RUN rows
never affect them, so a successful preview run cannot hide a failed deletion.

Not exposed over HTTP yet (only `health` is); CT-038 decides exposure.

### Preview endpoint

`GET /api/v1/admin/retention/preview`, `@RequiresSuperAdmin`, returns `ApiResponse<RetentionPreviewResponse>`
with the fields above plus totals per reason and the current `mode`. Not audited: it reads ids and counts only,
no sensitive values. OpenAPI documented like the other admin endpoints.

### Docs

- `docs/tasks/phase_6_privacy.md`: CT-033 no longer depends on CT-038; alert routing moves to CT-038.
- Changelog entry; `docs/privacy/policy-references.md` retention row points at CT-033 code and tests.

## Left to the builder

- Class and DTO names, package placement inside `casefile`, and whether the preview mapper lives in the controller.
- Test shape, as long as it proves: schedule lock skip, DRY_RUN deletes nothing and matches what DELETE then
  cleans, OFF does nothing, counters per outcome, failure gauge and ERROR log on case failure, object failure and
  escaped exception, a run row per run, gauges read from the latest DELETE row (a DRY_RUN row does not reset them), endpoint 403 for moderators and 200 for Super Admins, and no
  sensitive values in the response.
