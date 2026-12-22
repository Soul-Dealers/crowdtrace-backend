# CT-035 Admin Cases Table and Audit Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give admins a keyset-paged master table of every case and give Super Admins a read-only, filterable audit log.

**Architecture:** `casefile` owns a native-SQL keyset search over `cases` behind a public `AdminCaseSearchService`. `shared.audit` owns a native-SQL keyset search over `audit_events` behind a public `AuditEventSearch`. `governance` hosts both controllers. They resolve emails and case-file ids through new public lookups in `identity` and `casefile`, so no module reads another's tables. The web app adds `/admin/cases` and `/admin/audit` pages, with filters kept in the URL.

**Tech Stack:** Spring Boot 4.1, Java 21, `JdbcClient`, PostgreSQL 16 (Flyway), Next.js 16, TanStack Query, openapi-fetch, Playwright.

**Spec:** `docs/superpowers/specs/2026-12-04-ct035-admin-cases-audit-design.md`

## Global Constraints

- Cases list: `@RequiresModerator`. `reporterEmail` filter: Super Admin only, else 403. Audit search: `@RequiresSuperAdmin`.
- Cursor pages use the existing `CursorResponse<T>` (`content, size, hasNext, nextCursor`). Case page size 1-100, default 25. Audit page size 1-100, default 50. Out-of-range sizes are clamped, the same as `AdminUserServiceImpl`.
- Range bounds: timestamp `From` is inclusive and `To` is exclusive. `lastSeenFrom/To` are `LocalDate`, both inclusive, and never converted between time zones.
- Name `q` has at least 3 characters after trimming. `%`, `_` and `\` match literally. A `q` of digits only means an exact case id.
- No sensitive field in a list row: no reporter id or email, contact number, description, clothing, circumstances or files.
- Audit rows are only read. No audit write path, and reads of the audit log are not themselves audited.
- Next migration number: `V33`.
- Commits carry no attribution lines, and the verify gate is off (no `Verified:` trailer).

## Review Focus

1. Ties on the sort value across a page boundary: every row appears exactly once (Task 2 property test).
2. A cursor reused with a different `sort`/`direction`, or tampered with, returns 400, not a 500 and not wrong rows (Task 1).
3. A moderator sending `reporterEmail` gets 403 even when the email is unknown (Task 3).
4. A `caseId` history includes events on that case's files, including files retention has since deleted (Task 4).
5. Last-seen filtering in a browser east or west of UTC keeps the typed date (Task 6 E2E sends dates unchanged).

---

### Task 1: Sort indexes and the admin case cursor

**Files:**
- Create: `src/main/resources/db/migration/V33__index_admin_case_and_audit_search.sql`
- Create: `src/main/java/com/souldealers/crowdtracebackend/modules/casefile/AdminCaseSort.java`
- Create: `src/main/java/com/souldealers/crowdtracebackend/modules/casefile/AdminCaseCursor.java`
- Test: `src/test/java/com/souldealers/crowdtracebackend/modules/casefile/AdminCaseCursorTest.java`

**Interfaces:**
- Produces: `enum AdminCaseSort { SUBMITTED, PUBLISHED, RESOLVED, CLOSED, UPDATED, LAST_SEEN }`, with `String column()` returning `submitted_at`, `approved_at`, `resolved_at`, `closed_at`, `updated_at` or `last_seen_date`, and `boolean nullable()`, which is true for PUBLISHED, RESOLVED and CLOSED.
- Produces: `enum SortDirection { ASC, DESC }` in `shared`.
- Produces: `record AdminCaseCursor(AdminCaseSort sort, SortDirection direction, LocalDateTime timestamp, LocalDate date, long id)`. Exactly one of `timestamp`/`date` is set (`date` only for LAST_SEEN). It has `String encode()` and `static AdminCaseCursor decode(String token, AdminCaseSort expectedSort, SortDirection expectedDirection)`, which throws `ValidationException("cursor is invalid")`.

- [ ] **Step 1:** Write `AdminCaseCursorTest`:
  - `roundTripsTimestampAndDateCursors`: decode(encode(x)) equals x for SUBMITTED and LAST_SEEN.
  - `rejectsCursorFromAnotherSortOrDirection`: an encoded SUBMITTED/DESC cursor decoded as CLOSED/DESC fails, and so does SUBMITTED/ASC.
  - `rejectsTamperedOrOversizedTokens`: blank, over 128 characters, bad base64, wrong version, non-canonical. Follow `SeekCursorTest`.
- [ ] **Step 2:** Run `./mvnw test -Dtest=AdminCaseCursorTest`. Expected: compile failure.
- [ ] **Step 3:** Implement the enums and the cursor. Use the payload `a1|<sort>|<direction>|<value>|<id>`, with the canonical re-encode check from `SeekCursor`.
- [ ] **Step 4:** Write V33:
  - Cases:
    - `idx_cases_admin_submitted (submitted_at, id)`
    - `idx_cases_admin_approved (approved_at, id) WHERE approved_at IS NOT NULL`
    - `idx_cases_admin_resolved (resolved_at, id) WHERE resolved_at IS NOT NULL`
    - `idx_cases_admin_closed (closed_at, id) WHERE closed_at IS NOT NULL`
    - `idx_cases_admin_updated (updated_at, id)`
    - `idx_cases_admin_last_seen (last_seen_date, id)`
  - Audit:
    - `idx_audit_events_occurred (occurred_at, id)`
    - `idx_audit_events_action (action, occurred_at, id)`
  - Each index gets a one-line comment naming CT-035.
- [ ] **Step 5:** Run `./mvnw test -Dtest=AdminCaseCursorTest` and check that Flyway migrates. Expected: PASS.
- [ ] **Step 6:** Commit `feat(admin): add admin case cursor and search indexes [CT-035]`.

### Task 2: Admin case search service

**Files:**
- Create in `modules/casefile/`:
  - `AdminCaseSearchQuery.java`
  - `AdminCaseListItem.java`
  - `AdminCaseSearchService.java`
- Create: `modules/casefile/internal/AdminCaseSearchServiceImpl.java`
- Test: `src/test/java/.../modules/casefile/internal/AdminCaseSearchServiceTest.java` (extends `CasePostgresTestSupport`)

**Interfaces:**
- Consumes: Task 1 `AdminCaseSort`, `SortDirection`, `AdminCaseCursor`.
- Produces: `AdminCaseSearchQuery`, a record with these fields:
  - `AdminCaseSort sort`
  - `SortDirection direction`
  - `Set<ReviewStatus> reviewStatuses`
  - `Set<CaseStatus> caseStatuses`
  - `Set<GhanaRegion> regions`
  - `Set<Gender> genders`
  - `Boolean priorityMinor`
  - `Boolean duplicateFlag`
  - `Integer ageMin`
  - `Integer ageMax`
  - `LocalDateTime submittedFrom, submittedTo, publishedFrom, publishedTo, resolvedFrom, resolvedTo, closedFrom, closedTo, updatedFrom, updatedTo`
  - `LocalDate lastSeenFrom, lastSeenTo`
  - `String q`
  - `Long reporterId`

  Its compact constructor defaults `sort` to SUBMITTED and `direction` to DESC, turns null sets into empty sets, and validates:
  - age is 0-130 and `ageMin <= ageMax`;
  - each `From` is before or equal to its `To`;
  - `q` is trimmed, and if it is not all digits it needs at least 3 characters.

  Violations throw `ValidationException`.
- Produces: `AdminCaseListItem(long id, String fullName, int age, Gender gender, GhanaRegion region, ReviewStatus reviewStatus, CaseStatus caseStatus, boolean priorityMinor, boolean duplicateFlag, LocalDateTime submittedAt, LocalDateTime approvedAt, LocalDateTime resolvedAt, LocalDateTime closedAt, LocalDateTime updatedAt, LocalDate lastSeenDate)`.
- Produces: `interface AdminCaseSearchService { @RequiresModerator CursorResponse<AdminCaseListItem> search(AdminCaseSearchQuery query, String cursor, int size); @RequiresModerator List<Long> fileIdsOf(long caseId); }`. `fileIdsOf` includes deleted files.

- [ ] **Step 1:** Write `AdminCaseSearchServiceTest`:
  - `pagesEveryRowExactlyOnceForEverySortAndDirection`:
    - a property-style loop over all 6 sorts × 2 directions;
    - about 30 cases with deliberately repeated sort values;
    - page size 4;
    - asserts the collected ids equal the expected order computed in Java (sort value, then id, in that direction; nullable sorts exclude nulls).
  - `eachFilterNarrows`: one assertion per filter (status sets, region, gender, minor, duplicate, age range, each date range at its inclusive/exclusive edge, lastSeen inclusive on both ends, reporterId).
  - `qMatchesIdOrNameLiterally`: `"123"` returns only case 123. `"50%"` does not match `"500 Smith"`. `"ab"` throws.
  - `listItemCarriesNoSensitiveFields`: reflection over the `AdminCaseListItem` record components equals the exact allowed name set.
  - `fileIdsOfIncludesDeletedFiles`.
- [ ] **Step 2:** Run `./mvnw test -Dtest=AdminCaseSearchServiceTest`. Expected: compile failure.
- [ ] **Step 3:** Implement with `JdbcClient` and named parameters. Build the WHERE from the non-null filters.
  - Keyset predicate: `(col, id) < (:v, :id)` for DESC, `>` for ASC.
  - Nullable sorts add `col IS NOT NULL`.
  - ORDER BY `col <dir>, id <dir>`, LIMIT size+1.
  - Name filter: `lower(full_name) LIKE '%' || :q || '%' ESCAPE '\'`, with `q` lower-cased and escaped.
  - The cursor is decoded with the query's sort and direction.
