# Retention: switching on, failures and recovery

The retention job runs daily at 03:30 server time. It deletes the sensitive details and report files of cases whose
retention window has passed (CT-032/CT-033). `CROWDTRACE_RETENTION_MODE` sets what it does:

| Mode | Effect |
|---|---|
| `DRY_RUN` (default) | Counts what is due, deletes nothing, records a `DRY_RUN` row in `retention_runs`. |
| `DELETE` | Deletes. The Retention failed and Retention stale alerts apply only in this mode. |
| `OFF` | Nothing runs. Use it only to stop deletions during an investigation. |

## Switching to DELETE

1. Let `DRY_RUN` run for at least a week after launch.
2. As a Super Admin, call `GET /api/v1/admin/retention/preview` (with your sign-in token) and check that the
   listed cases and reasons are what policy says should be cleaned. `pendingObjectRemovals` is the number of
   files still to be removed from S3.
3. Make sure a backup from the last 24 hours exists (`deploy-and-rollback.md` lists them).
4. Set `CROWDTRACE_RETENTION_MODE=DELETE` in `.env`, then `ops/production/compose.sh up -d app`.
5. The next morning, Grafana's "Retention last success" is recent and "Retention last run failed" is 0.

## Retention failed

One or more cases or files failed in the latest DELETE run. Failed items are retried by the next run (deleting
is idempotent), so one failure needs a cause, not a manual cleanup.

1. Find the run: `ops/production/compose.sh logs --since 26h app | grep 'Retention run failed'` gives the run id
   and counts. Its row: `ops/production/compose.sh exec postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"
   -c "SELECT * FROM retention_runs ORDER BY seq DESC LIMIT 5"'`.
2. `objects_failed > 0` with case failures at 0 usually means S3: check the S3 down alert and the case-files IAM
   key (`s3:DeleteObject`).
3. A run that failed outright (database down, lock connection failed) has every count at 0 or partial; fix the
   database first (`incident.md`).
4. Once fixed, wait for the next 03:30 run (there is no manual trigger). The alert clears when a DELETE run
   succeeds.

`retention_runs` is append-only: a failed run stays in history and is never edited.

## Retention stale

No successful DELETE run for over 26 hours. Either the job is not running (app down at 03:30, or the mode was
changed) or every run fails (see above).

1. `ops/production/compose.sh exec app env | grep RETENTION` shows the mode the app actually has.
2. The latest rows in `retention_runs` (query above): none recent means the job did not run; check that the app
   was up at 03:30 (`ops/production/compose.sh ps`, uptime in Grafana).

## After a database restore

A restore can bring back rows for files that a later run already deleted from S3. The next DELETE run cleans
those cases again; nothing else is needed. See `deploy-and-rollback.md`.

## Stopping deletions in an emergency

Set `CROWDTRACE_RETENTION_MODE=OFF` (or `DRY_RUN`) and `ops/production/compose.sh up -d app`. Data already deleted
cannot be brought back from the app; only a database restore brings back database rows, and S3 files are gone.
