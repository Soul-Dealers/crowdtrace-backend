# CT-036: Privacy-safe aggregate analytics

## Why

Moderators and Super Admins need to know how the platform is doing, and much of that is reporting ("how did we do
last month?", "is review getting faster?"). Today the numbers exist only as rows spread over six tables. The
product spec's success metrics (§9) name the ones that matter: review completion and approval rate, median review
time, reports per 100 comments, moderation response time, removal rate, and whether retention jobs succeed.

## Goals

1. `GET /api/v1/admin/analytics/overview`: totals for a chosen date range, plus each count split into time
   buckets across that range (a trend), optionally narrowed to one region.
2. `/admin/analytics` web page: range and region controls, stat tiles, and a small trend chart per section.
3. Every number is computed by an aggregate query in the database. No query loads rows to count them in Java.
4. The payload carries only counts, durations, rates and bucket dates.

## Non-goals and anti-goals

- No breakdown by region, age or gender in one response (option C). A single-region **filter** is in scope.
- No CSV export, saved reports, comparisons to a previous period or scheduled emails.
- No "active users": nothing records logins, and adding tracking is out of scope.
- No precomputed rollup table or nightly job (option 3). Live queries are fast enough at pilot volume.
- No small-count suppression. Readers are moderators who can already list every case by region in All Cases, so
  hiding "<5" protects nothing from them. Whoever writes an external report chooses what to share.
- Anti-goal: any name, description, location, contact number, reporter or author identity, file metadata, comment
  text, report details or notes in the payload, even inside an error.
- Reading analytics is not audited (like reading the audit log; it is a read-only aggregate page).

## Approaches considered

1. **Per-module aggregate queries, assembled by a small analytics service (chosen).** Each module exposes one
   aggregate method on its public API for its own tables. `operations` calls them and builds the response. Keeps
   the modulith boundary (`CrowdtraceModulesTest`); costs about five small query methods.
2. One analytics class with raw SQL across every table. Least code, but couples analytics to every module's
   schema and bypasses the module rule in `REVIEW.md`.
3. Nightly rollup table. Instant at any scale, but up to a day stale, plus a job, a table and a backfill. Not
   needed at pilot volume; can be added later behind the same endpoint.

Edem picked 1.

## Decided

### Who

`@RequiresModerator` (MODERATOR and SUPER_ADMIN). Registered users get 403, anonymous 401.

### Request

`GET /api/v1/admin/analytics/overview`

| Parameter | Meaning |
|---|---|
| `from`, `to` | timestamps (UTC), `from` inclusive, `to` exclusive. Default: the last 30 days ending now. `from < to`, range at most 732 days, else 400 ProblemDetail. |
| `region` | optional, one of the 16 `GhanaRegion` values; unknown value → 400. |

Bucket size follows the range: up to 31 days → `DAY`, up to 26 weeks → `WEEK` (Monday start), longer → `MONTH`.
Buckets are UTC (Ghana is UTC+0, so they match local days). The first and last buckets are clipped to the range.
Buckets with no data are present with zeros (filled in Java from the bucket list, not by extra queries).

### Response

```json
{
  "from": "...", "to": "...", "region": "ASHANTI" | null, "bucket": "DAY" | "WEEK" | "MONTH",
  "generatedAt": "...",
  "cases": {
    "submitted": 0, "approved": 0, "rejected": 0,
    "approvalRate": 0.0 | null,               // approved / (approved + rejected) decided in range; null if none
    "medianReviewSeconds": 0 | null,          // first decision time - submitted_at, for first decisions in range
    "p90ReviewSeconds": 0 | null,
    "resolved": 0,                            // CASE.STATUS_CHANGED audit events to FOUND_SAFE/FOUND_DECEASED in range
    "takenDown": 0,                           // CASE.TAKEN_DOWN audit events in range
    "now": { "pendingReview": 0, "live": 0, "resolved": 0, "closed": 0, "takenDown": 0, "rejected": 0 }
  },
  "community": {
    "comments": 0, "reports": 0,
    "reportsPer100Comments": 0.0 | null,      // null when comments = 0
    "removed": 0,                             // comments with removed_at in range
    "reportsResolved": 0,
    "medianModerationResponseSeconds": 0 | null, // resolved_at - created_at, reports resolved in range
    "openReportsNow": 0,
    "follows": 0,                             // follows created in range and still active (unfollow deletes the row)
    "followsNow": 0
  },
  "notifications": {
    "inApp": 0, "inAppRead": 0,               // created in range; of those, read
    "statusEmailsSent": 0,                    // reporter_status_emails.sent_at in range; all regions
    "deliveriesFailed": 0,                    // notification-listener publications now FAILED; all regions, ignores range
    "deliveriesPending": 0                    // notification-listener publications incomplete > 15 min; all regions, ignores range
  },
  "retention": {                              // all regions
    "runs": 0, "succeeded": 0, "failed": 0,  // DELETE runs only, finished_at in range
    "casesCleaned": 0, "casesFailed": 0, "objectsDeleted": 0, "objectsFailed": 0,
    "lastRun": { "finishedAt": "...", "outcome": "SUCCEEDED" } | null  // latest DELETE run ever, not range
  },
  "series": [
    { "start": "...", "submitted": 0, "approved": 0, "rejected": 0, "resolved": 0,
      "takenDown": 0, "comments": 0, "reports": 0, "removed": 0, "follows": 0 }
  ]
}
```

Every field is documented in the OpenAPI snapshot with its nullability; web types are regenerated
(`pnpm api:types`). `notifications.statusEmailsSent`, `notifications.deliveries*` and `retention` ignore `region`;
the OpenAPI descriptions say so and the page labels them "All regions".

### Definitions (what each count means)

- An event is counted in the range when its own timestamp is in `[from, to)`: submission `submitted_at`,
  approval `approved_at`, rejection `case_reviews.created_at` with `decision = 'REJECTED'`, resolution and
  takedown from `audit_events.occurred_at` (see below), comment `created_at`, report `content_reports.created_at`, removal `comments.removed_at`, follow
  `case_follows.created_at`, notification `notifications.created_at`.
- Review time uses each case's **first** `case_reviews` row (restore goes straight back to `APPROVED` without a
  review, so there is normally one).
