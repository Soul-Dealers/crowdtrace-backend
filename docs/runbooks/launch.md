# Launch: first deploy on the Contabo server

One Contabo VPS runs everything through Docker Compose: the app, Postgres, Caddy (HTTPS), nightly backups to S3,
and Prometheus + Grafana. Only Caddy is reachable from the internet. Allow about two hours.

## 1. Accounts and outside resources

1. **DNS:** an A record for the API hostname (`API_DOMAIN`) pointing at the server's IPv4 address. Caddy cannot
   get a certificate until it resolves.
2. **AWS S3:** two buckets in one region, both with all public access blocked:
   - the case-files bucket (`CROWDTRACE_STORAGE_S3_BUCKET`);
   - the backups bucket (`BACKUP_S3_BUCKET`), with a lifecycle rule "expire current versions after 14 days".
   Create the two IAM users with the policies in `environment.md`, and an access key for each.
3. **Resend:** verify the sending domain; create an API key with sending access.
4. **Healthchecks.io** (free): create three checks, each emailing the people on call:
   - `heartbeat`: period 5 min, grace 10 min. Its ping URL is `HEALTHCHECKS_PING_URL`.
   - `email`: period 365 days (it only ever receives failures). Its ping URL followed by `/fail` is
     `HEALTHCHECKS_EMAIL_FAIL_URL`; it alerts when Grafana reports failing email (which may mean the alert email
     itself cannot go out). Open its ping URL once now so it starts "up"; `incident.md` says when to do it again.
   - `backup`: period 1 day, grace 2 hours. Its ping URL is `BACKUP_HEALTHCHECK_URL`.
5. **UptimeRobot** (free): an HTTP(S) monitor on `https://<API_DOMAIN>/api/public/cases?size=1`, every 5 min,
   alerting by email. It is the only check that notices the whole server going down.

## 2. Prepare the server

1. Ubuntu LTS, updates applied, SSH keys only (`PasswordAuthentication no`), a non-root user in the `docker` group.
2. Install Docker Engine with the Compose plugin (docs.docker.com/engine/install/ubuntu).
3. Firewall: allow 22, 80 and 443 only (`ufw allow 22,80,443/tcp && ufw enable`). Docker-published ports bypass
   ufw, which is why only Caddy publishes any.
4. `git clone` the repository and check out the release to launch.
5. Create `.env` at the repo root from `environment.md`, then `chmod 600 .env`.

## 3. Start

```bash
ops/production/compose.sh up -d --build
ops/production/compose.sh ps          # every service "running"; postgres "healthy"
```

The first build takes several minutes. Then check:

1. `curl -s https://<API_DOMAIN>/api/public/cases?size=1` returns JSON with `"success":true`.
2. `curl -s -o /dev/null -w '%{http_code}' https://<API_DOMAIN>/actuator/health` returns `404`.
3. Grafana: `ssh -L 3001:127.0.0.1:3001 <server>`, open http://localhost:3001, sign in as `admin`. The
   "CrowdTrace overview" dashboard shows the app up, `db` and `s3` up. Under Alerting, only Watchdog fires.
4. Healthchecks.io shows `heartbeat` up within 10 minutes; UptimeRobot shows the monitor up.

## 4. First Super Admin

1. Sign up in the web app with the administrator's email and verify the code.
2. `ops/production/make-super-admin.sh <email>`. It refuses unless exactly one active, non-Super-Admin account
   has that email, signs that account out everywhere and writes a `USER.ROLE_CHANGED` audit event (actor
   `SYSTEM`).
3. Sign in again. Grant further Moderators from the admin screens, not with this script.

## 5. Prove the outside pieces (real accounts, not covered by CI)

1. **Email:** sign up a test account; the code arrives from `RESEND_FROM_EMAIL`.
2. **Case files:** submit a test case with a photo; open it from the review screen (the photo loads from S3).
   Then reject it.
3. **CORS:** the web app at `CROWDTRACE_WEB_BASE_URL` loads cases without browser console errors.
4. **Alert email:** in Grafana, Alerting → Contact points → `email` → Test. The message arrives.
5. **Backup:** `ops/production/compose.sh exec backup backup.sh launch` prints an object key; it is listed in
   the backups bucket.

## 6. Retention

The app starts in `DRY_RUN`: the 03:30 job reports what is due and deletes nothing. After the first week, follow
"Switching to DELETE" in `retention-recovery.md`.
