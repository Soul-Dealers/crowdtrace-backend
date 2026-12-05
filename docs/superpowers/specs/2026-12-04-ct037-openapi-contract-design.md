# CT-037: OpenAPI contract and frontend integration docs (design)

## Why
The web app's client is generated from `/v3/api-docs`. At runtime the API is consistent: every error is RFC 9457
problem details with `code` and `correlationId`. The spec does not say so:
- 26 of the 61 operations document no error responses;
- 11 operations have no description;
- `ProblemDetail` requires no fields and leaves `errors` untyped.

Nothing ties the committed `schema.ts` to the backend, and nothing flags a breaking change. CT-037 makes the
contract complete, checked and reviewable before launch.

## Goals
- Every operation documents its summary, description, tag, auth and the errors that can actually occur.
- The contract lives in a committed snapshot. The web client is generated from it. Drift fails the build.
- Breaking changes fail CI until a reviewer approves them explicitly (Edem chose option B: oasdiff).
- Representative real responses are validated against the snapshot.
- A frontend integration guide.

## Non-goals
- Restructuring `OpenApiConfig`.
- API versioning.
- Changing runtime behaviour, except where a test shows the spec and the behaviour disagree; the spec is then fixed to match.

## Approaches
- **A. Snapshot diff only:** a reviewer judges each diff.
- **B (chosen). Snapshot plus oasdiff in CI:** it fails on breaking changes and needs an explicit approval label.

## Design
1. **Snapshot.** `docs/api/openapi.json` is canonical JSON (sorted object keys, array order kept).
   - `OpenApiSnapshotTest` fails when the live spec differs from the snapshot.
   - `-Dopenapi.snapshot.update=true` rewrites the snapshot.
   - `pnpm api:types` generates `schema.ts` from the snapshot, so no running backend is needed.
   - The CI web job regenerates `schema.ts` and fails if it shows a git diff.
2. **Rules.** `OpenApiRulesTest` checks every operation in the live spec. Roles come from the existing
   `RouteAuthorizationMatrixTest.POLICY`, and public routes from `SecurityConfig.publicEndpoints`. Rules:
   - summary, description, tag and a unique operationId;
   - public routes have `security: []`;
   - protected routes document 401; REGISTERED, MODERATOR and SUPER_ADMIN routes also document 403;
   - an operation with parameters or a body documents 400;
   - every 4xx and 5xx response is `application/problem+json` with `ProblemDetail`;
   - every `$ref` resolves.

   `ProblemDetail` requires only the fields every error path sets. `errors` is typed as a map from field name to a list of strings.
3. **Response contract.** MockMvc results are validated against the snapshot with Atlassian
   `openapi-request-validator-mockmvc` 3.0.0, or networknt if that does not fit. Cases:
   - public list and detail;
   - login 400;
   - admin cases 401, 403 and 200;
   - a lifecycle 409;
   - a 429;
   - the photo 302 with `Location`;
   - a real-HTTP upload 413.

   Public responses carry exactly the documented properties, so a leaked field fails.
4. **Breaking changes.** A separate `api-contract.yml` workflow runs on PRs, including label changes. oasdiff compares
   the base branch's snapshot with the PR's. Breaking findings fail the check unless the PR has the label
   `api-breaking-approved`. If the base branch has no snapshot, the check passes with a notice.
5. **Guide.** `docs/api/frontend-integration.md` covers:
   - auth (bearer JWT, no refresh, ADR-002) and the role matrix;
   - the error code table;
   - offset vs cursor paging and cursor termination;
   - filter encoding;
   - lifecycle 409s;
   - uploads, signed URLs and redirects;
   - public vs admin-only fields;
   - omitted vs null fields;
   - date and time formats;
   - IDs within JavaScript's safe integer range;
   - enum growth;
   - CORS;
   - how to regenerate the client.

## Left to the builder
The required `ProblemDetail` fields (whatever every error path sets), the oasdiff version pin, and how 429 is triggered in the tests.