- **Resolutions and takedowns come from the audit log, not `cases.resolved_at`.** `resolved_at` is also set on
  direct closure and cleared on reopening (V19, `CaseLifecycleServiceImpl`), so it would both add false resolutions
  and erase real ones. The audit log is append-only: a resolution is a `CASE.STATUS_CHANGED` event whose
  `metadata->>'toStatus'` is `FOUND_SAFE` or `FOUND_DECEASED`; a takedown is a `CASE.TAKEN_DOWN` event. A case
  resolved, reopened and resolved again counts twice; that is two resolutions. The `(action, occurred_at, id)`
  index from CT-035 serves these queries.
- **Follows** are current rows: unfollowing deletes the row, so "follows in range" means follows made in the range
  that are still active. The page labels it "New follows (still following)". Recording unfollows is out of scope.
- **Deliveries.** Completed `event_publication` rows are deleted (`completion-mode: delete`), and the table also
  holds non-notification listeners (duplicate detection). So the page shows what can go wrong, not a success count:
  failed and stuck (incomplete for over 15 minutes) publications whose `listener_id` belongs to the notification
  module, as a current snapshot. Emails actually sent are counted from `reporter_status_emails.sent_at`.
- **Retention** counts `DELETE` runs only; dry runs are previews, not jobs that must succeed. Retention clears
  sensitive data and files; it does not delete cases, so case counts are unaffected.
- `now` counts are a snapshot at request time and ignore `from`/`to` but honour `region`:
  pendingReview = `SUBMITTED` + `UNDER_REVIEW`; live = `APPROVED` and `MISSING`; resolved = `APPROVED` and
  `FOUND_SAFE`/`FOUND_DECEASED`; closed = `APPROVED` and `CLOSED`; takenDown = `TAKEN_DOWN`; rejected = `REJECTED`.
- Medians and p90 use `percentile_cont` in SQL.

### Region filter

Applies to everything tied to a case: cases, reviews, resolutions and takedowns, comments, reports, removals,
follows, in-app notifications. Modules that don't own `cases` filter in their own SQL with a read-only subquery,
the same cross-table read CT-035's audit `caseId` filter uses (it joins `case_files`):

