# Incidents

An alert arrives by email from Grafana (`GRAFANA_ALERT_FROM`), Healthchecks.io or UptimeRobot. Start here.

## First five minutes

1. Is the API up from outside? `curl -s -o /dev/null -w '%{http_code}\n' https://<API_DOMAIN>/api/public/cases?size=1`
2. Open Grafana (`ssh -L 3001:127.0.0.1:3001 <server>`, http://localhost:3001) → "CrowdTrace overview".
   The Dependencies panel says which part failed: `db` or `s3` at 0 means a dependency; failed sends in
   "Email sends" mean Resend; App scrape up, dependencies up and "5xx share" rising means the app itself.
3. `ops/production/compose.sh ps` and `ops/production/compose.sh logs --since 30m app | grep -E 'ERROR|WARN'`.
   Logs never contain emails, codes, tokens or case details, so they are safe to paste into an issue.
4. Write down the start time and what you saw. If the app is down for more than 15 minutes, tell the
   moderators (`moderator.md`) so they stop working in the admin screens.

## By alert

| Alert | Means | Check | Usual fix |
|---|---|---|---|
| **UptimeRobot: monitor down** | The API is unreachable from outside. | SSH in. If SSH fails, the server is down: Contabo panel → restart. Otherwise `ops/production/compose.sh ps`. | Start what stopped (`ops/production/compose.sh up -d`). Caddy failing after a DNS change: `ops/production/compose.sh logs caddy`. |
| **Healthchecks: heartbeat down** | Grafana stopped sending its Watchdog: Grafana, Prometheus, or the server is down, or Grafana cannot reach the internet. | `ops/production/compose.sh ps grafana prometheus`. | `ops/production/compose.sh up -d grafana prometheus`. |
| **App down** | Prometheus cannot scrape the app for 2 min. | `ops/production/compose.sh ps app`; `ops/production/compose.sh logs --tail 100 app`. A restart loop with `APPLICATION FAILED TO START` names a missing variable or a failed migration. | Fix `.env` and `ops/production/compose.sh up -d`. A failed migration: roll back (`deploy-and-rollback.md`). |
| **Database down** | The app's database check has failed for 2 min. | `ops/production/compose.sh ps postgres`; `ops/production/compose.sh logs --tail 100 postgres`; `df -h` (a full disk stops Postgres). | Free disk (`docker system prune` removes unused images, keep the last few app tags), then `ops/production/compose.sh up -d postgres`. |
| **S3 down** | The app's S3 check (HeadBucket) has failed for 5 min. New uploads and photo links fail; the rest works. | `ops/production/compose.sh logs app \| grep -i s3`; AWS status page; the IAM key is still active. `AccessDenied` means the policy or key changed. | Restore the key or policy (`environment.md`). Nothing to replay: users retry their uploads. |
| **Email failing** (also Healthchecks `email`) | Sends to Resend failed in the last 15 min. Sign-up codes and password resets are not arriving. | Resend dashboard → Logs; status.resend.com; the API key still exists; the domain is still verified. | Fix the key or domain and restart the app if the key changed. Users request a new code. Then reset the Healthchecks `email` check: `curl -fsS <its ping URL>` (without `/fail`). |
| **Server errors** | More than 5% of requests returned 5xx over 5 min. | Dashboard → "Requests per second by outcome" and "5xx share"; `ops/production/compose.sh logs --since 15m app \| grep ERROR`. | A bad release: roll back. A dependency: see its row. |
| **Notifications exhausted** | An in-app or email notification gave up after its retries. | `ops/production/compose.sh logs app \| grep -i notification`. Usually follows Email failing. | Fix the cause. Exhausted notifications are not resent; tell the affected users if it matters. |
| **Retention failed** / **Retention stale** | The nightly cleanup failed, or has not succeeded for over a day, while in DELETE mode. | `retention-recovery.md`. | `retention-recovery.md`. |
| **Monitoring stale** | The app's dependency sampler stopped updating, so the db/s3 panels are frozen. | `ops/production/compose.sh logs app \| grep 'Dependency health check'`. | Restart the app (`ops/production/compose.sh restart app`). |
| **Healthchecks: backup down** | No successful nightly backup in the last 26 h. | `ops/production/compose.sh logs --since 26h backup`; `ops/production/compose.sh exec backup backup.sh manual` to see the error. | Usually an S3 key or bucket problem; fix it and run a manual backup. |
| **Watchdog** | Always firing on purpose; it keeps the heartbeat check alive. | Nothing. | Never silence it. |

## After the incident

Write a short note: start and end time, what users saw, the cause, what fixed it, and anything that should
change (an alert, a runbook step, code). File code changes as GitHub issues.
