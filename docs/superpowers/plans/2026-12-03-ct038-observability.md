# CT-038 Observability (PR 1) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox syntax.

**Goal:** Prometheus metrics on an internal management port, sampled dependency health, email send counters, a
flow-level log-redaction test, and a provisioned Prometheus + Grafana stack that emails alerts through Resend.

**Architecture:** Actuator moves to port 8081 (Docker network only). A scheduled sampler turns health indicators
into gauges so scrapes never touch the database or S3. Grafana provisions datasource, dashboard, alert rules and
contact points from files under `ops/monitoring/`.

**Tech Stack:** Spring Boot 4.1 Actuator, Micrometer Prometheus registry, AWS SDK v2, Prometheus v2.55, Grafana 11.

**Spec:** `docs/superpowers/specs/2026-12-03-ct038-observability-design.md`

## Global Constraints

- Port 8080 must not serve `/actuator/**`; 8081 serves `health` and `prometheus` anonymously.
- Metric names: `crowdtrace.dependency.up{dependency=db|s3}`, `crowdtrace.monitoring.sampled_at`,
  `crowdtrace.retention.mode{mode}`, `crowdtrace.email.sends{outcome=sent|failed}`; existing
  `notification.deliveries.exhausted`, `retention.last_run.failed`, `retention.last_run.success_timestamp`.
- No scrape-time database or S3 call. Each sampled check has a 5 s timeout and must not hold the shared scheduler thread longer.
- Logs never contain emails, OTPs, tokens, passwords or phone numbers.

## Review Focus

1. Database hangs (connection timeout 30 s): sampler marks `db` down within ~5 s and other scheduled jobs keep running.
2. App started with in-memory storage (no S3 bucket): no `s3` indicator, so the `s3` gauge reports nothing rather than 0 forever.
3. Restart: email counters reset to 0; alert uses `increase()`.
4. Retention in DRY_RUN/OFF: no retention alert can fire.
5. Grafana provisioning that loads but has a typo in a query: the smoke check asserts each rule's query evaluates.

---

### Task 1: Management port and Prometheus endpoint
**Files:** `pom.xml`, `application.yaml`, `SecurityConfig.java`; Test: `ManagementEndpointTest` (RANDOM_PORT, `management.server.port=0`).
- [ ] Test: anonymous GET `http://localhost:{mgmt}/actuator/prometheus` → 200 containing `notification_deliveries_exhausted`; `/actuator/health` on mgmt → 200 with `components`; GET `/actuator/prometheus` and `/actuator/health` on the app port → 404.
- [ ] Run, expect FAIL (no prometheus endpoint).
- [ ] Add `micrometer-registry-prometheus`; `management.server.port: ${MANAGEMENT_PORT:8081}`, exposure `health,prometheus`, `show-details: always`; permit `/actuator/**` in `SecurityConfig` (comment: reachable only on the management port). Update `RouteAuthorizationMatrixTest`/docker healthcheck if they reference actuator paths.
- [ ] Run, expect PASS. Commit `feat(ops): serve metrics and health on an internal management port [CT-038]`.

### Task 2: S3 health and dependency sampler
**Files:** Create `casefile/internal/storage/S3HealthIndicator.java` (bean only with `S3FileStorage`), `shared/monitoring/DependencySampler.java`; Test: `S3HealthIndicatorTest`, `DependencySamplerTest`.
- [ ] Tests: indicator UP when `headBucket` returns, DOWN (no exception text in details) when it throws; sampler sets `crowdtrace.dependency.up{db}`=1 with a live DB, 0 when the db check blocks past the timeout (check function that sleeps), finishes within ~6 s, sets `sampled_at`; no `s3` series when no `s3` indicator exists.
- [ ] Run, expect FAIL.
- [ ] Implement: sampler `@Scheduled(fixedDelay 30 s)`, runs each named health contributor (`db`, `s3`) on a small executor with `get(5, SECONDS)`; gauges read cached values.
- [ ] Run, PASS. Commit `feat(ops): sample database and S3 health into gauges [CT-038]`.

### Task 3: Cached retention gauges and mode gauge
**Files:** `RetentionRunLog.java`, `RetentionJob.java`; Tests: `RetentionRunLogTest`, `RetentionJobTest`.
- [ ] Tests: gauge values change only after `refresh()`; a DB error during `refresh()` keeps the last values; `crowdtrace.retention.mode{mode=DRY_RUN}`=1 and others 0. Existing gauge tests call `refresh()` before reading (behavior change: values are now sampled).
- [ ] Run, expect FAIL.
- [ ] Implement `refresh()` (`@Scheduled` 30 s, query timeout 5 s) storing into fields; mode gauge registered in `RetentionJob`.
- [ ] Run, PASS. Commit `feat(ops): sample retention gauges and expose retention mode [CT-038]`.

### Task 4: Email send counter
**Files:** `ResendEmailService.java`; Test: `ResendEmailServiceMetricsTest` (local HTTP stub, as `ResendNotificationLoggingTest`).
- [ ] Test: a 200 increments `outcome=sent`; a 500 and a connection refusal each increment `outcome=failed`.
- [ ] Run FAIL → implement (MeterRegistry constructor arg) → PASS. Commit `feat(ops): count email sends by outcome [CT-038]`.

### Task 5: Flow-level log redaction test
**Files:** Test `LogRedactionTest` (DEBUG logging for `com.souldealers`, `OutputCaptureExtension`).
- [ ] Signup, verify OTP, login, request + complete password reset, submit a case with a phone number; capture OTP/reset codes via the mocked `NotificationService`. Assert output contains none of: email, password, OTP, reset code, JWT, phone number.
- [ ] Revert check: temporarily log the email in one path, confirm FAIL, restore. Commit `test(ops): no personal data or secrets in logs across auth and case flows [CT-038]`.

### Task 6: Monitoring stack
**Files:** `ops/monitoring/{docker-compose.monitoring.yaml, prometheus.yml, grafana/provisioning/{datasources,dashboards,alerting}/*, grafana/dashboards/crowdtrace-overview.json, smoke.sh}`, `example.env`, `docker-compose.yaml` (app exposes 8081 on the compose network only), `.github/workflows/verify.yml` (smoke in the docker job).
- [ ] `smoke.sh`: `promtool check config`; start the stack with the dev compose, wait for Grafana, assert via its API that every rule in the spec table plus "Watchdog" is provisioned, both contact points exist, and Prometheus has target `app` UP and `crowdtrace_dependency_up{dependency="db"}` = 1.
- [ ] Run, expect FAIL (no files) → write files → PASS. Commit `feat(ops): provision Prometheus and Grafana with Resend email alerts [CT-038]`.

### Task 7: Docs
- [ ] `docs/changelog.md` CT-038 (PR 1) entry; `docs/tasks/phase_7_operations.md` notes PR 2 scope. Commit `docs(ops): record CT-038 observability [CT-038]`.
