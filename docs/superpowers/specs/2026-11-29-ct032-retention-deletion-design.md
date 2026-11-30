# CT-032 — Retention eligibility and sensitive-data deletion (design)

**Status:** approved in conversation 2026-11-29. Task: `docs/tasks/phase_6_privacy.md` § CT-032.

## Intent

Ghana's Data Protection Act expects personal data to be kept no longer than its purpose needs. CrowdTrace holds
two kinds of sensitive data per case: the sensitive profile (`case_sensitive_details`: reporter relationship,
medical conditions, known associates, vehicle, social handles) and the police report files (`case_files`,
purpose `REPORT`, always private). Once a case no longer needs them, they are deleted. The public case record,
public photos, comments and the audit history stay: the platform keeps a public-interest archive.

## Rules (decided by Edem)

| Case | Sensitive data deleted |
|---|---|
| Resolved: found safe, found deceased, closed (`review_status = APPROVED`) | 12 months after `resolved_at` |
| Taken down (`review_status = TAKEN_DOWN`) | 12 months after `taken_down_at` (an admin may restore it, so it gets the long window) |
| Rejected (`review_status = REJECTED`, terminal) | 7 days after the rejection (`case_reviews.created_at` of its `REJECTED` row) |
| Missing, submitted, under review | Never: the case is active |

`resolved_at` is set when a case first leaves `MISSING` and survives later moves between outcomes; reopening to
`MISSING` clears it, which makes the case ineligible again. A case reopened or restored after deletion carries on
without its sensitive data; that is accepted.

## Goals

- Only eligible cases are cleaned; active, recent and reopened cases are skipped.
- Public fields, case/review status, photos, comments and audit history are untouched.
- Report objects are removed from storage and their rows marked `deleted_at`.
- Each cleaned case is audited with the case, what was removed, the time and the run identity; never the values.
- Re-running is safe: a cleaned case is never touched again; a half-finished case finishes on the next run.

## Non-goals

- Scheduling, dry-run, metrics, retries and alerting: CT-033.
- The case archive section (manual archive/unarchive, any case, comments still open): a separate task after CT-032.
- Abandoned pre-consent uploads (`case_files` with no case): separate follow-up.
- Showing "details removed" in API responses: sensitive details are already nullable in the reporter and admin
  views; no response shape changes.

## Approaches

1. **Delete the sensitive row and report objects, stamp the case (chosen).** Hard delete is what the law asks for;
   a stamp on the case makes "already cleaned" a cheap, indexed check.
2. Null the sensitive columns and keep the row. Needs loosening `reporter_relationship NOT NULL` and leaves an
   empty shell; no benefit.
3. Flag as deleted but keep the data. Defeats the purpose.

## Design

**Schema (V31).** `cases.sensitive_data_deleted_at TIMESTAMP NULL`; `case_files.storage_deleted_at TIMESTAMP NULL`
(the object has been removed from storage). No other schema change.

**API (casefile module).** `CaseRetentionService.deleteExpiredSensitiveData(): RetentionRunResult`
(`runId`, `scanned`, `cleaned`, `failed`, `objectsDeleted`, `objectsFailed`). CT-033's scheduled job calls it.

**Order: database first, storage second.** The logical deletion (rows, stamp, audit) commits before any storage
object is touched. The database therefore never points at a missing object: signed links are only issued for
files with `deleted_at IS NULL`, and a case reopened or restored after the commit has already lost its data
cleanly and audibly. Storage I/O never runs inside a database transaction.

**Run.**
1. Generate a run id (UUID). Save any existing MDC `correlationId`, set the run id, and restore the previous value
   (or remove it) in `finally`, so every audit row of the run carries it in `audit_events.correlation_id` and a
   reused scheduler thread does not leak it.
2. Select eligible case ids with one native query (the rules table, `sensitive_data_deleted_at IS NULL`),
   cutoffs computed from the injected `Clock`: `now − 12 months`, `now − 7 days`.
3. For each id, call the per-case cleaner (a separate bean, so its proxy applies) in its own
   `REQUIRES_NEW, rollbackFor = Exception.class` transaction. A failure is logged (case id and exception type
   only), counted, and the loop continues.
4. Storage sweep: every `REPORT` file with `deleted_at IS NOT NULL AND storage_deleted_at IS NULL`, regardless of
   the case's current eligibility (this picks up leftovers from earlier runs). For each: `FileStorage.delete(key)`,
   then set `storage_deleted_at` in a short transaction. A failure is logged, counted and retried next run.

**Per case (one transaction).**
1. Load the case `FOR UPDATE` (existing pessimistic lock) and re-check, under the lock, both
   `sensitive_data_deleted_at IS NULL` and the status-specific clock. Whoever takes the lock first wins: if a
   reopen/restore commits first the case is skipped; if the cleaner commits first the waiting lifecycle call fails
   its `@Version` check and the admin retries against the cleaned case.
2. Set `deleted_at` on each `REPORT` file with `deleted_at IS NULL`.
3. Delete the `case_sensitive_details` row if present.
4. Set `cases.sensitive_data_deleted_at`.
5. Audit, actor `SYSTEM`:
   - new action `RETENTION.CASE_FILE_DELETED` (`RETENTION_CASE_FILE_DELETED`), target `CASE_FILE`, metadata
     `caseId: ID`, one per file;
   - existing `RETENTION.CASE_SENSITIVE_DATA_PURGED`, target `CASE`, metadata `filesDeleted: COUNT` (unchanged)
     plus new `detailsDeleted: FLAG`.
   Audit counts are logical deletions; physical object removal is tracked by `storage_deleted_at` and the run
   result, not the audit log.

**Failure and retry.** A failure before commit rolls back everything for that case (no stamp, no audit, no
`deleted_at`), and storage has not been touched, so the next run simply retries. A storage failure after commit
leaves `storage_deleted_at` null and the sweep retries it; deleting an already-missing object is a no-op in S3
and in memory.

**Docs.** Product spec §7.1 gains the rejected and taken-down windows; `docs/privacy/policy-references.md`
retention row points at the code and tests; CT-033's task text is unchanged.

## Tests

- Eligibility boundaries: resolved 12 months ± 1 minute; taken down 12 months ± 1 minute; rejected 7 days
  ± 1 minute; missing, submitted, under review, reopened-to-missing all skipped.
- Field preservation: the `cases` row (bar the stamp and version), photos and their objects, comments untouched.
- Storage: report objects gone, rows `deleted_at` and `storage_deleted_at` set.
- Partial failure: a database failure for one case → that case unchanged, no audit, others cleaned. A storage
  failure (a real checked `IOException`) after commit → case stamped and audited, `storage_deleted_at` null; the
  next run removes the object and audits nothing new.
- Race: a case reopened (or a taken-down case restored) after selection is skipped under the lock.
- Idempotency: second run cleans nothing and writes no audit.
- Audit: system actor, run id in `correlation_id`, metadata exact types (`Long`, `Integer`, `Boolean`), no values;
  MDC restored after the run, including when selection throws.

## Left to the builder

Package layout inside `casefile.internal`, the batch query shape, and test fixtures.