- [ ] **Step 4:** Run `./mvnw test -Dtest=AdminCaseSearchServiceTest`. Expected: PASS.
- [ ] **Step 5:** Commit `feat(admin): keyset search over all cases [CT-035]`.

### Task 3: Admin cases endpoint and identity lookups

**Files:**
- Create: `modules/identity/AdminUserDirectory.java`
- Create: impl in `modules/identity/internal/service/AdminUserDirectoryImpl.java`
- Create: `modules/governance/AdminCaseListController.java`
- Modify: `shared/config/OpenApiConfig.java` (register `AdminCaseListResponse`)
- Test: `src/test/java/.../modules/governance/AdminCaseListEndpointTest.java`

**Interfaces:**
- Consumes: Task 2 `AdminCaseSearchService`, `AdminCaseSearchQuery`.
- Produces: `interface AdminUserDirectory { OptionalLong idByEmail(String email); Map<Long, String> emailsByIds(Collection<Long> ids); }`. Both match any account status, including deleted accounts. Email matching is case-insensitive.
- Produces: `GET /api/v1/admin/cases`, which takes the spec's parameters. Multi-valued parameters repeat (`reviewStatus=APPROVED&reviewStatus=TAKEN_DOWN`).

- [ ] **Step 1:** Write `AdminCaseListEndpointTest`:
  - anonymous → 401, registered user → 403, moderator → 200, Super Admin → 200;
  - moderator with `reporterEmail=nobody@example.com` → 403;
  - Super Admin with `reporterEmail` in another case (`Rep@Example.com`) → only that reporter's cases;
  - Super Admin with an unknown `reporterEmail` → 200 and empty content;
  - cursor from `sort=SUBMITTED` reused with `sort=CLOSED` → 400;
  - `q=ab` → 400.
