# LastSeen API: frontend integration guide

LastSeen is a missing-persons registry for Ghana. Anyone can browse approved cases and their discussion. A
registered user can submit a case, which a moderator reviews before it is published. Registered users can also
comment, follow cases, get notifications and ask for a verified badge (police, NGO or subject-matter expert).
Moderators review cases, correct outcomes, take cases down and moderate reported comments. Super Admins manage
accounts, roles, verification grants and the audit log.

This guide covers the rules that apply across the API. The reference lists every endpoint, field and error:

| What | Where |
|---|---|
| Interactive reference | https://soul-dealers.github.io/lastseen/ |
| This guide | https://soul-dealers.github.io/lastseen/guide.html (Markdown: `frontend-integration.md`) |
| OpenAPI 3.1 document | https://soul-dealers.github.io/lastseen/openapi.json (in the repository: `docs/api/openapi.json`; a running backend serves it at `/v3/api-docs`) |
| Summary for coding agents | https://soul-dealers.github.io/lastseen/llms.txt |

`openapi.json` is generated from the code and checked against every response the backend's test suite sees, so
it matches what the API sends.

## Paths and roles

| Prefix | Who calls it |
|---|---|
| `/api/public/...` | Anyone, no token |
| `/api/v1/auth/...` | Sign-up, sign-in and account recovery without a token; profile and logout with one (`GET /api/v1/auth/users` is Super Admin only) |
| `/api/user/...`, `/api/v1/verification-requests` | Registered users (Moderators and Super Admins too) |
| `/api/v1/admin/...` | Moderators and Super Admins; account, verification-grant, retention and audit routes are Super Admin only |

Each operation in the reference says which role it needs. Without a token, a protected route returns `401`. With
a token whose role is too low, it returns `403`.

## Authentication

1. `POST /api/v1/auth/signup` creates a pending account and emails a 6-digit code.
2. `POST /api/v1/auth/verify-otp` activates the account (`resend-otp` sends a new code).
3. `POST /api/v1/auth/login` returns `data.token`, a JWT, with the user's `role` and `displayName`.
4. Send `Authorization: Bearer <token>` on every call that needs a signed-in user.

There is no refresh token (ADR-002). A token expires after 30 days. It also stops
working after `POST /api/v1/auth/logout`, after a password reset and when the account's status changes. Treat any
`401` on a signed-in call as "session over": clear the token and send the user to sign in. `GET /api/v1/auth/me`
returns the current user.

## Responses

A success body is an envelope:

```json
{ "success": true, "message": "Case found", "data": { }, "errors": null }
```

Read `data`. Every property the reference lists for a success body is always present. A property whose type
includes `null` is sent as `null` when there is no value; it is never left out. Clients should ignore properties
they don't know; new ones may be added.

Two exceptions: `GET /api/public/cases/{caseId}/photos/{fileId}` answers `302` with a `Location` header, and a
few actions answer `204` with no body. The reference shows each.

## Errors

Every error is `application/problem+json` (RFC 9457):

```json
{
  "type": "urn:lastseen:problem:validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid",
  "instance": "/api/user/cases",
  "code": "VALIDATION_FAILED",
  "correlationId": "4f1c...",
  "errors": { "fullName": ["must not be blank"] }
}
```

Branch on `code`, not on `title` or `detail`. `detail` is safe to show the user. `errors` appears only on
`VALIDATION_FAILED` and maps a field name to its messages. Quote `correlationId` in bug reports. Read it from the
body: the `X-Correlation-ID` header carries the same value, but browsers can't read it cross-origin.

| Code | Status | Meaning |
|---|---|---|
| `VALIDATION_FAILED` | 400 | A field is invalid; see `errors` |
| `INVALID_REQUEST` | 400 | A parameter, part or value is wrong or missing |
| `MALFORMED_REQUEST` | 400 | The body is not readable JSON |
| `UNAUTHORIZED` | 401 | No token, or the token is expired or revoked |
| `FORBIDDEN` | 403 | The role is too low, or the item isn't yours |
| `RESOURCE_NOT_FOUND` | 404 | No such item, or it isn't visible to you |
| `METHOD_NOT_ALLOWED` | 405 | The path exists but not with this HTTP method |
| `CONFLICT` | 409 | The item's state or version forbids the action |
| `PAYLOAD_TOO_LARGE` | 413 | The upload is over 10 MB |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | The body's `Content-Type` is wrong (send `application/json`, or `multipart/form-data` for uploads) |
| `RATE_LIMIT_EXCEEDED` | 429 | Too many attempts; wait and retry |
| `RATE_LIMIT_UNAVAILABLE` | 503 | Rate limiting is down; retry in a few seconds |
| `FILE_ACCESS_UNAVAILABLE` | 503 | File storage can't sign a download link right now |
| `INTERNAL_ERROR` | 500 | Unexpected; report it with `correlationId` |

New codes may be added; show `detail` for a code you don't know.

## Lists

Lists come in two shapes, and the reference says which one each endpoint uses.

**Cursor lists** (public cases, comments, follows, notifications, admin cases, users and audit events):

```json
{ "content": [], "size": 20, "hasNext": true, "nextCursor": "eyJ..." }
```

