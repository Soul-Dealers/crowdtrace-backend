## Unreleased

- Super Admins can open a user from the Users page: `GET /api/v1/admin/users/{id}` returns the account, its badge and
  its verification requests. The page links to the cases they reported and their audit history.

- Verification requests take an uploaded badge photo or certificate (PDF, JPEG or PNG, private) instead of typed text:
  `evidenceFileId` replaces `evidenceReference` in `POST /api/v1/verification-requests`. Moderators open it through
  `GET /api/v1/admin/verification-requests/{id}/evidence/url`, audited as `VERIFICATION.EVIDENCE_VIEWED`. Older
  requests and direct grants keep written evidence, so `evidenceReference` can be null in responses. V42.

- Files chosen on the case form and the verification form are listed and can be removed or added to before sending.

- Case views: public case pages count how often they are opened (`POST /api/public/cases/{caseId}/views`, once per
  browser per day, 300 an hour per address) and show it like Twitter does. `viewCount` is added to the public case and
  its summaries. V40 adds `case_views`, which holds a total only, never who viewed. Not shown on deceased notices.

- Fixed: two sign-ins by one account in the same second shared a token, so logging out of one ended the other.

- CI is split into `Backend` (test, build, verify, deploy) and `Frontend` (lint, typecheck, test, build, deploy). Pushes
  to `main` now also deploy the API to the shared server (`docs/runbooks/shared-host.md`).

- Signing in now lasts 30 days instead of 15 minutes (ADR-002 amended). Logging out, a password reset or a
  deactivated account still ends it at once.

- Sighting results: senders now see whether a sighting helped, with an optional fixed reason when it did not, and are
  notified when it is checked. New `GET /api/user/sightings` and the Your Sightings page. While the family hides
  sighting areas, senders see only "Checked". Moderators see an unnamed sender's track record. V39 adds
  `sightings.reason`. The API change widens the own-sighting state and notification-type response enums.