- [ ] **Step 2:** Run `./mvnw test -Dtest=AdminCaseListEndpointTest`. Expected: FAIL (404).
- [ ] **Step 3:** Implement `AdminUserDirectoryImpl` (repository queries) and the controller.
  - Missing `ROLE_SUPER_ADMIN` with `reporterEmail` throws `AccessDeniedException`.
  - An unknown email returns `new CursorResponse<>(List.of(), size, false, null)` without searching.
  - Add the OpenAPI schema ref, following `AdminUserListResponse`.
- [ ] **Step 4:** Run the test. Expected: PASS. Then run `./mvnw test -Dtest='*Modul*'`, the modulith structure test. Expected: PASS.
- [ ] **Step 5:** Commit `feat(admin): admin case list endpoint [CT-035]`.

### Task 4: Audit search

**Files:**
- Create in `shared/audit/`:
  - `AuditEventSearchQuery.java`
  - `AuditEventView.java`
  - `AuditEventSearch.java`
  - `AuditTargetRef.java`
- Create: `shared/audit/internal/AuditEventSearchImpl.java`
- Create: `modules/governance/AdminAuditController.java`, `modules/governance/AdminAuditEventResponse.java`
- Modify: `OpenApiConfig.java` (`AdminAuditEventListResponse`)
- Test: `src/test/java/.../modules/governance/AdminAuditEndpointTest.java`

**Interfaces:**
- Consumes: Task 3 `AdminUserDirectory`, Task 2 `AdminCaseSearchService.fileIdsOf`, the existing `shared.SeekCursor` (reuse it as is for `(occurred_at, id)`).
- Produces: `record AuditTargetRef(String targetType, long targetId)`.
- Produces: `AuditEventSearchQuery`, a record with these fields:
  - `Set<String> actions`
  - `Long actorId`
  - `boolean systemActor`
  - `Set<AuditActorRole> actorRoles`
  - `String targetType`
  - `Long targetId`
  - `List<AuditTargetRef> anyOfTargets`
  - `Long eventId`
  - `LocalDateTime from`
  - `LocalDateTime to`

  It validates that `targetId` requires `targetType` and that `from` is at or before `to`.
