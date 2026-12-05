# CT-036 Aggregate Analytics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An admin-only `GET /api/v1/admin/analytics/overview` (range totals + bucketed trend + region filter) and an `/admin/analytics` web page.

**Architecture:** Each module exposes one aggregate query interface for its own tables (public API, impl in `internal`, `JdbcClient` SQL with `GROUP BY date_trunc`). `operations` validates the window, calls the five queries, fills empty buckets and builds the response. The web page reads it through the typed `openapi-fetch` client.

**Tech Stack:** Spring Boot 4.1, Java 21, Spring Modulith, PostgreSQL (`TestPostgres` in tests), springdoc; Next.js 16, TanStack Query, Vitest, Playwright.

**Spec:** `docs/superpowers/specs/2026-12-05-ct036-aggregate-analytics-design.md`

## Global Constraints

- Access: `@RequiresModerator` (MODERATOR, SUPER_ADMIN). Anonymous 401, registered 403.
- `from` inclusive, `to` exclusive, UTC `LocalDateTime`. Default range: last 30 days ending now (injected `Clock`). `from < to`; range ≤ 732 days; else 400 ProblemDetail (`ValidationException`).
- Bucket: range ≤ 31 days → `DAY`; ≤ 26 weeks (182 days) → `WEEK` (Monday, Postgres `date_trunc('week')`); else `MONTH`.
- Every count is computed by SQL aggregate. No query loads rows to count in Java. Fixed number of statements per request.
- Payload holds only counts, durations (seconds), rates, enum values and timestamps. No names, text, emails, ids of users/cases/comments, file data.
- Region filter subqueries exactly as the spec's "Region filter" section. Not applied to status emails, deliveries, retention.
- Resolutions/takedowns from `audit_events` (`CASE.STATUS_CHANGED` with `metadata->>'toStatus' IN ('FOUND_SAFE','FOUND_DECEASED')`; `CASE.TAKEN_DOWN`), never `cases.resolved_at`.
- Notification listeners = `event_publication.listener_id` matching `\.[A-Za-z]+(Notifier|Emailer)\.` (today: `ReporterStatusEmailer`, `ReporterNotifier`, `FollowerNotifier`, `ReplyNotifier`; excludes `DuplicateDetectionListener`). Stuck = `completion_date IS NULL AND status IS DISTINCT FROM 'FAILED' AND publication_date < now - 15 min`.
- Retention: `mode = 'DELETE'` runs only.
- No new dependencies (backend or web). Charts are plain SVG.
- Commits: conventional, `[CT-036]` suffix, no attribution trailers. Verification gate is paused locally (memory): no `Verified:` trailer needed.
- Migrations append-only: any new index goes in `V34__index_analytics_ranges.sql`.

## Review Focus

1. **A range that starts mid-bucket** (e.g. Wednesday with WEEK buckets): the first series point's `start` is `from`, not the Monday before, and its count excludes rows before `from`. → test in Task 1 and Task 7.
2. **No data at all** (fresh install, or a quiet region): every count 0, every rate/median/p90 `null`, series full of zero points, `retention.lastRun` null. → test in Task 7.
3. **A region with resolutions but where the case was later taken down**: audit events still count; snapshot counts the case under `takenDown`. → covered by Task 3 test `resolutionsAndTakedownsComeFromTheAuditLog`.
4. **`to` in the future / `from` equal to `to` / range of 733 days / `region=atlantis`**: 400 for the last three; a future `to` is allowed and yields trailing zero buckets. → test in Task 7.
5. **Moderator opens the page, changes the preset, reloads**: the URL keeps range and region; reload shows the same view. → Playwright test in Task 9.

---

## File Structure

