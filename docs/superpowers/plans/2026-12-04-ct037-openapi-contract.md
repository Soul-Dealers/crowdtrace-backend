# CT-037 OpenAPI Contract Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** a complete, snapshot-pinned OpenAPI contract that CI checks for drift and breaking changes, plus a frontend integration guide.
**Architecture:**
- Tests over the live `/v3/api-docs` (rules, snapshot equality) plus response validation against the snapshot.
- CI regenerates `schema.ts` from the snapshot, and oasdiff gates breaking changes.

**Tech Stack:** springdoc, JUnit 5, MockMvc, Atlassian openapi-request-validator 3.0.0, openapi-typescript, oasdiff.
**Spec:** `docs/superpowers/specs/2026-12-04-ct037-openapi-contract-design.md`

## Global Constraints
- No Claude attribution in commits or PRs.
- Never edit an existing check to make it pass.
- A changed test must fail without its change (verify by reverting).
- Audit stays append-only (untouched here).
- The spec follows behaviour. A behaviour change needs Edem's approval.

## Review Focus
1. Snapshot nondeterminism (map order, server URL, profile-dependent beans) makes CI flaky.
2. A route missing from `POLICY` or `publicEndpoints` silently skips the 401 and 403 rules.
3. The validator ignores extra properties, so a leaked private field passes. The exact-keys check must catch it.
4. The oasdiff job compares against the wrong base ref, or passes when the snapshot is missing on both sides.
5. A regenerated `schema.ts` changes a type the web app relies on (typecheck must run).

### Task 1: Snapshot and client generation
**Files:**
- Create `src/test/java/com/souldealers/crowdtracebackend/OpenApiSnapshotTest.java` and `docs/api/openapi.json`.
- Modify `apps/web/package.json` (`api:types` reads `../../docs/api/openapi.json`) and `.github/workflows/verify.yml` (web job: `pnpm api:types`, then prettier, then `git diff --exit-code apps/web/src/lib/api/schema.ts`).

**Steps:**
- [ ] Test `liveSpecMatchesCommittedSnapshot`: GET `/v3/api-docs`, canonicalize (sort object keys recursively, 2-space pretty print, trailing newline), compare with the file. On mismatch, write `target/openapi.actual.json` and fail naming the update flag. With `-Dopenapi.snapshot.update=true`, write the file instead.
- [ ] Run without a file: expect FAIL. Run with the update flag, then without it: expect PASS. Run twice to show it is stable.
- [ ] `pnpm api:types` plus prettier: `schema.ts` diff is empty or only reflects the snapshot.
- [ ] Commit `test(api): pin the OpenAPI contract in a committed snapshot [CT-037]`.

### Task 2: Contract rules and gap fill
**Files:**
- Create `src/test/java/com/souldealers/crowdtracebackend/OpenApiRulesTest.java`.
- Modify `OpenApiConfig.java` and controller annotations where the gaps live.
- Make `RouteAuthorizationMatrixTest.POLICY` and `Access` package-private (no assertion change).

**Steps:**
- [ ] Rules as in spec §2. Each rule collects all violations and asserts that the list is empty, so one run lists every gap.
- [ ] Run: expect FAIL listing the 11 missing descriptions and the error gaps.
- [ ] Fill the gaps. Tighten `ProblemDetail`: `required` holds the fields every error path sets (check `GlobalExceptionHandler` and `ProblemDetailAuthenticationEntryPoint`); `errors` uses `additionalProperties: {type: array, items: string}`.
- [ ] Run: PASS. Revert one gap: FAIL.
- [ ] Update the snapshot, regenerate `schema.ts`, run `pnpm typecheck`.
- [ ] Commit `docs(api): document every operation's auth and errors; tighten ProblemDetail [CT-037]`.

### Task 3: Response contract smoke tests
**Files:**
- Create `src/test/java/com/souldealers/crowdtracebackend/OpenApiResponseContractTest.java`.
- Modify `pom.xml`: test dependency `com.atlassian.oai:openapi-request-validator-mockmvc:3.0.0`.

**Steps:**
- [ ] Validate against `docs/api/openapi.json`:
  - public list and detail 200, with exact keys equal to the schema's properties;
  - login 400 with `errors`;
  - admin cases 401 (guest), 403 (registered) and 200 (moderator);
  - a lifecycle 409;
  - a 429;
  - photo 302 with `Location`;
  - upload 413 over real HTTP (RANDOM_PORT).
- [ ] Prove it can fail: drop a documented field from the snapshot copy used in a scratch run, or add a leaked key. Expect FAIL.
- [ ] If the validator rejects 3.1 constructs, rule on networknt and ledger the ruling.
- [ ] Any real spec and behaviour mismatch: fix the spec. If the behaviour is wrong, stop and ask.
- [ ] Commit `test(api): validate representative responses against the contract [CT-037]`.

### Task 4: Breaking-change gate
**Files:** create `.github/workflows/api-contract.yml`.
- [ ] On `pull_request` (types opened, synchronize, reopened, labeled, unlabeled):
  - check out with fetch-depth 0;
  - if `origin/${base}` has no `docs/api/openapi.json`, print a notice and exit 0;
  - otherwise run a pinned oasdiff `breaking --fail-on ERR` from base to head;
  - skip the failure when the label `api-breaking-approved` is present.
- [ ] Verify locally with the oasdiff binary or Docker: a removed property is reported as breaking, and an added optional property is not.
- [ ] Commit `ci(api): fail PRs on unapproved breaking contract changes [CT-037]`.

### Task 5: Frontend integration guide and bookkeeping
**Files:**
- Create `docs/api/frontend-integration.md`.
- Modify `docs/changelog.md`, `docs/TASKS_INDEX.md` (tick CT-037), `docs/tasks/phase_7_operations.md`, and `CLAUDE.md` (Commands: the snapshot update and `pnpm api:types`).
- [ ] Write the guide per spec §5. Every error code comes from `GlobalExceptionHandler`, and the role matrix from `POLICY`.
- [ ] Commit `docs(api): frontend integration guide [CT-037]`.

Final: full `./mvnw test`, `pnpm typecheck`, lint and unit tests; Codex review; PR against `dev`.

### Task 6: Hosted docs (GitHub Pages)
Edem wants the contract hosted for the frontend developer and their agent.

**Files:**
- Create `docs/api/index.html`: a landing page with an interactive reference (Scalar, pinned CDN version, reading `openapi.json`).
- Create `docs/api/guide.html`: renders `frontend-integration.md` client-side.
- Create `docs/api/llms.txt`: an agent entry point with absolute links to the spec, the guide and the product spec.
- Create `.github/workflows/api-docs.yml`: on push to `dev` touching `docs/api/**`, plus manual dispatch. It uploads `docs/api` as a Pages artifact and deploys it.

**Steps:**
- [ ] Serve `docs/api` locally: the reference renders every tag, the guide renders, and every link in `llms.txt` resolves.
- [ ] After merge: enable Pages (build type: workflow) and allow `dev` in the github-pages environment, but only after asking Edem. Then confirm that the live URL serves `openapi.json`.
- [ ] Commit `docs(api): host the contract and guide on GitHub Pages [CT-037]`.
