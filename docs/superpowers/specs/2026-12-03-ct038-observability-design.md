# CT-038 — Production observability, dependency health and alerting (design)

**Status:** draft 2026-12-03. Task: `docs/tasks/phase_7_operations.md` § CT-038. This is PR 1 of 2; runbooks
(launch, rollback, incident, retention recovery, moderator, environment) and the runbook smoke check required by
CT-038's tests are PR 2; CT-038 is ticked only after PR 2.

## Intent

When something breaks in production, the person on call gets an email, and can tell from one dashboard whether a
dependency (database, S3, Resend) failed or the app did. No secrets or personal data reach the logs.

## Decided by Edem

- Production is one Contabo VPS running Docker Compose (several instances behind a load balancer later).
- Monitoring is self-hosted: Prometheus and Grafana containers on that server, no cloud monitoring service.
- Alerts are emailed through Resend.

## Goals

- Metrics in Prometheus format, readable only with the scrape token.
- A health signal per dependency: database, S3, email.
- Alerts for: app down, 5xx error rate, database down, S3 down, email sends failing, notification retries
  exhausted, retention run failed, retention not succeeding for over a day while deleting.
- A redacted-log test proving that the main flows log no emails, OTP codes, tokens, passwords or phone numbers.

## Non-goals

- Log aggregation (Loki), tracing, paging or on-call rotation.
- Reverse proxy and TLS setup for the API (PR 2's deployment runbook covers how the server is exposed).
- Multi-instance scraping (one target now; adding targets later is a config line).

## Approaches considered

1. **Self-hosted Prometheus + Grafana, Grafana sends alerts (chosen).** Two containers; Grafana's own alerting
   emails through Resend's SMTP relay, so no Alertmanager container.
2. Prometheus + Alertmanager + Grafana: Alertmanager adds grouping and silencing that one server does not need yet.
3. Sentry or Grafana Cloud: ruled out by Edem (no cloud part).

## Design

### App

- Add `micrometer-registry-prometheus`.
- Actuator stays on 8080: the public liveness and readiness probes (and their OpenAPI entries and tests) are an
  existing contract. `/actuator/prometheus` is exposed but answers only a request carrying the scrape token
  (`Authorization: Basic` with user `prometheus` and `MONITORING_SCRAPE_TOKEN`, compared in constant time). The
  token grants a scrape-only authority on that path and Spring Security enforces it, so encoded or odd spellings
  of the path cannot skip the check and the token is not a login elsewhere; without a configured token every
  request is refused (401). Health details stay hidden publicly; dependency status reaches operators through
  the gauges below. (Ruling 2026-12-03: replaces the earlier "management port 8081" idea, which would have broken
  the probe contract.)
- **S3 health:** a `HealthIndicator` named `s3` that does `HeadBucket` with a short timeout. Not part of readiness:
  without S3 the app still serves search and details, so taking it out of rotation would make things worse.
- **Sampled, never on the scrape path:** a `@Scheduled` sampler (every 30 s, each check with a 5 s timeout)
  refreshes `crowdtrace.dependency.up{dependency=db|s3}` (1/0) and the retention values, and records
  `crowdtrace.monitoring.sampled_at` (epoch s). Gauges only read the cached values, so a dead database cannot
  stall a scrape or turn into an "app down" alert. The retention gauges (CT-033) switch to these cached values
  instead of querying on each scrape; while the database is down they keep their last value and the DB alert fires.
- **Retention mode:** `crowdtrace.retention.mode{mode=OFF|DRY_RUN|DELETE}` = 1 for the configured mode, so
  retention alerts apply only when deleting.
- **Email:** Resend has no safe probe for a send-only key, so email health is passive: counter
  `crowdtrace.email.sends{outcome=sent|failed}` incremented in `ResendEmailService`. Alert on failures, using
  `increase()` so restarts (counters back to 0) are handled.
- Existing signals reused as-is: `http.server.requests` (status-tagged), `notification.deliveries.exhausted`,
  `retention.last_run.failed`, `retention.last_run.success_timestamp`, Hikari pool metrics, JVM metrics.
- Request IDs already exist (`CorrelationIdFilter`, ECS JSON logs); no change.

### Monitoring stack (`ops/monitoring/`)

- `docker-compose.monitoring.yaml`, used with the production compose file: `prometheus` (scrapes `app:8080/actuator/prometheus` with the token
  every 15 s, 30-day retention, no published port) and `grafana` (published on `127.0.0.1:3001` only; operators
  reach it through an SSH tunnel; admin password from env).
- Grafana provisioning files: Prometheus datasource, one "CrowdTrace overview" dashboard (dependency status,
  request rate and 5xx rate, latency p95, DB pool, email failures, job gauges), alert rules, and an email contact
  point using `smtp.resend.com:465` (user `resend`, password = a Resend API key, recipients from
  `GRAFANA_ALERT_EMAILS`).
- Alert rules (each with a short summary naming dependency vs app). Rules on app metrics treat "no data" as
  OK because "App down" already covers a missing target; "App down" itself fires on no data:

| Alert | Condition |
|---|---|
| App down | Prometheus cannot scrape the app for 2 min |
| Database down | `dependency.up{db}` = 0 for 2 min |
| S3 down | `dependency.up{s3}` = 0 for 5 min |
| Email failing | any failed sends in 15 min |
| Server errors | 5xx rate > 5% of requests over 5 min (min 20 requests) |
| Notifications exhausted | `notification.deliveries.exhausted` > 0 |
| Retention failed | mode is DELETE and `retention.last_run.failed` = 1 |
| Retention stale | mode is DELETE and the last success is missing (0) or older than 26 h, for 26 h (grace after switching to DELETE) |
| Monitoring stale | `crowdtrace.monitoring.sampled_at` older than 3 min (sampler stuck) |

- An outside check catches the server itself dying, since Grafana dies with it: the runbook sets up a free
  external uptime monitor on `GET /api/public/cases?size=1`. Documented, no code.

### Tests

- Sampler: values refresh on schedule; a DB that hangs past the timeout marks `db` down without blocking.
- Security: scrape with the token → 200; no token, wrong token, no token configured, encoded path variants, or
  the token on another endpoint → never served.

- S3 indicator: up against the in-memory/fake storage, down when HeadBucket throws.
- Dependency gauge reflects indicator state; email counter counts sent and failed.
- `/actuator/prometheus` on the management port lists the gauges; port 8080 returns 404 for `/actuator/**`.
- Redacted-log test: capture logs across signup + OTP, login, password reset and case submission with DEBUG on;
  assert none contain the test email, OTP, JWT, password or sensitive case details. A failing email send is
  covered by the existing `ResendNotificationLoggingTest.providerFailureLogsNoRecipientOrProviderBody`
  (real provider failure through the real logging caller, sentinel values).
- Monitoring config smoke check: `promtool check config` and a Grafana provisioning load, run in CI with Docker
  (tagged `docker`, like the existing S3 test).

## Left to the builder

Class names, dashboard layout, exact thresholds within the table's intent, compose file names.

## Outside checks (approved by Edem 2026-12-03)

Grafana and Resend can fail with the thing they watch, so two free outside services back them up, set up by the
PR 2 runbook with no app code: UptimeRobot checks `GET /api/public/cases?size=1` from outside and emails directly;
Healthchecks.io receives a Grafana heartbeat (an always-firing "watchdog" rule sent to a webhook contact point every
5 min) and a direct ping from the "Email failing" rule, and emails if the heartbeat stops or the ping arrives.
This PR provisions the watchdog rule and the webhook contact point (URL from `HEALTHCHECKS_PING_URL`).