Backend (`src/main/java/com/souldealers/crowdtracebackend/`):
- `shared/analytics/AnalyticsBucket.java`, `AnalyticsWindow.java`, `BucketCounts.java`: window + bucket math, shared by all modules (operations can't be a dependency of the others).
- `modules/casefile/CaseAnalytics.java` (interface + records), `internal/CaseAnalyticsImpl.java`
- `modules/governance/GovernanceAnalytics.java`, `internal/GovernanceAnalyticsImpl.java`
- `modules/community/CommunityAnalytics.java`, `internal/CommunityAnalyticsImpl.java`
- `modules/notification/NotificationAnalytics.java`, `internal/NotificationAnalyticsImpl.java`
- `modules/operations/AnalyticsController.java`, `AnalyticsService.java`, `AnalyticsOverviewResponse.java` (nested records)

Web (`apps/web/`): `src/lib/admin-analytics.ts` (+ `.test.ts`), `src/components/ct/trend-chart.tsx`, `src/app/admin/analytics/page.tsx`, `src/components/ct/side-nav.tsx` (modify), `e2e/admin-analytics.spec.ts`.

---

### Task 1: Analytics window and buckets (shared)

**Files:**
- Create: `src/main/java/.../shared/analytics/AnalyticsBucket.java`, `AnalyticsWindow.java`, `BucketCounts.java`
- Test: `src/test/java/.../shared/analytics/AnalyticsWindowTest.java` (`@Tag("fast")`, plain JUnit)

**Interfaces:**
- Produces:
  - `enum AnalyticsBucket { DAY, WEEK, MONTH; String sqlUnit(); /* "day","week","month" */ LocalDateTime truncate(LocalDateTime t); }`
  - `record AnalyticsWindow(LocalDateTime from, LocalDateTime to, AnalyticsBucket bucket, String region)` — `region` is a `GhanaRegion` name or null.
    - `static AnalyticsWindow of(LocalDateTime from, LocalDateTime to, String region)` picks the bucket; throws `ValidationException` when `!from.isBefore(to)` or `Duration.between > 732 days`.
    - `List<LocalDateTime> bucketKeys()` — truncated starts from `bucket.truncate(from)` while `< to`.
  - `record BucketCounts(Map<LocalDateTime, Long> byBucket)` — `long total()`, `long at(LocalDateTime key)` (0 when absent). Built from SQL rows `(bucket, count)`.

- [ ] **Step 1: Write failing tests**
  - `picksDayUpTo31Days` (`of(t, t+31d)` → DAY; `t+32d` → WEEK), `picksWeekUpTo182Days` (182d → WEEK, 183d → MONTH)
  - `rejectsEmptyAndInvertedAndTooLongRanges` (`from==to`, `from>to`, 733 days → `ValidationException`; 732 → ok)
  - `weekBucketsStartOnMonday` (from Wed 2026-11-04 to Wed 2026-11-18 is DAY; use a 40-day range from Wed 2026-10-07 → first key Mon 2026-10-05, keys 7 days apart, last key < to)
  - `monthKeysCoverPartialMonths` (2026-01-15 → 2026-09-10: keys 2026-01-01 … 2026-09-01, 9 keys)
  - `bucketCountsTotalAndMissingKey` (`total()` sums; `at(absent)` == 0)
- [ ] **Step 2:** `./mvnw test -Dtest=AnalyticsWindowTest` → FAIL (classes missing)
- [ ] **Step 3:** Implement. `truncate`: DAY → `truncatedTo(DAYS)`; WEEK → previous-or-same Monday at 00:00; MONTH → first of month 00:00.
- [ ] **Step 4:** `./mvnw test -Dtest=AnalyticsWindowTest` → PASS
- [ ] **Step 5:** Commit `feat(analytics): add the analytics window and buckets [CT-036]`

### Task 2: Case and retention aggregates (casefile)

**Files:**
- Create: `modules/casefile/CaseAnalytics.java`, `modules/casefile/internal/CaseAnalyticsImpl.java`
- Test: `src/test/java/.../modules/casefile/internal/CaseAnalyticsTest.java` (extends `CasePostgresTestSupport`)

**Interfaces:**
- Consumes: `AnalyticsWindow`, `BucketCounts` (Task 1)
- Produces (in `CaseAnalytics`, annotated `@RequiresModerator`):
  - `CaseCounts cases(AnalyticsWindow w)` → `record CaseCounts(BucketCounts submitted, BucketCounts approved, CaseSnapshot now)`
  - `record CaseSnapshot(long pendingReview, long live, long resolved, long closed, long takenDown, long rejected)` (definitions: spec "now" bullet; honours `w.region()`, ignores range)
  - `RetentionCounts retention(AnalyticsWindow w)` → `record RetentionCounts(long runs, long succeeded, long failed, long casesCleaned, long casesFailed, long objectsDeleted, long objectsFailed, LastRun lastRun)`; `record LastRun(LocalDateTime finishedAt, String outcome)`, null when no DELETE run ever. Sums of `cleaned`, `failed`, `objects_deleted`, `objects_failed` over DELETE runs with `finished_at` in range.

- [ ] **Step 1: Write failing tests**
  - `countsSubmissionsAndApprovalsPerBucketInsideTheRangeOnly`: cases submitted at `from-1s`, `from`, `to-1s`, `to` → submitted total 2; approved likewise on `approved_at`.
  - `regionNarrowsCountsAndSnapshot`: ASHANTI and VOLTA cases; `region="VOLTA"` counts only VOLTA.
  - `snapshotCountsEveryStateOnce`: one case per state (SUBMITTED, UNDER_REVIEW, APPROVED+MISSING, APPROVED+FOUND_SAFE, APPROVED+CLOSED, TAKEN_DOWN, REJECTED) → `CaseSnapshot(2,1,1,1,1,1)`.
  - `retentionCountsDeleteRunsOnly`: one DRY_RUN, two DELETE (one FAILED) in range, one DELETE before range → runs 2, succeeded 1, failed 1, sums match; `lastRun` is the newest DELETE run even if outside range.
- [ ] **Step 2:** run `./mvnw test -Dtest=CaseAnalyticsTest` → FAIL
- [ ] **Step 3:** Implement with `JdbcClient`. Bucketed counts: one statement `SELECT date_trunc(:unit, submitted_at) b, count(*) ... WHERE submitted_at >= :from AND submitted_at < :to [AND region = :region] GROUP BY b` (approved likewise, or a `UNION ALL` with a `kind` column — builder's choice, ≤ 2 statements). Snapshot: one statement with `count(*) FILTER (WHERE ...)`. Retention: one aggregate + one `ORDER BY finished_at DESC LIMIT 1`. `@Transactional(readOnly = true)`.
- [ ] **Step 4:** run → PASS
- [ ] **Step 5:** Commit `feat(analytics): count cases and retention runs in the database [CT-036]`

### Task 3: Review, lifecycle and report aggregates (governance)

**Files:**
- Create: `modules/governance/GovernanceAnalytics.java`, `modules/governance/internal/GovernanceAnalyticsImpl.java`
- Test: `src/test/java/.../modules/governance/GovernanceAnalyticsTest.java` (extends `ReviewDecisionTestSupport` for fixtures)

**Interfaces:**
- Produces (`@RequiresModerator`):
  - `ReviewCounts reviews(AnalyticsWindow w)` → `record ReviewCounts(BucketCounts rejected, BucketCounts resolved, BucketCounts takenDown, Long medianReviewSeconds, Long p90ReviewSeconds)`
    - rejected: `case_reviews.decision='REJECTED'`, `created_at` in range.
    - review time: each case's first `case_reviews` row (`DISTINCT ON (case_id) ORDER BY case_id, created_at, id`), kept when its `created_at` is in range; `percentile_cont(0.5|0.9)` of `extract(epoch from first.created_at - cases.submitted_at)`; null when none.
    - resolved / takenDown: `audit_events` as in Global Constraints, `occurred_at` in range, `target_type='CASE'`.
  - `ReportCounts reports(AnalyticsWindow w)` → `record ReportCounts(BucketCounts filed, long resolved, Long medianResponseSeconds, long openNow)`; region via `comment_id IN (SELECT c.id FROM comments c JOIN cases k ON k.id = c.case_id WHERE k.region = :region)`.

- [ ] **Step 1: Write failing tests**
  - `firstReviewOnlyCountsTowardReviewTime`: case submitted T, first decision T+2h, second row T+10h → median 7200.
  - `medianAndP90AcrossCases`: review times 1h..10h → median 19800 (5.5h), p90 34200 (9.5h, `percentile_cont`).
  - `resolutionsAndTakedownsComeFromTheAuditLog`: insert `CASE.STATUS_CHANGED` toStatus FOUND_SAFE, then MISSING, then FOUND_DECEASED, plus one to CLOSED and one `CASE.TAKEN_DOWN` → resolved 2, takenDown 1.
  - `reportsFilterByRegionThroughTheirComment`: reports on comments of VOLTA and ASHANTI cases; `region="VOLTA"` counts one.
  - `moderationResponseAndOpenNow`: reports resolved after 1h and 3h in range, one open → median 7200, resolved 2, openNow 1.
  - `nothingInRangeGivesNullMedians`.
- [ ] **Step 2:** run `./mvnw test -Dtest=GovernanceAnalyticsTest` → FAIL
- [ ] **Step 3:** Implement (≤ 4 statements). Audit rows are only read.
- [ ] **Step 4:** run → PASS
- [ ] **Step 5:** Commit `feat(analytics): aggregate reviews, lifecycle events and reports [CT-036]`

### Task 4: Comment and follow aggregates (community)

**Files:**
- Create: `modules/community/CommunityAnalytics.java`, `modules/community/internal/CommunityAnalyticsImpl.java`
- Test: `src/test/java/.../modules/community/CommunityAnalyticsTest.java` (extends `CasePostgresTestSupport`)

**Interfaces:**
- Produces (`@RequiresModerator`): `CommunityCounts counts(AnalyticsWindow w)` → `record CommunityCounts(BucketCounts comments, BucketCounts removed, BucketCounts follows, long followsNow)`. comments on `created_at`, removed on `removed_at`, follows on `case_follows.created_at`; `followsNow` = all rows (region-filtered).

- [ ] **Step 1: Write failing tests** `countsCommentsRemovalsAndFollowsInRange`, `removedIsCountedWhenRemovedNotWhenPosted` (posted before range, removed inside → removed 1, comments 0), `regionNarrowsAll`.
- [ ] **Step 2:** run → FAIL
- [ ] **Step 3:** Implement (≤ 2 statements).
- [ ] **Step 4:** run → PASS
- [ ] **Step 5:** Commit `feat(analytics): aggregate comments and follows [CT-036]`

### Task 5: Notification aggregates (notification)

**Files:**
- Create: `modules/notification/NotificationAnalytics.java`, `modules/notification/internal/NotificationAnalyticsImpl.java`
- Test: `src/test/java/.../modules/notification/NotificationAnalyticsTest.java`

**Interfaces:**
- Produces (`@RequiresModerator`): `NotificationCounts counts(AnalyticsWindow w)` → `record NotificationCounts(long inApp, long inAppRead, long statusEmailsSent, long deliveriesFailed, long deliveriesPending)`. `inApp`/`inAppRead` on `notifications.created_at` in range, region-filtered; the other three ignore region; deliveries ignore range. Inject `Clock` and `notification.retry.stuck-after` (default `PT15M`, same property `NotificationRetryJob` uses).

- [ ] **Step 1: Write failing tests** `inAppCountsAndReadInRange`, `statusEmailsCountedBySentAt`, `failedAndStuckCountNotificationListenersOnly` (insert `event_publication` rows: FAILED `...ReporterNotifier.on(...)`, FAILED `...DuplicateDetectionListener.on(...)`, incomplete 20 min old `...FollowerNotifier...`, incomplete 5 min old → failed 1, pending 1).
- [ ] **Step 2:** run → FAIL
- [ ] **Step 3:** Implement (≤ 3 statements); listener regex via Postgres `~`.
- [ ] **Step 4:** run → PASS
- [ ] **Step 5:** Commit `feat(analytics): aggregate notification delivery [CT-036]`

### Task 6: Indexes where a range query scans the table

**Files:**
- Create (only if needed): `src/main/resources/db/migration/V34__index_analytics_ranges.sql`
- Test: `src/test/java/.../modules/operations/AnalyticsQueryPlanTest.java` (pattern: `AuditEventSearchQueryPlanTest` — seed ~50k rows with `generate_series`, `ANALYZE`, `EXPLAIN (FORMAT JSON)`, assert no `Seq Scan` on the large table)

- [ ] **Step 1:** Make each impl's SQL package-visible (`static final String` or `sqlFor(...)` like `AdminCaseSearchServiceImpl.Sql`) and write plan assertions for a 30-day window over 2 years of data: cases submitted/approved, case_reviews created, audit_events action+occurred_at, comments created/removed, content_reports created/resolved, case_follows created, notifications created.
- [ ] **Step 2:** run `./mvnw test -Dtest=AnalyticsQueryPlanTest` → note which fail.
- [ ] **Step 3:** Add only those indexes in V34 (likely `comments(created_at)`, `comments(removed_at) WHERE removed_at IS NOT NULL`, `content_reports(created_at)`, `content_reports(resolved_at) WHERE resolved_at IS NOT NULL`, `case_follows(created_at)`, `notifications(created_at)`, `case_reviews(created_at)`).
- [ ] **Step 4:** run → PASS; `./mvnw test -Dtest='*MigrationTest,SchemaValidationTest'` → PASS
- [ ] **Step 5:** Commit `perf(analytics): index the analytics date ranges [CT-036]`

### Task 7: Overview endpoint (operations)

**Files:**
- Create: `modules/operations/AnalyticsController.java`, `AnalyticsService.java`, `AnalyticsOverviewResponse.java`
- Modify: `src/test/java/.../RouteAuthorizationMatrixTest.java` (add `entry("GET /api/v1/admin/analytics/overview", Access.MODERATOR)`), `docs/api/openapi.json` (regenerated)
- Test: `src/test/java/.../modules/operations/AnalyticsEndpointTest.java` (extends `ReviewDecisionTestSupport`, `@AutoConfigureMockMvc`, pattern of `AdminCaseListEndpointTest`)

**Interfaces:**
- Consumes: Tasks 1–5.
- Produces: `GET /api/v1/admin/analytics/overview?from&to&region` → `ApiResponse<AnalyticsOverviewResponse>`; JSON shape exactly the spec's "Response" block with the field names there. `approvalRate = approved / (approved + rejected)` (null when 0), `reportsPer100Comments = reports * 100.0 / comments` (null when comments 0). Series point `start` = `max(key, from)`. `generatedAt` from `Clock`. Controller: `@RequiresModerator`, `@Tag(name = "Administration")`, `@SecurityRequirement(name = "bearerAuth")`, `@DateTimeFormat(iso = DATE_TIME)` params, `GhanaRegion region` param (enum binding gives 400 on unknown). Every field has `@Schema(description, nullable/requiredMode)`; region-independent fields say "All regions" in the description.

- [ ] **Step 1: Write failing tests**
  - `onlyModeratorsAndSuperAdminsCanRead` (401/403/200/200)
  - `defaultsToTheLast30DaysInDayBuckets` (`bucket` DAY, 30–31 series points)
  - `emptyPlatformGivesZerosAndNulls` (Review Focus 2)
  - `firstPointStartsAtFromNotTheBucketStart` (WEEK range from a Wednesday; Review Focus 1)
  - `rejectsBadRanges` (`from==to`, `from>to`, 733 days, `region=ATLANTIS` → 400 `application/problem+json`; future `to` → 200; Review Focus 4)
  - `regionNarrowsCaseLinkedMetricsOnly` (two regions seeded; `retention`/`statusEmailsSent` unchanged by region)
  - `payloadCarriesNoIdentityOrText`: seed marker strings (`ZZ-MARKER-…`) in `full_name`, `physical_description`, `circumstances`, sensitive details, comment `body`, report `details`, review/resolution notes, reporter email, file `storage_key`; assert response body contains no `ZZ-MARKER` and no reporter email; assert the set of JSON leaf paths equals the documented set (series paths collapsed to `series[*]`).
  - `statementCountDoesNotGrowWithData`: register a test `BeanPostProcessor` wrapping the `DataSource` in a JDK proxy that counts `Connection.prepareStatement`/`createStatement`; count one request with 5 cases, then with 200 → equal.
- [ ] **Step 2:** run `./mvnw test -Dtest=AnalyticsEndpointTest` → FAIL
- [ ] **Step 3:** Implement `AnalyticsService.overview(LocalDateTime from, LocalDateTime to, GhanaRegion region)` (null from/to → defaults) and the controller. Reading is not audited.
- [ ] **Step 4:** run `./mvnw test -Dtest='AnalyticsEndpointTest,RouteAuthorizationMatrixTest,CrowdtraceModulesTest,OpenApiRulesTest'` → PASS
- [ ] **Step 5:** `./mvnw test -Dtest=OpenApiSnapshotTest -Dopenapi.snapshot.update=true`, then `pnpm api:types`; `git diff docs/api/openapi.json` shows only the new path and schemas.
- [ ] **Step 6:** Commit `feat(analytics): serve the admin analytics overview [CT-036]` (include `openapi.json`, `apps/web/src/lib/api/schema.ts`)

### Task 8: Web data layer and chart

**Files:**
- Create: `apps/web/src/lib/admin-analytics.ts`, `apps/web/src/lib/admin-analytics.test.ts`, `apps/web/src/components/ct/trend-chart.tsx`

**Interfaces:**
- Consumes: `Schemas['AnalyticsOverviewResponse']` from `lib/api/client.ts`.
- Produces:
  - `type AnalyticsPreset = '7d' | '30d' | '90d' | 'quarter' | 'custom'`
  - `type AnalyticsFilters = { preset: AnalyticsPreset; from?: string; to?: string; region?: string }` (`from`/`to` plain `YYYY-MM-DD`, both inclusive, only for `custom`)
  - `parseAnalyticsFilters(params: URLSearchParams): AnalyticsFilters` (unknown → defaults `30d`, no region; drops malformed dates and unknown regions)
  - `analyticsFiltersToParams(f): URLSearchParams`
  - `rangeFor(f, now: Date): { from: string; to: string }` ISO UTC; `quarter` = start of current calendar quarter → now; `custom` uses `localDayStartUtc` from `admin-cases.ts`, `to` = day after the inclusive end.
  - `formatDuration(seconds: number | null): string` (`null`→`—`, `<1h`→`Nm`, `<1d`→`Nh`, else `Nd Nh`), `formatRate(r: number | null)` (`—` or `93%`)
  - `useAnalytics(f)`: `useQuery` calling `api.GET('/api/v1/admin/analytics/overview', …)` through `unwrap`.
  - `TrendChart({ points, series }: { points: { start: string }[] & Record<string, unknown>[]; series: { key: string; label: string }[] })` — inline SVG, one polyline per series, `role="img"` with an `aria-label` summarising totals.

- [ ] **Step 1: Write failing tests** (Vitest): preset round-trip through params; malformed `from`/unknown region dropped; `rangeFor('7d')` is exactly 7 days ending `now`; `quarter` on 2026-12-05 starts 2026-10-01; `formatDuration(null|1800|21600|100800)` → `—`,`30m`,`6h`,`1d 4h`.
- [ ] **Step 2:** `pnpm --filter web test admin-analytics` → FAIL
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** → PASS; `pnpm typecheck && pnpm lint` → clean
- [ ] **Step 5:** Commit `feat(web): add the analytics data layer and trend chart [CT-036]`

### Task 9: Analytics page

**Files:**
- Create: `apps/web/src/app/admin/analytics/page.tsx`, `apps/web/e2e/admin-analytics.spec.ts`
- Modify: `apps/web/src/components/ct/side-nav.tsx` (entry "Analytics", moderators and up, next to "All Cases")

**Interfaces:**
- Consumes: Task 8 exports.

Layout per the spec's sketch: header with preset select (Last 7 days / Last 30 days / Last 90 days / This quarter / Custom → two date inputs) and region select ("All regions" + `REGIONS` from `lib/enums.ts`); sections Cases, Community, Notifications, Retention using existing `card` UI; "All regions" badge on status emails, deliveries and retention when a region is selected; Cases chart series submitted/approved, Community chart comments/reports. Follows tile label "New follows (still following)". Filters are written to the URL (pattern: `admin/audit/page.tsx` + `lib/url-filters.ts`).

- [ ] **Step 1: Write failing E2E** `e2e/admin-analytics.spec.ts`:
  - `a moderator opens analytics from the side nav and sees the case numbers` (log in `users.moderator`, click "Analytics", expect heading "Analytics" and a "Submitted" tile with a number).
  - `changing the range and region updates the URL and survives a reload` (choose "Last 90 days" and a region → URL has `preset=90d&region=…`; reload → selects keep values; "All regions" badge visible on Retention). (Review Focus 5)
  - `a registered user cannot open analytics` (`users.user` → no side-nav entry; a direct visit gets the same treatment as `/admin/cases` and shows no analytics numbers).
- [ ] **Step 2:** `pnpm --filter web test:e2e admin-analytics` (sandbox off) → FAIL
- [ ] **Step 3:** Implement page and nav entry.
- [ ] **Step 4:** → PASS; `pnpm typecheck && pnpm lint` clean
- [ ] **Step 5:** Commit `feat(web): add the admin analytics page [CT-036]`

### Task 10: Finish

- [ ] **Step 1:** `./mvnw test` and `pnpm --filter web test` → all green.
- [ ] **Step 2:** Tick CT-036 in `docs/TASKS_INDEX.md`; add a line to `docs/changelog.md`; mention the page in `docs/runbooks/moderator.md`. Commit `docs(analytics): record CT-036 [CT-036]`.
- [ ] **Step 3:** Codex (`gpt-6-astra`) review of the branch with the 1–10 rating instruction; fix products ≥ 5, file issues for < 5.
- [ ] **Step 4:** Push and open a PR against `dev` (no attribution).
