# Release readiness (CT-039)

**Verified on:** 2026-12-07, branch `feat/CT-039-release-verification` off `dev` at `3f0b7d13`.

This records what was verified before the MVP launch, how, and what is still open. **The automated verification
is complete. CT-039 stays open, and launch is not authorised,** until the owner items in
[Before public launch](#before-public-launch) are done or waived. Those include manual moderator QA, the launch
smoke on the real server and two open decisions.
A gate passes only with evidence below. Only the product owner can grant a waiver, and it is recorded here with
their name and date.

## Suites run

| Suite | Command | Result |
|---|---|---|
| Backend unit, integration, security, architecture, OpenAPI contract | `./mvnw verify` | Pass (1,654 tests, 0 failures) |
| Web types | `pnpm typecheck` | Pass |
| Web lint | `pnpm lint` | Pass |
| Web unit and property | `pnpm --filter web test` | Pass (48 tests) |
| Web production build | `pnpm --filter web build` | Pass |
| End-to-end (real backend, embedded PostgreSQL, Chromium) | `CI=1 pnpm --filter web test:e2e` (production build, as CI runs it) | Pass (41 tests) |

## Blueprint end-to-end scenarios

From [blueprint.md, End-to-End Scenarios](../blueprint.md). Test paths are under `src/test/java/.../` (backend)
and `apps/web/e2e/` (browser).

| Scenario | Proven by |
|---|---|
| Reporter: register → submit case → upload report → consent | Browser: `release-journeys.spec.ts` (submit with report and consent; nothing public before review). Backend: `AuthenticationLifecycleTest` (registration, OTP activation), `CaseSubmissionEndpointTest` (refused or outdated consent writes no case), `CaseFileUploadEndpointTest` |
| Moderator: review → approve → case appears publicly | Browser: `release-journeys.spec.ts`. Backend: `ReviewAuditTest` (one `CASE_APPROVED` audit event per approval; a refused transition writes none), `PublicCaseEndpointTest` |
| Community: browse → comment → follow → notification | Browser: `release-journeys.spec.ts` (follow, then the follower is notified of a status change), `public-cases.spec.ts`, `discussion-count.spec.ts`. Backend: `CommentEndpointTest`, `FollowEndpointTest`, `InAppNotificationEndpointTest` |
| Moderator: reported comment → review → remove → audit | Browser: `moderation.spec.ts`. Backend: `ModerationDecisionTest` (one audit event per removal), `ModerationAuditFailureTest` |
| Reporter: update status → followers notified → reporter email sent | Followers: browser `release-journeys.spec.ts`; backend `InAppNotificationEndpointTest.aStatusChangeNotifiesFollowersButNotTheReporterWhoMadeIt`. Email: the reporter is emailed when **a moderator** changes the status (`ReporterStatusEmailTest.aModeratorStatusChangeEmailsOnlyTheReporter`); the reporter's own change sends them no email (`theReportersOwnChangeSendsNoEmail`). This differs from the blueprint wording on purpose: the reporter made the change |
| Operator: closed case reaches retention date → sensitive data deleted | Backend: `RetentionJobTest` (dry run deletes nothing; delete run cleans and records; failures fail the run), `CaseSensitiveDataCleanerTest`, `RetentionCutoffsTest`, `PublicApiLeakTest.aResolvedCaseCleanedByRetentionStillExposesOnlyThePublicProjection` |
| Edge: duplicate warning | `DuplicateDetectionServiceTest`, `DuplicateMatcherTest`. Detection runs after the submission commits and a failure is only logged, so it never stops a submission (`DuplicateDetectionListener`) |
| Edge: minor priority | `ReviewQueueFilterTest`, `ReviewEndpointTest` |
| Edge: invalid transition | `CaseStatusUpdateTest`, `CaseLifecyclePolicyTest` (every outcome cell, stale versions, foreign cases) |
| Edge: takedown | `CaseTakedownTest` (taken-down cases are not public or editable) |
| Edge: failed email | `NotificationRetryTest` (retried and sent once, capped, crash-stranded deliveries recovered), `ReporterStatusEmailTest.aProviderFailureIsLoggedWithoutTheAddress` |
| Provider failure: storage, database | `S3HealthIndicatorTest`, `DependencySamplerTest`, `RetentionJobTest.aFailedObjectRemovalFailsTheRun`, `RateLimitStoreFailurePolicyTest` |

## Checklists

### Security

| Check | Evidence |
|---|---|
| Every route has a declared access level, checked server-side | `RouteAuthorizationMatrixTest`, `AuthorizationMatrixTest`, `MethodAuthorizationAnnotationTest` |
| Password hashing; no account enumeration | `AuthenticationLifecycleTest`, `AccountEnumerationTest`, `RateLimitEnumerationParityTest` |
| Tokens revoked on logout and deactivation; a role change applies on the next request without signing in again | `SessionInvalidationTest`, `TokenRevocationRaceTest`, `admin-users.spec.ts` |
| Rate limits on auth and uploads | `IdentityRateLimitGuardTest`, `CaseUploadRateLimitGuardTest`, `IpRateLimitInterceptorTest` |
| Upload type detected from content, not the name; size and count limits | `FileContentInspectorTest`, `CaseFilePropertiesTest`, `CaseFileUploadServiceTest` |
| CORS limited to the configured origin | `CorsPreflightTest` |

### Privacy

The field-by-field evidence for counsel is in [privacy/policy-references.md](../privacy/policy-references.md).

| Check | Evidence |
|---|---|
| Public responses carry only public fields, including error bodies | `PublicApiLeakTest`, `CaseProjectionContractTest` |
| Police reports are private; access is by one-minute signed link and audited | `CaseFileAccessEndpointTest`, `S3FileStorageSigningTest` |
| Photo location and device data are removed | `PhotoMetadataStripperTest` |
| Sensitive values never reach logs | `LogRedactionTest`, `ResendNotificationLoggingTest` |
| Audit table is append-only in the database | `AuditImmutabilityMigrationTest` |

### Accessibility

| Check | Evidence | Status |
|---|---|---|
| Automated WCAG 2.1 A/AA scan (serious and critical) of public, signed-in and moderator screens at desktop and phone widths | `accessibility.spec.ts` | Pass, after fixes (below) |
| Keyboard-only pass: report form, login, moderation decisions, comment reports, notifications | Manual | **Not run** (owner) |
| Screen-reader pass (VoiceOver or TalkBack) on the same screens | Manual | **Not run** (owner) |
| Slow connection: report submission on a throttled 3G profile | Manual | **Not run** (owner) |

Fixed on the way:

- Subtle grey text (`--text-subtle`) was 3.6:1 against the panels; raised to `#8a8b8c` (at least 4.5:1 on every
  surface).
- Solid red buttons put white text on `#ff383c` (3.6:1); they now use `--destructive-strong` `#d92d20` (4.8:1).
  The bright red stays for error text on dark backgrounds.
- The mobile Call button put white text on orange (2.6:1); it now uses black text, like the brand button.
- The logo link and the emergency-number copy buttons announced names that left out their visible text.

### Performance

The spec sets no numeric target beyond pagination and non-blocking background work (product spec §10).

| Check | Evidence |
|---|---|
| Public search answers under 50 ms median on a seeded dataset, thumbnails included | `PublicCaseSearchPerformanceTest` |
| Public, home, admin and audit queries use their indexes | `PublicCaseQueryPlanTest`, `HomeCaseQueryPlanTest`, `AdminCaseSearchQueryPlanTest`, `AuditEventSearchQueryPlanTest`, `PublicSightingQueryPlanTest` |
| Email and in-app fan-out do not block the request | `ReporterStatusEmailTest.aSlowProviderDoesNotHoldUpTheRequest`, `NotificationRetryTest.aFailedInAppFanOutLeavesTheRequestAloneAndIsRetried` |
| Duplicate detection cannot fail a submission | It runs after commit and its failures are only logged. It still runs on the request thread, so a slow match adds to the submission's response time. Acceptable at pilot volume; make it asynchronous if submissions slow down |
| Pagination everywhere lists grow | `PublicCaseCursorTest`, `AdminCaseCursorTest`, `CasePageRequestsTest` |

Not done: a load test against the production server. With a single VPS and pilot traffic, it is left to the
launch smoke (below) and the Grafana dashboard. Revisit before any campaign that could bring a traffic spike.

## Release gates

From [TASKS_INDEX.md, Release gates](../TASKS_INDEX.md#release-gates).

| Gate | Status |
|---|---|
| All P0 issues are closed or explicitly waived | **Open: CT-039 itself**, until the owner items below are done or waived. CT-001..CT-035, CT-037, CT-038 are done. CT-036 (analytics) is P1 and not built, so it is not a P0 blocker |
| Public, authenticated-user, reporter, moderator and Super Admin boundaries are tested | Pass: `RouteAuthorizationMatrixTest`, `CaseProjectionContractTest`, `PublicApiLeakTest` |
| No case becomes public without human approval and an audit event | Pass: `ReviewAuditTest`, `release-journeys.spec.ts` |
| Sensitive files use private storage and time-limited authorised access | Pass in tests. Real S3 is proven at launch (`launch.md` §5.2) |
| Retention cleanup is dry-run capable, retry-safe, observable and legally reviewed | Code: pass (`RetentionJobTest`, `retention-recovery.md`). **Legal review: open** |
| Unit, integration, security and end-to-end scenarios pass | Pass: suites above |
| OpenAPI, environment setup, moderator procedures, privacy references and runbooks exist | Pass: `docs/api/openapi.json`, `runbooks/environment.md`, `runbooks/moderator.md`, `privacy/policy-references.md`, `runbooks/launch.md`, `deploy-and-rollback.md`, `incident.md`, `retention-recovery.md` |
| Ghana Data Protection Commission registration and legal review complete | **Blocked: owner action** |

## Open decisions

From [TASKS_INDEX.md, Open decisions](../TASKS_INDEX.md#open-decisions-that-affect-issues).

| Decision | Resolution |
|---|---|
| Authentication token model | Resolved: short-lived access tokens with logout revocation, no refresh token ([ADR-002](../decisions/ADR-002-token-lifecycle.md)) |
| Transactional email provider and sender domain | Resolved: Resend; the sender domain is set at launch (`launch.md` §1.3) |
| S3 bucket layout, file limits, photo delivery | Resolved: generated keys in a private bucket; 10 MB a file, 5 photos a case; public photos by short signed redirect (CT-015, CT-023, CT-030) |
| Ghana region taxonomy | Resolved: the fixed list of 16 administrative regions |
| Moderator review targets, escalation, correction and takedown | Partly: escalation, correction and takedown are in `moderator.md`. **Review-time targets (for example, minors within N hours) are not set: owner decision** |
| Final consent and legal wording; DPC launch requirements | **Open: owner and counsel.** Consent version `v1` is not yet tied to approved wording |

## Before public launch

Owner actions. None can be done or waived in code.

1. **Data Protection Commission registration** under Act 843.
2. **Legal review** of the consent wording behind `v1`, the privacy notice, the retention windows, and the open
   questions in `privacy/policy-references.md`.
3. **Moderator review-time targets** written into `moderator.md`.
4. **Manual moderator QA** on the production build. Have a moderator who did not build it run "Daily work" in
   `moderator.md` end to end: review, approve, reject, take down, restore, comment report, verification.
5. **Manual accessibility passes** in the Accessibility table.
6. **Launch smoke** on the real server: `launch.md` §3 and §5. This is the integration-environment test that
   proves real email, S3 private files, CORS, alert email and backups. The local suites use in-memory storage
   and a stub email address, so they cannot prove those.
