# Deploy and roll back

All commands run on the server from the repo root. `ops/production/compose.sh` tags the app image with the checked-out commit,
so every deployed version stays on the server as `crowdtrace-app:<commit>` and can be started again.

## Deploy

1. Note the running version: `docker inspect --format '{{.Config.Image}}' $(ops/production/compose.sh ps -q app)`.
2. Pick the commit or tag to deploy, then check whether it adds a migration compared with what runs now:
   ```bash
   git fetch --tags origin
   git diff --stat HEAD <release> -- src/main/resources/db/migration
   ```
3. `git checkout <release>`, then build without touching the running app: `ops/production/compose.sh build app`.
4. **If the release adds a migration:** stop the app so nothing writes after the backup, then back up:
   ```bash
   ops/production/compose.sh stop app
   ops/production/compose.sh exec backup backup.sh pre-deploy   # prints the key; keep it with the release notes
   ```
   The API is down from here until step 5 finishes (usually under two minutes).
5. `ops/production/compose.sh up -d` and wait until `ops/production/compose.sh ps` shows the app running.
6. Check: `curl -s https://<API_DOMAIN>/api/public/cases?size=1` succeeds; Grafana shows no new alerts after
   5 minutes; `ops/production/compose.sh logs --since 10m app | grep -c ERROR` is 0 or explained.

## Roll back

Pick the first option that applies.

### A. The release has no migration, or its migrations only add things

Adding tables, columns with defaults, or indexes leaves the schema usable by the previous image. Flyway does
not undo migrations, and the previous image does not mind schema it does not know about.

```bash
APP_IMAGE_TAG=<previous commit> ops/production/compose.sh up -d --no-build app
```

Then check out that commit (`git checkout <previous commit>`) so the next `ops/production/compose.sh` call does not
redeploy the bad one. Nothing is lost.

### B. Fix forward

When the migration renamed, dropped or changed data the previous image needs, prefer a follow-up release that
fixes the problem over a restore: a restore loses data.

### C. Restore the pre-deploy backup (last resort)

Restoring returns the database to the moment of the pre-deploy backup. Everything written since is lost:
reports, comments, accounts, audit events, sign-outs. Use it only when the database itself is wrong and B
cannot be done quickly. Decide with the product owner.

```bash
git checkout <previous commit>
APP_IMAGE_TAG=<previous commit> ops/production/restore.sh <pre-deploy key>
```

`restore.sh` stops the app, replaces the database with the dump and starts the app (here the previous image).
Then:

1. Check as in Deploy step 6.
2. Record in the incident notes what the restore discarded (time window, roughly what was written).
3. If a retention run (03:30) happened between the backup and the restore, the restored database again lists
   files that run deleted. The next run cleans those cases again; until then their photos fail to load.

## Restore from a nightly backup (data loss or corruption)

List the dumps with
`ops/production/compose.sh exec backup sh -c 'aws s3 ls --recursive "s3://$BACKUP_S3_BUCKET/"'`,
then `ops/production/restore.sh <key>`. The same warnings as C apply.