- Produces: `AuditEventView(long id, LocalDateTime occurredAt, Long actorId, AuditActorRole actorRole, String action, String targetType, long targetId, Map<String, Object> metadata, String correlationId, Long correctedBy)`.
- Produces: `interface AuditEventSearch { CursorResponse<AuditEventView> search(AuditEventSearchQuery q, String cursor, int size); }`. Results come newest first.
- Produces:
  - `GET /api/v1/admin/audit-events`, which takes the spec's parameters, `actor` being an email or `SYSTEM`. Its response row is `AuditEventView` plus `actorEmail`.
  - `GET /api/v1/admin/audit-events/actions`, which returns `AuditAction` codes sorted. **Ruling:** the codes come from the enum, not `SELECT DISTINCT`. The enum is the full set and costs no scan; `USER.ROLE_CHANGED`, which the bootstrap script writes, is in it.

- [ ] **Step 1:** Write `AdminAuditEndpointTest`:
  - authorization: moderator → 403, Super Admin → 200;
  - newest-first paging across a tie on `occurred_at`, with no gaps or repeats;
  - each filter: action set, `actor=<email>` (case-insensitive), `actor=SYSTEM` returns only rows with a null actor, role set, target type plus id, `from` inclusive, `to` exclusive, `id`;
  - `caseId=X` returns events on CASE X and on a CASE_FILE of X, including a file deleted by retention, and not on another case's file;
  - an event targeted by an inserted `AUDIT_EVENT.CORRECTED` row has `correctedBy` set to that row's id;
  - an unknown actor email gives an empty page;
  - `targetId` without `targetType` → 400;
  - the actions endpoint contains `CASE.APPROVED` and `USER.ROLE_CHANGED`.
- [ ] **Step 2:** Run `./mvnw test -Dtest=AdminAuditEndpointTest`. Expected: FAIL (404).
- [ ] **Step 3:** Implement the search with `JdbcClient`.
  - `correctedBy` comes from `(SELECT min(c.id) FROM audit_events c WHERE c.target_type = 'AUDIT_EVENT' AND c.target_id = a.id)`.
  - `anyOfTargets` becomes an OR of `(target_type = ? AND target_id = ANY(?))` groups.
  - Metadata is parsed with the app's `JsonMapper`.
  - The controller resolves `actor` through `AdminUserDirectory`. For `caseId` it builds `anyOfTargets` from `CASE` and `CASE_FILE` plus `fileIdsOf`, then fills in `actorEmail` through `emailsByIds`.
- [ ] **Step 4:** Run the test and the modulith structure test. Expected: PASS.
- [ ] **Step 5:** Commit `feat(admin): read-only audit search for Super Admins [CT-035]`.

### Task 5: Query-plan checks

**Files:**
- Test: `src/test/java/.../modules/governance/AdminSearchQueryPlanTest.java`
- Modify, only if a check fails: `V33__index_admin_case_and_audit_search.sql`, with an added index.

**Interfaces:**
- Consumes: the SQL from Tasks 2 and 4. Expose each implementation's SQL builder as package-private or test-visible `String sqlFor(query)`, or capture it with a `JdbcClient` spy. The implementer picks one.

- [ ] **Step 1:** Write the test.
  - Seed about 20k cases and 50k audit rows with `generate_series`, then `ANALYZE`.
  - For each combination below, run `EXPLAIN (FORMAT JSON)` and assert the plan has no `Seq Scan` on `cases` or `audit_events`:
    - default case sort;
    - each sort with `reviewStatus=APPROVED`;
    - name `q`;
    - reporter filter;
    - default audit;
    - audit by action;
    - audit with `actor=SYSTEM`;
    - audit by role;
    - audit by `targetType` only;
    - audit by `caseId`.
- [ ] **Step 2:** Run `./mvnw test -Dtest=AdminSearchQueryPlanTest`.
  - For each failure, add the smallest composite or partial index that fixes it to V33. Candidates are `(actor_role, occurred_at, id)` and `(target_type, occurred_at, id)`.
  - Rerun until it passes.
  - Record each added index and the plan that needed it in the ledger.
- [ ] **Step 3:** Commit `test(admin): pin index use for admin case and audit search [CT-035]`.

