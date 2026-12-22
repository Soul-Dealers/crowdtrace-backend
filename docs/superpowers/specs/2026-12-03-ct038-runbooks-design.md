# CT-038 part 2 — Production stack and runbooks (design)

**Status:** approved by Edem 2026-12-03. Task: `docs/tasks/phase_7_operations.md` § CT-038 (part 1:
`2026-12-03-ct038-observability-design.md`). CT-038 is ticked when this ships.

## Intent

Someone who has never deployed CrowdTrace can launch it on the Contabo server, deploy, roll back, answer every
alert and recover retention by following `docs/runbooks/`, and the steps those runbooks rely on are proven in CI.

## Decided by Edem

- Add a production Compose stack (not docs only); the runbook smoke check boots it.
- Case files live in AWS S3 (keys as env vars: a Contabo VPS has no IAM role).
- Nightly backups go off-server to a separate S3 bucket, 14 days (bucket lifecycle rule).
- The API has its own hostname, set by `API_DOMAIN`; Caddy gets the certificate.

## Design

- `ops/production/docker-compose.prod.yaml`: `postgres` (no published port, named volume), `app` (prod profile,
  no dev seed, image tagged `crowdtrace-app:${APP_IMAGE_TAG}`), `caddy` (only service on 80/443), `backup`
  (nightly `pg_dump -Fc` to `s3://$BACKUP_S3_BUCKET/`). `ops/production/compose.sh` wraps
  `docker compose --project-directory <repo> -f prod [-f monitoring]` so part 1's overlay paths keep working.
- Caddy forwards only `/api/*`; everything else (including `/actuator/**`) is 404 from outside. Prometheus still
  reaches the app on the internal network.
- Client IPs: behind Caddy every request comes from Caddy's address, so IP rate limits would bucket all clients
  together. Caddy gets a fixed address on a fixed subnet; the app trusts `X-Forwarded-For` from that address only
  (`server.forward-headers-strategy: native`, Tomcat `internal-proxies`), set in the prod compose. Caddy ≥ 2.5
  ignores client-sent forwarding headers, so they cannot be forged.
- Rollback: redeploy the previous `APP_IMAGE_TAG`. Flyway only moves forward, so a release with a migration rolls
  back by restoring the pre-deploy backup; the deploy runbook takes one before every deploy.

## Runbooks (`docs/runbooks/`)

`launch.md` (server, DNS, `.env`, first deploy, UptimeRobot, Healthchecks.io, S3 lifecycle, retention DRY_RUN →
DELETE), `deploy-and-rollback.md`, `incident.md` (one section per alert: meaning, first checks, dependency vs app),
`retention-recovery.md`, `moderator.md`, `environment.md` (every variable, required or not).

## Runbook smoke check (`ops/production/smoke.sh`, CI job)

Boots the prod stack with LocalStack for S3 and Caddy's internal CA, then checks: the public API answers over
HTTPS; `/actuator/**` and path variants are 404 through Caddy; Postgres is not reachable from the host; a forged
`X-Forwarded-For` does not escape the IP login limit while a second client is not limited; a backup run puts a dump
in the bucket and that dump restores into a fresh database; the variables in `environment.md` match those the
prod compose uses, both ways.

## Non-goals

Multiple app instances, zero-downtime deploys, image registry, log shipping, automated restore drills.

## Left to the builder

Image versions, script structure, runbook wording and layout.