- CT-041 (sightings): anyone signed in can report a sighting on a missing case (`POST /api/user/cases/{caseId}/sightings`:
  date from the case's last-seen date to today in Accra, area, details, up to 3 private photos, 10 an hour). The
  sender sees only "Received" or "Checked" (`GET /api/user/cases/{caseId}/sightings/mine`). The family and moderators read every
  sighting of the case, mark each `CREDIBLE` (with a public area of up to 60 characters) or `NOT_CREDIBLE`, and can
  hide areas on the public page (`sighting-settings`); the latest mark wins and each is audited. A moderator who
  changes the family's verdict notifies the family. `GET /api/v1/admin/sightings` is the moderator queue of unchecked
  sightings. `GET /api/public/cases/{caseId}/sightings` returns 14 daily counts of credible sightings and up to 10 of
  them from the same 14 days, newest first, never the sender or their text. Sightings freeze when the case is not
  public or not missing: no sending, marking or public display, still readable by the family and moderators. Sighting
  photos (`SIGHTING_PHOTO`, private) are served only as short-lived signed links to the family and moderators, never
  by the public photo endpoint, and are purged with the case's sensitive data. V36 adds the tables. Web: a
  Sightings panel and send form on the case page, a Sightings section on the family's case page, and an admin
  Sightings page. The API change widens the file-purpose and notification-type response enums.

- CT-040 (home page and case page): `GET /api/public/home` returns four sections with no case in two of them:
  up to 4 cases featured by a Super Admin, the 6 most recently missing, 6 "still missing" cases from a daily (UTC)
  rotation that puts the longest-waiting cases first (never-rotated, then oldest last turn, then oldest approval),
  and the 4 most recently found safe, plus exact open and found-safe counts. The rotation is picked by the day's
  first request and stored (`home_rotation_days` claims the day, so simultaneous first requests store one set);
  members that stop being open drop out until the next day. `PUT`/`DELETE /api/v1/admin/cases/{id}/feature`
  (Super Admin) feature a case for 7 days or renew it (keeps its place, allowed when all 4 slots are full) and
  unfeature it; a fifth feature is refused naming the holders. Each grant is a `case_features` row; resolving,
  closing or taking down a case ends its feature in the same transaction, so reopening or restoring never brings it
  back. Audit events `CASE.FEATURED`, `CASE.FEATURE_RENEWED` and `CASE.UNFEATURED` reference the grant by
  `featureId`, which holds the reason and expiry (CT-020 D6 keeps free text out of audit). The admin case detail
  carries `feature`. V35 adds the tables and partial indexes; query-plan tests pin that no home query reads a whole
  table. Web: the home page shows the sections with photo-led cards ("Missing N days", no ticking clock) and exact
  counts; the case page has a wider photo, the discussion straight under the header (`?tab=discussion` scrolls to
  it), and Profile in the side panel with a link to the community rules; the admin case page has feature controls.

- CT-037 (API contract): every response the test suite sees is now validated against the published OpenAPI 3.1
  document, which was corrected to match: nullable fields list `null`, timestamps are documented as UTC without an
  offset (`local-date-time`), every success-body property is required (Jackson always writes it), and missing
  success, 302 `Location`, 413 and 500 responses are documented. `docs/api/openapi.json` is a committed snapshot;
  the `API contract` PR check runs oasdiff against the target branch and fails breaking changes unless the PR has
  the `api-breaking-approved` label. `docs/api/frontend-integration.md` covers auth, roles, errors, paging,
  versions and 409s, uploads, public vs private fields and data formats; `docs/api/` (Scalar reference, guide,
  `llms.txt`) is published to GitHub Pages from `dev`.
- CT-035 (admin cases and audit): `GET /api/v1/admin/cases` (moderators and up) lists every case in any state,
  keyset-paged by submitted, published, resolved, closed, last-updated or last-seen date in either direction, with
  combinable filters (review state, outcome, region, gender, minor, duplicate, age range, a range on each date, case
  id or name search of 3+ characters). Rows carry no reporter identity or free text; `reporterEmail` search is
  Super Admin only. `GET /api/v1/admin/audit-events` (Super Admin) searches the append-only audit log newest first
  by action, actor email or SYSTEM, role, target, a case's whole history (`caseId`, including its files) and date,
  marking corrected events; `/actions` lists every recordable action. V33 adds the sort indexes, and query-plan
  tests on 20k cases / 50k events pin that no filter reads a whole table. Web: `/admin/cases` (All Cases) and
  `/admin/audit` (Audit Log) with filters kept in the URL, a History link on the case page, and the users page
  opening with `?q=`. Corrections stay outside the app: a wrong case is taken down and resubmitted.
- CT-038 (part 2 of 2, production stack and runbooks): `ops/production/` runs the app on one server with
  Postgres (not published), Caddy (automatic HTTPS, only `/api/*` reaches the app), nightly `pg_dump` backups to a
  separate S3 bucket with a Healthchecks.io ping, and the part 1 monitoring stack. The app trusts
  `X-Forwarded-For` only from Caddy's fixed address, so IP rate limits see real clients. `make-super-admin.sh`
  creates the first Super Admin with an audit event and signs that account out; `restore.sh` restores a backup.
  The prod profile now maps `JWT_SECRET` and `OTP_HMAC_SECRET`. Runbooks in `docs/runbooks/` cover launch,
  deploy and rollback, incidents, retention recovery, moderators and every environment variable;
  `ops/production/smoke.sh` (CI job `production-smoke`) boots the stack and proves the steps they rely on.
- CT-038 (part 1 of 2, observability): `/actuator/prometheus` serves Prometheus metrics only to Basic
  `prometheus:<MONITORING_SCRAPE_TOKEN>` (constant-time check; Spring Security enforces a scrape-only authority on
  that path, so encoded path variants cannot skip it and the token is not a login elsewhere) and refuses every
  request when no token is set. Scheduled jobs get a pool of 4 threads; the public
  liveness and readiness probes are unchanged. A sampler (every 30 s, 5 s timeout per check, never on the scrape
  path) publishes `crowdtrace.dependency.up{dependency=db|s3}` and `crowdtrace.monitoring.sampled_at`; the new `s3`
  health check does HeadBucket (needs `s3:ListBucket`). Retention gauges are now sampled the same way and refreshed
  after each run, and `crowdtrace.retention.mode{mode}` shows the configured mode. Email sends are counted as
  `crowdtrace.email.sends{outcome=sent|failed}`; request latency has histogram buckets. `ops/monitoring/` adds a
  Docker Compose overlay with Prometheus (30-day retention, no published port) and Grafana (127.0.0.1:3001, SSH
  tunnel), a provisioned overview dashboard, alert rules (app down, database down, S3 down, email failing, server
  errors, notifications exhausted, retention failed or stale while deleting, monitoring stale, watchdog), email
  alerts through Resend SMTP, and Healthchecks.io webhooks for the watchdog heartbeat and email failures.
  `ops/monitoring/smoke.sh` (CI job `monitoring-smoke`) starts the stack and proves scraping, provisioning and that
  stopping Postgres raises "Database down". `LogRedactionTest` runs signup, OTP, login, password reset and case
  submission with DEBUG logging and asserts no email, password, code, JWT or sensitive detail is logged.
  Runbooks are part 2.

- CT-033: retention cleanup runs daily at 03:30 (`crowdtrace.retention.cron`) on one instance at a time, under a
  Postgres advisory lock. `crowdtrace.retention.mode` (env `CROWDTRACE_RETENTION_MODE`) is `OFF`, `DRY_RUN` or
  `DELETE` and defaults to `DRY_RUN` everywhere: no environment deletes until someone sets `DELETE`. Super Admins
  check what is due with `GET /api/v1/admin/retention/preview` (mode, cutoffs, totals per reason, each due case's
  id, reason, window start, whether details exist and live report count, plus report objects still to remove);
  ids and counts only, not audited. Each run gets a run id that is the correlation id of its logs and audit rows,
  and inserts one `retention_runs` row (V32; append-only, enforced by trigger like `audit_events`) with its counts
  and outcome. If the advisory lock cannot be released, its pooled connection is evicted so the lock dies with it. A failed case or object, or an
  exception escaping the run (including no database connection for the lock), logs ERROR `Retention run failed`
  with the run id and counts so far and records the run FAILED; failed items retry on the next run. Meters:
  `retention.cases{outcome}`, `retention.objects{outcome}`, and gauges `retention.last_run.failed` and
  `retention.last_run.success_timestamp`, read from the latest DELETE row so every instance agrees (DRY_RUN rows
  never move them). Nothing is exposed over HTTP yet; CT-038 routes these to alerts.
  `CaseRetentionService.deleteExpiredSensitiveData` now takes caller-owned `RetentionRunCounts` instead of
  returning `RetentionRunResult`.

- CT-032: retention deletion of sensitive case data. `CaseRetentionService.deleteExpiredSensitiveData()`
  cleans cases that are APPROVED and resolved (found safe, deceased, closed) 12 months ago, TAKEN_DOWN 12 months
  after `taken_down_at`, or REJECTED 7 days after the rejecting review. Missing, submitted and under-review cases
  are never touched. Per case, in its own transaction under a row lock with eligibility re-checked: the
  sensitive-details row is deleted, live REPORT files are marked deleted, `cases.sensitive_data_deleted_at` is
  stamped, and `RETENTION.CASE_FILE_DELETED` (per file) plus `RETENTION.CASE_SENSITIVE_DATA_PURGED` are
  audited. Public identity, status, history, photos and comments stay. Storage objects are removed after the
  database commit by a sweep that stamps `case_files.storage_deleted_at`, so a failed object delete is retried
  on the next run. Runs are idempotent and carry a run id in the log MDC. Migration V31 adds both markers.
  Scheduling, dry-run, metrics and alerts are CT-033.

- CT-022 (part): `GET /api/public/cases/{caseId}` now returns `photoIds`, the case's live PUBLIC PHOTO file IDs
  oldest first (ties by ID), using the same filter as list thumbnails, so each one resolves through
  `GET /api/public/cases/{caseId}/photos/{fileId}`. Empty array when there are none. The list endpoint is unchanged.
- CT-023: public photo delivery and reviewer file links. `GET /api/public/cases/{caseId}/photos/{fileId}`
  redirects (302, `no-store`) to a five-minute signed URL, but only for a live PUBLIC PHOTO attached to that
  case while it is APPROVED; every other combination (pending, rejected, taken down, report, deleted, another
  case's file) is the same 404. Moderators and super admins call
  `GET /api/v1/admin/review/cases/{id}/files/{fileId}/url` for a one-minute link to any live file on the case;
  each grant appends `CASE_FILE.PRIVATE_ACCESS_GRANTED` (target the file, metadata `caseId`) in the same
  transaction, so no link is returned unless the audit commits. Review evidence now reports
  `accessAvailable: true` when storage can sign. Storage that cannot sign (the in-memory fallback) answers
  503 `FILE_ACCESS_UNAVAILABLE`. Signed responses carry `Cache-Control`: `no-store` for private files and
  `private, max-age=<ttl>` for photos. Photos are stripped at upload, after the client checksum is checked
  against the original bytes: JPEG keeps only image data, quantisation/Huffman tables, ICC profile, Adobe
  colour marker and a thumbnail-free JFIF header; PNG keeps only rendering chunks. Bytes after the end marker
  are dropped. Orientation other than upright is rewritten into a fresh one-tag EXIF block (no GPS, time or
  device fields) so the photo still displays the right way up; pixels are never re-encoded. The stored size and
  checksum are those of the stripped photo. Reports are stored unaltered. Accepted limits: a signed URL is a
  bearer link until it expires, so a takedown stops new links immediately but an issued link keeps working for
  at most its lifetime, and the generated object key is visible inside the signed URL.

- CT-030: S3 storage for case files behind the existing `FileStorage` port. Setting
  `crowdtrace.storage.s3.bucket` activates `S3FileStorage`; without it the in-memory fallback stays, so local
  runs and tests need no credentials. A blank bucket fails startup. One private bucket holds every file under
  generated `reports/<uuid>` / `photos/<uuid>` keys, so client filenames never become paths. Puts send the
  content type and the SHA-256 checksum (hex stored, base64 sent) so S3 rejects corrupted bodies, and use
  `If-None-Match: *` so a key can never be overwritten. Encryption at rest is the bucket default (no per-object
  SSE header), and public access must be blocked on the bucket. The new `SignedFileAccess` port issues presigned
  GET URLs (private files as attachments, photos inline) whose lifetime must be positive and at most
  `max-download-ttl` (default 15 minutes); in-memory storage does not implement it. Signing does not authorize:
  CT-023 must check report permissions and case visibility before asking for a URL. The upload service now
  registers rollback cleanup before the put, so an ambiguous put failure (for example a timeout after S3 stored
  the object) still deletes the object. Tests run against LocalStack 4.4 with signature validation on, because
  MinIO images are no longer published on Docker Hub; `docker compose up localstack` provides the same locally.

- CT-022 (partial): public `GET /api/public/cases/{caseId}` now serves the existing public projection of an
  approved case without authentication; it previously had only a placeholder contract and returned 500.
  Pending, rejected, taken-down and unknown cases share one 404, and deceased cases keep the DECEASED_NOTICE
  redaction. Still open on the ticket: slug lookup, comment/follow summary and a canonical share URL.

- CT-010 follow-up: `GET /api/v1/admin/verification-requests` takes an optional `status` (`PENDING`,
  `APPROVED`, `REJECTED`, `REVOKED`; default `PENDING`, so existing callers are unchanged). `status=APPROVED` lists
  live badges, which is how a Super Admin finds a request to revoke. Unknown values return 400.

- CT-037 (partial): auth endpoints now document typed envelopes. `login` returns `LoginApiResponse`
  (`LoginResponse`: `displayName`, `email`, `role`, `token`); `me` and `profile-settings` return `UserApiResponse`;
  `signup`, `verify-otp` and `logout` return `GenericMessageApiResponse`. Previously they collapsed to the generic
  `ApiResponse`, whose `data` claims to be a `PagedResponse`. Logout no longer lists `Authorization` as a required
  parameter, since `bearerAuth` already documents it. Runtime behaviour is unchanged.

- CT-012 follow-up: `GET /api/user/cases` lists the authenticated reporter's own cases across every review
  outcome, newest submission first, as `ReporterCaseSummaryResponse` (`id`, `fullName`, `reviewStatus`,
  `caseStatus`, `submittedAt`). It exposes the existing `CaseQueryService.listOwnCases`, so client sort is ignored
  and size is clamped to 1–50. No sensitive details or admin-only flags are returned.

- CT-021: public `GET /api/public/cases` searches approved cases ordered by approval time descending, then
  id descending. Filters cover literal case-insensitive names (3–100 characters after trimming), region, gender,
  inclusive age bounds (0–130), case statuses, inclusive last-seen dates, and inclusive approval dates; date
  bounds accept years 0001–9999. Omitted statuses include all four outcomes; an explicitly empty status filter
  is invalid. Forward-only keyset pagination defaults to size 20 and accepts sizes 1–50. Start with
  `/api/public/cases?size=20`; when `hasNext` is true, repeat the same filters with the returned `nextCursor`.
  The response metadata is `content`, `size`, `hasNext`, and `nextCursor`; no count query is run, and no exact
  totals are returned. Cursors are opaque forward-only seek boundaries; page-number navigation is not supported, so clients
  continue using returned cursors. Results are not snapshots.
  Explicit legacy `page` requests return 400. Results retain the 11-field public summary; deceased summaries
  carry `DECEASED_NOTICE`, omit withheld fields, and can retain an eligible thumbnail. A thumbnail is the earliest
  live PUBLIC PHOTO by upload time then id; cases without one have a null value. V20 adds `pg_trgm` with a
  `lower(full_name)` GIN index and non-partial review-status-leading B-tree indexes,
  since Hibernate's bound enum in a generic plan cannot prove a partial-index predicate. Handoffs: CT-022 detail
  reuses `toPublic` and returns 404 for non-approved cases; CT-023 serves `thumbnailPhotoId` only for PUBLIC
  photos of APPROVED cases; CT-024 measures pilot-sized performance.

- CT-018: case lifecycle on approved cases. Reporters (`/api/user/cases/{id}`) read their case with `version`,
  move it from `MISSING` to `FOUND_SAFE`/`FOUND_DECEASED`/`CLOSED`, set a closing statement on a resolved case and
  add photos while it is `APPROVED`. Admins (`/api/v1/admin/cases/{id}`) correct any outcome (including reopening to
  `MISSING`, which clears `resolved_at`, `closed_at` and the statement), set statements, take a case down with a
  private reason and restore it. Admins cannot take down or restore a case they reported (403). Every mutation locks
  the case, checks `expectedCaseVersion`, records its `CASE.*` audit event (new `CASE.RESTORED`) and publishes an
  ids-only `notification` event (`CaseStatusChangedEvent`, `CasePhotosAddedEvent`, `CaseTakenDownEvent`,
  `CaseRestoredEvent`) in one transaction. Photo audits are enforced per file through `LivePhotoAuditor`; a reopen
  that clears a statement is enforced through `ClosingStatementClearer`. `FOUND_DECEASED` public projections carry
  `presentation = DECEASED_NOTICE` and null the last-seen location, physical description, clothing, circumstances
  and contact number. V19 adds `takedown_reason`/`taken_down_by`/`taken_down_at` and checks that each case's
  columns match its review state and outcome. Restore keeps the latest takedown columns; a second takedown overwrites
  them. Nullable OpenAPI 3.1 fields use `type` unions.
  Handoffs: CT-021/022 must use the public mapper (deceased withholding) and keep the `APPROVED` filter; CT-023
  must refuse files of a taken-down case; CT-026 blocks new follows on non-approved cases and keeps follow rows
  across restore; CT-027 consumes the four events (reporter-only for takedown/restore, never the reason); CT-028
  emails the reporter on `CaseStatusChangedEvent`; CT-032 keys retention off `resolved_at`/`closed_at`. Live-case
  field edits and police closing statements remain out of scope.

- CT-017: moderator review queue and decisions under `/api/v1/admin/review/cases` (filtered queue, detail with
  duplicate matches and review history, approve, reject). A decision locks the case, checks state, version and
  report, appends an immutable `case_reviews` row, records `CASE.APPROVED`/`CASE.REJECTED` and publishes
  `CaseReviewDecidedEvent` in one transaction; self-review returns 403; a stale `expectedCaseVersion` or an already-decided case returns 409.
  Attaching files and adding duplicate matches now bump the case version; case timestamps use the UTC clock.
  `AdminCaseResponse` gains `version`. Review detail lists evidence as metadata only (`accessAvailable = false`);
  signed access (CT-023/030) and in-app delivery (CT-027) must land before moderator rollout. Retires the
  `/api/admin/cases/review` and `/decision` OpenAPI placeholders.
- CT-017 (implementation rulings): the casefile port `CaseReviewMutationService.decide` takes `Long` case ids and
  runs the self-review check under the case lock (403, then state, version, report as 409). Submission commits at version 1 (the attach bump); duplicate detection may raise it. Clients must send caseDetails.version. Review detail uses a first-statement `SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY` inside
  `REQUIRES_NEW`, because the DELAYED_ACQUISITION handling mode rejects `@Transactional` isolation. The detail view
  hides the admin `files` field and shows files as evidence.
  Handoff (CT-018/CT-023): any future path that removes or replaces case evidence must lock the case and
  force-increment its version, otherwise the approval report check and the stale-version check stop holding.

- CT-020: added a central transactional audit recorder with a closed action vocabulary, schema-validated metadata,
  per-operation audit enforcement, and database-enforced append-only audit events. Verification approve, reject,
  revoke, and grant are audited; revocation preserves approval attribution and adds `revokedAt` and
  `revocationNotes` to the admin response and OpenAPI contract. Correlation IDs are normalized. Adds
  `spring-boot-starter-aspectj`.
- CT-020 (PR #51 review): `case_reviews` is append-only and `content_reports` only moves `OPEN → RESOLVED`, never
  deleted, with `resolved_at >= created_at`. The audit metadata DB check is an 8 KB backstop behind the app's 4 KB limit.
  `review_source` defaults to `HUMAN`; three unused governance indexes are dropped. Every timestamp default is UTC.

- CT-016: governance schema — human-only case review history with required rejection notes, structured PII-minimized
  audit events with explicit system actors, and attributable comment reports (one open report per user per comment).
  Schema and query tests only; comment FK lands with CT-025.

- CT-014: deterministic normalized-name and last-seen duplicate detection after submission commits,
  directional match metadata without name snapshots, and a review flag on the new case only.
  Configurable validated thresholds, concurrent/idempotent detection and PII-safe failure logging;
  detection failures cannot reject intake. Release committed intake connections before detection
  to prevent connection-pool starvation during concurrent submissions. No new dependencies or admin API changes.

- CT-013: authenticated report/photo uploads with per-user quotas and atomic validated case submission,
  current-version consent, immediate minor priority, safe responses and a non-blocking submitted-case event.
- CT-012: case entities, repositories, and public/reporter/admin projections behind CaseQueryService.
- CT-011: case registry schema (cases, sensitive details, case files, consents) with migration and query tests.

## 2026-09-29 — Add CT-009 authentication and current-user endpoints
- Collapsed the duplicate `/api/auth` controller mapping onto the canonical `/api/v1/auth` prefix and
  extended the canonical-path guard to cover `/me`, `/logout`, and `/profile-settings`.
- Replaced the planned `/api/auth/register`, `/api/auth/login`, and `/api/auth/refresh` OpenAPI
  placeholders with the shipped endpoints, tagged under `Authentication`, and documented every
  unauthenticated auth endpoint as public instead of inheriting the bearer requirement.
- Added the pseudonym-and-badge `PublicUserResponse` projection, carrying the badge type the spec
  lists as a public account field, as the seam other modules render authors through.
- Resolved the badge per verification type from the most recent decision, so a revocation withdraws
  the badge and a rejected second application cannot strip a badge an administrator never revoked.
- Recorded the token lifecycle in ADR-002: short-lived access tokens, logout revocation, and
  credentials-version invalidation, with no refresh token.
- Added MockMvc coverage for registration and the successful-login-resolves-current-user path.

## 2026-09-23 — Add CT-008 role-based method authorization
- Added runtime-retained registered-user, moderator, and Super Admin method authorization annotations.
- Enabled Spring method security, protected user listing for Super Admins, and permitted the public API namespace.
- Added the complete JWT-backed authorization matrix, authority-source, account-lifecycle, and OpenAPI regression coverage.

## 2026-09-13 — Add CT-006 identity persistence
- Replaced the starter user migration with the initial `users` and `verification_requests` schema.
- Kept numeric user IDs and renamed the stored credential column to `password_hash`.
- Added explicit role, account-status, verification-type, and verification-status enums with email,
  role, ownership, and pending-queue repository queries.
- Protected private identity and verification fields from JSON projections and documented the safe
  public display-name-only user response.

## 2026-08-21 — Add Compose-compatible application and Postgres containers
- Replaced the placeholder Dockerfile with a Java 21 multi-stage application image build.
- Added a Compose application service and Postgres service wired through datasource environment credentials.
- Added Docker build-context exclusions and a safe environment example.

## 2026-09-11 — Add health probes and clear foundation test blockers
- Added Actuator liveness/readiness endpoints, with database health included only in readiness.
- Allowed unauthenticated access to the two health probe routes while keeping other routes protected.
- Corrected Modulith module expectations, generic exception test coverage, and the `UserRepository` ID type.
- Added HTTP health endpoint and repository regression tests.

## 2026-09-13 — Add current structured logging safeguards
- Enabled Spring Boot ECS JSON console logging so the existing MDC correlation ID is emitted with log events.
- Removed the current exception-handler paths that emitted raw exception messages and stack traces.
- Added focused tests for structured output, correlation IDs, and exception-detail suppression.