- `case_id IN (SELECT id FROM cases WHERE region = ?)` for reviews, comments, follows, notifications;
- audit events: `target_type = 'CASE' AND target_id IN (SELECT id FROM cases WHERE region = ?)`;
- reports have no `case_id`: `comment_id IN (SELECT c.id FROM comments c JOIN cases k ON k.id = c.case_id WHERE
  k.region = ?)`.

No Java type crosses a module boundary for this; `CrowdtraceModulesTest` is unaffected. It does not apply to
status emails, deliveries or retention runs; those are labelled "All regions".

### Where the code goes

- `casefile`: submitted/approved/resolved counts, the `now` snapshot, and retention-run counts (it owns
  `retention_runs`).
- `governance`: rejections, review time, resolutions and takedowns (audit log), report counts, moderation
  response, open reports.
- `community`: comments, removals, follows.
- `notification`: in-app counts, status emails sent, failed/stuck deliveries.
- `operations`: `AnalyticsController`, `AnalyticsService` (validates the range, picks the bucket, calls the five
  module APIs, fills empty buckets, builds the response), the response records.

Each module method takes `(from, to, bucket, region)` and returns a small immutable record of totals plus a
per-bucket map. One or two statements per module; the whole request is a fixed number of statements no matter
how many rows exist. Read-only transactions, `JdbcTemplate` or JPQL aggregate projections.

### Web

- `/admin/analytics`, side nav "Analytics" for moderators and up.
- Controls: range presets (Last 7 days, Last 30 days, Last 90 days, This quarter, Custom from/to) and a region
  select ("All regions" + 16). Both live in the URL query string so a view can be bookmarked.
- Sections: Cases, Community, Notifications, Retention. Each has stat tiles; Cases and Community each get one
  small bar/line chart of their series. Charts are plain SVG; no chart dependency is added.
- Durations shown as hours/days; rates as percentages; nulls shown as "—".
- Backend call in `lib/api/client.ts` (typed `openapi-fetch`).

```
Analytics                         [Last 30 days ▾] [All regions ▾]
Cases
  Submitted 142  Approved 118  Rejected 9  Approval 93%  Median review 6h  p90 1d 4h
  Now: Pending 7 · Live 96 · Resolved 31 · Closed 4 · Taken down 2
  ▁▂▃▅▃▂▆▇▅▃ (submitted / approved per day)
Community
  Comments 830  Reports 41 (4.9 / 100)  Removed 12  Median response 3h  Open now 2
  Follows 210 (1,402 now)
Notifications              Retention (all regions)
  In-app 1,920 · 64% read     Runs 30 · 30 ok · 0 failed · last run 05 Dec 02:00 ✓
  Status emails 88 · 3 failed · 0 stuck (all regions)
```

## Tests

- **Correctness (real PostgreSQL, `TestPostgres`):** seed known rows on both sides of `from`/`to` and in two
  regions; assert every total, each median/p90, bucket boundaries (DAY/WEEK/MONTH, clipped edges, empty buckets
  are zeros), and that the region filter narrows case-linked metrics (reports through their comment) but not
  emails, deliveries or retention. Resolve → reopen → resolve counts two resolutions; direct closure counts none;
  dry runs and non-notification listeners are not counted.
- **Authorization:** anonymous 401, registered user 403, moderator and super admin 200.
- **Payload redaction:** seed cases/comments/reports with distinctive marker strings in every free-text and
  identity field; assert none appears in the response body, and that the JSON contains only the documented keys.
- **Query efficiency:** the number of SQL statements per request is the same with 10 and with 1,000 seeded rows;
  run `EXPLAIN` on the date-range queries over seeded data and add indexes (one migration) only where a query
  scans a whole table.
- **Validation:** `from >= to`, range > 732 days, unknown region → 400 ProblemDetail.
- **Web:** unit test for range presets/URL state; Playwright E2E: a moderator opens Analytics, changes the range
  and region, sees the numbers change.

## Left to the builder

- Record names and package layout inside each module.
- JPQL vs `JdbcTemplate` per query.
- Exact SVG chart styling, within the existing admin page look.
- Which indexes, if any, after the `EXPLAIN` check.