### Task 6: Web `/admin/cases`

**Files:**
- Modify: `apps/web/src/lib/api/schema.ts` (regenerate: run the backend, then `pnpm --filter web api:types`)
- Create: `apps/web/src/app/admin/cases/page.tsx`
- Create: `apps/web/src/lib/admin-cases.ts` (URL ⇄ filter mapping)
- Modify: `apps/web/src/components/ct/side-nav.tsx` (add "All Cases" for moderators and up)
- Test: `apps/web/src/lib/admin-cases.test.ts`, `apps/web/e2e/admin-cases.spec.ts`

**Interfaces:**
- Consumes: `GET /api/v1/admin/cases`.
- Produces: `parseCaseFilters(params: URLSearchParams): CaseFilters` and `toCaseQuery(f: CaseFilters): Record<string, string | string[]>`.
  - Timestamps go from local `datetime-local` values to UTC ISO.
  - Last-seen dates pass through as `YYYY-MM-DD`.

- [ ] **Step 1:** Write `admin-cases.test.ts`:
  - parse → serialise round trip;
  - a last-seen date stays the same under `TZ=Pacific/Kiritimati` and `TZ=America/Adak`;
  - repeated multi-select parameters survive.
- [ ] **Step 2:** Run `pnpm --filter web test admin-cases`. Expected: FAIL.
- [ ] **Step 3:** Implement the mapping and the page.
  - Collapsible filter panel.
  - Sort and direction controls, with a note on nullable sorts: "Only cases with this date are listed."
  - Table columns: id, name, age, region, review status, outcome, flags, and the date of the active sort.
  - "Load more" appends the next page.
  - Changing a filter resets the page and updates the URL.
  - The reporter email input shows only for Super Admins.
  - A row links to `/admin/cases/[id]`.
- [ ] **Step 4:** Write `admin-cases.spec.ts`: a moderator filters by name, `caseStatus=CLOSED` and a closed date range, finds the seeded closed case, and opens it. Run it with the sandbox off: `pnpm --filter web test:e2e admin-cases`. Expected: PASS.
- [ ] **Step 5:** Run `pnpm typecheck && pnpm lint`. Then commit `feat(web): admin master cases table [CT-035]`.

### Task 7: Web `/admin/audit`, links and docs

**Files:**
- Create: `apps/web/src/app/admin/audit/page.tsx`
- Create: `apps/web/src/lib/admin-audit.ts`
- Modify:
  - `apps/web/src/app/admin/users/page.tsx` (start the search from `?q=`)
  - `apps/web/src/app/admin/cases/[id]/page.tsx` (a Super Admin "History" link to `/admin/audit?caseId={id}`)
  - `side-nav.tsx` ("Audit Log" for Super Admins)
  - `docs/runbooks/moderator.md` (All Cases and Audit Log)
  - `docs/changelog.md`, `docs/TASKS_INDEX.md` (tick CT-035), `docs/tasks/phase_7_operations.md` (delivery note)
- Test: `apps/web/src/lib/admin-audit.test.ts`, `apps/web/e2e/admin-audit.spec.ts`

**Interfaces:**
- Consumes: `GET /api/v1/admin/audit-events`, `GET /api/v1/admin/audit-events/actions`.

- [ ] **Step 1:** Write `admin-audit.test.ts` (filter URL round trip, `actor=SYSTEM` preserved) and `admin-audit.spec.ts`:
  - a Super Admin approves a case;
  - opens History from the case page;
  - sees `CASE.APPROVED` with their email;
  - expands it to see the metadata;
  - follows the target link back to the case;
  - a user-target link opens `/admin/users?q=<email>` with the search filled in;
  - a moderator visiting `/admin/audit` sees the not-authorised state.
- [ ] **Step 2:** Run both. Expected: FAIL.
- [ ] **Step 3:** Implement the page.
  - Filters: an action multi-select from `/actions`, actor email or the System toggle, roles, target type and id, date range.
  - A row expands to show the metadata as key/value pairs.
  - Target links follow the spec. A "Corrected" badge links to `/admin/audit?id=<correctedBy>`.
  - The users-page change and the History link go in alongside it.
- [ ] **Step 4:** Run the unit test, E2E (sandbox off), `pnpm typecheck`, `pnpm lint` and `./mvnw test`. Expected: all PASS.
- [ ] **Step 5:** Commit `feat(web): audit log page and admin cross-links [CT-035]`, then `docs: CT-035 delivery and moderator runbook [CT-035]`.
