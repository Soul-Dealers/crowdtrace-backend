# Environment variables (production)

Every variable the production stack reads, set in `.env` at the repo root on the server (`chmod 600 .env`). The
stack refuses to start when a required one is missing. `ops/production/smoke.sh` fails if this table and the
compose files disagree, so add a variable here in the same change that adds it to a compose file.

Generate secrets with `openssl rand -base64 48`. Never reuse one secret for two variables.

| Variable | Required | Used by | What it is |
|---|---|---|---|
| `API_DOMAIN` | yes | caddy | API hostname, e.g. `api.example.org`. Its DNS A record must point at the server before the first start. |
| `APP_IMAGE_TAG` | no | app | Image tag to run. `compose.sh` sets it to the checked-out commit; set it only to roll back. |
| `SPRING_DATASOURCE_USERNAME` | yes | app, postgres, backup | Database user, created on the first start. |
| `SPRING_DATASOURCE_PASSWORD` | yes | app, postgres, backup | Database password. Changing it later needs `ALTER USER` too; the volume keeps the old one. |
| `JWT_SECRET` | yes | app | Signs login tokens (base64, ≥ 32 bytes). Changing it signs everyone out. |
| `OTP_HMAC_SECRET` | yes | app | Hashes one-time codes (base64, ≥ 32 bytes). Changing it voids codes already sent. |
| `RATE_LIMIT_HMAC_SECRET` | yes | app | Keys rate-limit buckets (base64, ≥ 32 bytes). Changing it resets the limits. |
| `RESEND_API_KEY` | yes | app, grafana | Resend API key. The app sends user email with it; Grafana uses it as the SMTP password for alerts. |
| `RESEND_FROM_EMAIL` | yes | app | Sender for user email, on a domain verified in Resend. |
| `CROWDTRACE_WEB_BASE_URL` | yes | app | Web app URL; links in emails point here. |
| `CORS_ALLOWED_ORIGINS` | yes | app | Web origins allowed to call the API, comma-separated; `*` wildcards allowed. |
| `CROWDTRACE_RETENTION_MODE` | no | app | `DRY_RUN` (default), `DELETE` or `OFF`. See `retention-recovery.md` before setting `DELETE`. |
| `CROWDTRACE_STORAGE_S3_BUCKET` | yes | app | AWS S3 bucket for case files. Block all public access. |
| `CROWDTRACE_STORAGE_S3_REGION` | yes | app | That bucket's region. |
| `AWS_ACCESS_KEY_ID` | yes | app | IAM user for case files: `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject` on the bucket's objects and `s3:ListBucket` on the bucket. Nothing else. |
| `AWS_SECRET_ACCESS_KEY` | yes | app | Its secret. |
| `BACKUP_S3_BUCKET` | yes | backup | A separate bucket for database dumps, with a 14-day expiry rule (`launch.md`). |
| `BACKUP_S3_REGION` | yes | backup | That bucket's region. |
| `BACKUP_AWS_ACCESS_KEY_ID` | yes | backup | A second IAM user, only `s3:PutObject`, `s3:GetObject` and `s3:ListBucket` on the backups bucket, so the app's key cannot touch backups. |
| `BACKUP_AWS_SECRET_ACCESS_KEY` | yes | backup | Its secret. |
| `BACKUP_HEALTHCHECK_URL` | yes | backup | Healthchecks.io ping URL of the "backup" check; pinged after each nightly backup, `/fail` on failure. |
| `MONITORING_SCRAPE_TOKEN` | yes | app, prometheus | Password Prometheus uses to read `/actuator/prometheus` (user `prometheus`). |
| `GRAFANA_ADMIN_PASSWORD` | yes | grafana | Password of Grafana's `admin` user. |
| `GRAFANA_ALERT_FROM` | yes | grafana | Sender for alert email, on the Resend-verified domain. |
| `GRAFANA_ALERT_EMAILS` | yes | grafana | Who gets alert email, comma-separated. |
| `HEALTHCHECKS_PING_URL` | yes | grafana | Healthchecks.io ping URL of the "heartbeat" check (Grafana's Watchdog alert). |
| `HEALTHCHECKS_EMAIL_FAIL_URL` | yes | grafana | Healthchecks.io `/fail` URL of the "email" check, pinged when the Email failing alert fires. |