Pass `nextCursor` back as `cursor` with the same filters to get the next page. A cursor is opaque; don't build or
change one. `size` sets how many items come back; its default and limit differ by list (most allow up to 50,
admin cases and audit events up to 100). Cursor lists only go forward.

**Page lists** (my cases, review queue, comment moderation queue, verification requests, user list):

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 41, "totalPages": 3, "last": false }
```

`page` starts at 0.

Filters are query parameters, documented per endpoint. Filters on a date (`lastSeenFrom`, `approvedFrom`) take `YYYY-MM-DD`; filters on a timestamp (`submittedFrom`, `from`) take a UTC timestamp such as `2026-12-04T00:00:00`.

## Changing a case: versions and 409

A case has a version number: `version` on the reporter's own case, `caseVersion` on review and lifecycle
responses. Every action that changes a case (approve, reject, change status, closing statement, takedown, restore,
add photos) takes `expectedCaseVersion` in its body. If someone else changed the case first, the call fails with
`409 CONFLICT`: fetch the case again, show the user what changed and let them retry. A `409` also means the action
doesn't fit the case's state, for example approving a case that was already decided.

Case states:

- `reviewStatus`: `SUBMITTED` (or `UNDER_REVIEW`) until a moderator decides, then `APPROVED` or `REJECTED`. An
  approved case can be `TAKEN_DOWN` and later restored.
- `caseStatus` (approved cases only, otherwise `null`): `MISSING`, `FOUND_SAFE`, `FOUND_DECEASED`, `CLOSED`.

## Files

1. Upload each file first with `POST /api/user/case-files` (`multipart/form-data`: `file`, `purpose`, optional
   `sha256`). `purpose` is `REPORT` (a private police or incident report: PDF, JPEG or PNG) `PHOTO` (a public
   photo: JPEG or PNG), `SIGHTING_PHOTO` (private: JPEG or PNG) or `VERIFICATION_EVIDENCE` (a private badge photo or
   certificate: PDF, JPEG or PNG, sent as `evidenceFileId` with `POST /api/v1/verification-requests`). The limit is 10 MB per file and 20 uploads a day per user.
2. Send the returned file ids when you submit the case (`POST /api/user/cases`) or add photos to it.

To show a public photo, use `GET /api/public/cases/{caseId}/photos/{fileId}` directly as the `<img src>`. It
redirects to a short-lived signed URL, so don't cache the redirect target. Location, time and device data are
removed from photos at upload.

Moderators open private evidence through `GET /api/v1/admin/review/cases/{id}/files/{fileId}/url`, and verification
evidence through `GET /api/v1/admin/verification-requests/{id}/evidence/url`. Both return
`{ url, expiresAt }`. Anyone holding that URL can download the file until `expiresAt`, so don't store or share it.

## Public and private fields

Public endpoints (`/api/public/...`) only send what is safe to publish: the person's name, age, gender, region,
last-seen details, description, photos, status and the reporter's public contact number. Commenters appear as a
`PublicUserResponse` (display name, avatar seed and badge), never with an email or account id.

Sensitive details (`sensitiveDetails`), review status and history, evidence files, duplicate matches, reporter
emails, comment reports and the audit log only appear on the reporter's own case (`/api/user/cases/{id}`) or on
admin endpoints. Each schema in the reference lists exactly the fields it sends.

## Data formats

- **Timestamps** (`submittedAt`, `approvedAt` and so on) are UTC with no offset, for example
  `2026-12-04T09:30:00`, and are documented with the format `local-date-time`. JavaScript's `Date` reads a string
  with no offset as local time, so append `Z` before parsing: `new Date(value + 'Z')`. The one exception is
  `expiresAt` on signed file URLs, which includes its offset.
- **Dates** (`lastSeenDate`, `lastSeenFrom`) are `YYYY-MM-DD`.
- **IDs** are integers; they fit safely in a JavaScript number.
- **Enums** may gain values. Handle a value you don't know (show it as-is or as "Other") instead of failing.

## CORS

The backend only accepts browser calls from origins on its allowlist (`CORS_ALLOWED_ORIGINS`). Ask the backend
team to add your origin, including each preview-deployment pattern.

## Generating a client

The OpenAPI document is the contract, so generate types from it instead of writing them by hand. The web app in
`apps/web` uses `openapi-typescript` to generate types and `openapi-fetch` to call the API:

```bash
pnpm api:types   # regenerates apps/web/src/lib/api/schema.ts from docs/api/openapi.json
```

Other generators work too. `local-date-time` is a LastSeen format, so a generator treats it as a plain string.

## How the contract changes

- The backend commits `docs/api/openapi.json`. A test fails if the code and the file drift apart, so the file
  changes in the same pull request as the code.
- CI compares each pull request's contract with the target branch using `oasdiff`. A breaking change fails the
  check: a removed endpoint, field or enum value, a newly required request field, or a changed type. It passes
  only once the change has been agreed with the frontend and the PR carries the `api-breaking-approved` label,
  added after the latest push. A push makes an earlier approval stale, so the change is approved again after each push.
- Additive changes ship without notice: new endpoints, new optional request fields, new response fields, new
  enum values and new error codes. Build the client to tolerate them, as described above.
