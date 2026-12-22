# CT-035: Admin master cases table and audit search

## Why

Admins can reach a case only from the review queue (pending cases) or a direct link. Once a case is published,
taken down, rejected or closed there is no way to find it again. Every admin action is audited, but nobody can
read the audit log. CT-035 closes both gaps before launch.

## Goals

1. **Master cases table** (`/admin/cases`): every case in any state, findable at any time, with many combinable
   filters and a date range on each important date. Cursor (keyset) pagination, so no page scans the whole table.
2. **Audit search** (`/admin/audit`): every audit event, newest first, filterable by action type, actor, actor
   role, target and date range. Read-only.
3. Links between them: a case row (and the case detail page) links to that case's audit history; an audit row
   links to its case or user.

## Non-goals and anti-goals

- **No in-app corrections** (Edem chose option A). A wrong published case is taken down and resubmitted.
  "Correction/takedown support actions" in the ticket are met by the existing take down / restore / status /
  closing-statement actions, linked from the table.
- No arbitrary sort columns (name, age). They don't fit keyset paging.
- No total counts ("1-50 of 12,340"): `COUNT(*)` over a filtered set is the full scan we're avoiding.
- No export, saved filters or column picker.
- The audit page never writes; audit rows stay append-only (V15 trigger). No edit, delete or annotate.
- Anti-goal: an admin list that returns sensitive fields. Rows carry only what the table shows; sensitive
  details stay behind the existing audited case detail endpoint.

## Decided

### Who

- Cases table: Moderator and Super Admin (`@RequiresModerator`). Moderators work cases.
- Audit search: Super Admin only (`@RequiresSuperAdmin`). It shows who reported and decided what.

### Cases table: `GET /api/v1/admin/cases`

Query parameters, all optional and ANDed:

| Parameter | Meaning |
|---|---|
| `sort` | `SUBMITTED` (default), `PUBLISHED` (`approved_at`), `RESOLVED` (`resolved_at`, set when found safe or deceased), `CLOSED` (`closed_at`, set only for `CLOSED`), `UPDATED` (`updated_at`), `LAST_SEEN` (`last_seen_date`) |
| `direction` | `DESC` (default) or `ASC` |
| `reviewStatus` | multi: `SUBMITTED`, `UNDER_REVIEW`, `APPROVED`, `REJECTED`, `TAKEN_DOWN` |
| `caseStatus` | multi: `MISSING`, `FOUND_SAFE`, `FOUND_DECEASED`, `CLOSED` |
| `region` | multi, the 16 regions |
| `gender` | multi |
| `priorityMinor`, `duplicateFlag` | boolean |
| `ageMin`, `ageMax` | 0-130 |
| `submittedFrom/To`, `publishedFrom/To`, `resolvedFrom/To`, `closedFrom/To`, `updatedFrom/To` | timestamps, `From` inclusive, `To` exclusive |
| `lastSeenFrom/To` | calendar dates (`YYYY-MM-DD`), both inclusive, never time-zone converted |
| `q` | free text: digits only → exact case id; otherwise name contains, at least 3 characters, `%` `_` `\` escaped (trigram index) |
| `reporterEmail` | Super Admin only (moderators get 403): exact, case-insensitive; cases filed by that account |
| `cursor`, `size` | opaque cursor; size 1-100, default 25 |

Response: the existing `CursorResponse<T>` envelope. Row: `id, fullName, age, gender, region, reviewStatus,
caseStatus, priorityMinor, duplicateFlag, submittedAt, approvedAt, resolvedAt, closedAt, updatedAt, lastSeenDate`. No
reporter identity, contact number, description or files.

Sorting by a nullable date (`PUBLISHED`, `RESOLVED`, `CLOSED`) only lists rows where that date is set: "sort by closed"
means "closed cases, by closing date". The UI says so next to the sort control.

Order is `(sort column, id)` in the chosen direction. The cursor encodes sort, direction, the last row's sort
value and id, and is rejected (400) when used with a different sort or direction. Filters are not part of the
cursor; changing filters resets to page one in the UI.

An unknown `reporterEmail` returns an empty page, not an error. Reporter search is Super Admin only because it
reveals who reported a case, which moderators otherwise see only through the audited case detail.

The `LAST_SEEN` cursor carries a date, the others a timestamp; the cursor type records which.

Paging is live, not a snapshot: a case edited while an admin pages by `UPDATED` can move past the boundary and
be skipped or shown twice. Accepted; reloading the table shows the current order.

Indexes (one migration): `(submitted_at, id)`, `(approved_at, id) WHERE approved_at IS NOT NULL`,
`(resolved_at, id) WHERE resolved_at IS NOT NULL`, `(closed_at, id) WHERE closed_at IS NOT NULL`, `(updated_at, id)`, `(last_seen_date, id)`. Postgres scans these
backwards for `DESC`. Existing `idx_cases_reporter` serves the email search, the trigram index serves name search.

### Audit search: `GET /api/v1/admin/audit-events`

| Parameter | Meaning |
|---|---|
| `action` | multi, exact action names (e.g. `CASE.APPROVED`) |
| `actor` | an email (exact, case-insensitive) or the word `SYSTEM` |
| `actorRole` | multi: `REGISTERED_USER`, `MODERATOR`, `SUPER_ADMIN`, `SYSTEM` |
| `targetType`, `targetId` | e.g. `USER` + `7`; `targetId` needs `targetType` |
| `caseId` | a case's whole history: events targeting the case, plus events targeting its files (`CASE_FILE` rows whose `case_files.case_id` matches) |
| `id` | one event |
| `from`, `to` | `occurred_at`, from inclusive, to exclusive |
| `cursor`, `size` | newest first by `(occurred_at, id)`; size 1-100, default 50 |

Row: `id, occurredAt, actorId, actorEmail (null for SYSTEM), actorRole, action, targetType, targetId, metadata,
correlationId, correctedBy` (id of a later `AUDIT_EVENT.CORRECTED` event that targets this one, else null). `metadata`
is returned as stored: CT-020's appender already restricts keys and redacts.

`GET /api/v1/admin/audit-events/actions` returns the distinct action names for the filter's multi-select.

Indexes: re-add `(occurred_at, id)` and `(action, occurred_at, id)`, which V17 dropped "until CT-035 needs them".
Actor and target filters already have indexes. The plan runs `EXPLAIN (ANALYZE, BUFFERS)` on seeded data for the
representative combinations (each case sort with a status filter, name search, reporter search; audit by
action, SYSTEM actor, role, target type only, `caseId`) and adds a composite or partial index only where one
scans the table.

Reading the audit log is not itself audited (it would audit its own reads endlessly and the page is Super
Admin only).

### Web

- `/admin/cases`: filter panel (collapsible), sort + direction, the table, "Load more" (cursor). Filters live
  in the URL query string so a view can be bookmarked and shared. Row click → existing `/admin/cases/[id]`.
- `/admin/audit`: same pattern. Row expands to show metadata as key/value pairs. Target links: `CASE` →
  `/admin/cases/{id}`, `USER` → `/admin/users?q=<email>` when known (the users page starts reading `q` from the
  URL), `AUDIT_EVENT` → `/admin/audit?id=<id>`; other targets plain text. A corrected row shows "Corrected" linking
  to its correction.
- `/admin/cases/[id]` gains a "History" link to `/admin/audit?caseId={id}` (Super Admin only).
- Side nav: "All Cases" (moderators and up), "Audit Log" (Super Admin).
- Timestamps shown and entered in the browser's local time and sent as UTC; last-seen dates sent as plain dates.

## Left to the builder

- Query construction (JPA Criteria, jOOQ-free native SQL or `JdbcClient`); module placement (cases list in
  `governance` beside review, audit search in `shared/audit` behind a public interface).
- Cursor class shape (a generalised `SeekCursor` or a sibling).
- Exact filter panel layout, within the existing admin design language.

## Tests

- Authorization: anonymous 401, registered user 403, moderator 200 on cases / 403 on audit, Super Admin 200.
- Keyset: a property test that pages through a random set of cases for every sort and direction and gets each
  matching row exactly once, in order, including ties on the sort value.
- Each filter narrows correctly; date bounds are inclusive/exclusive as documented; cursor/sort mismatch → 400.
- No list row contains sensitive fields (projection test).
- `EXPLAIN` checks that the default case sort and the default audit query use an index scan, not a seq scan.
- Reporter search: moderator 403, Super Admin finds only that reporter's cases. Name `q` under 3 characters → 400;
  `%` and `_` match literally.
- `caseId` history includes a file-access event; `correctedBy` is set on a corrected event.
- Audit filters (action, actor email, SYSTEM, role, target, dates) and the actions endpoint.
- E2E: a moderator finds a closed case by name and date range and opens it; a Super Admin filters the audit
  log to that case's history.
