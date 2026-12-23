# Running the API on the shared VPS

The private test runs on the VPS that also runs VHI Ops, without Docker: a systemd service on `127.0.0.1:8081`, its own
database in the server's Postgres, and its own nginx site for `api.lastseen.uk`. Grafana and Prometheus are not set up
here. The Docker setup in `launch.md` still applies to a server of its own.

`ssh vhi` must work. Run everything from the repo root on your laptop.

The app was called CrowdTrace. The service, database, folders and backup files on the server keep `crowdtrace` in their
names; renaming them would mean downtime for nothing anyone sees.

## Once, before the first deploy after the rename

Settings that started with `CROWDTRACE_` now start with `LASTSEEN_`. This adds the new names and keeps the old ones, so
`deploy.sh` can still put the old version back:

```
ssh -t vhi "sudo sed -i.before-rename 'p; s/^CROWDTRACE_/LASTSEEN_/; t; d' /etc/crowdtrace/app.env"
```

Without it the new version refuses to start and `deploy.sh` puts the old one back.

## First setup

1. Check the server. This changes nothing:
   ```
   scp ops/shared-host/setup.sh vhi:crowdtrace-setup.sh
   ssh -t vhi sudo bash crowdtrace-setup.sh --check
   ```
2. Create the two AWS keys. Each is shown once:
   ```
   aws iam create-access-key --user-name lastseen-app
   aws iam create-access-key --user-name lastseen-backup
   ```
3. Set the server up. It asks for the Resend key and the four AWS values; what you paste stays hidden:
   ```
   ssh -t vhi sudo bash crowdtrace-setup.sh
   ```
4. Build and start the API: `ops/shared-host/deploy.sh`
5. Run a backup and check that it says `uploaded`:
   ```
   ssh -t vhi 'sudo systemctl start crowdtrace-backup; journalctl -u crowdtrace-backup -n 5 -o cat'
   ```
6. Sign up on the website, then make that account the Super Admin:
   ```
   scp ops/production/make-super-admin.sql vhi:
   ssh -t vhi 'sudo -u postgres psql -v ON_ERROR_STOP=1 -v email=you@example.com -d crowdtrace < make-super-admin.sql'
   ```
   For an address that cannot receive the sign-up code, skip both and run
   `ops/shared-host/create-super-admin.sh admin@example.com`. It asks for a password.

## Later

- **New version:** `ops/shared-host/deploy.sh` ships `origin/main`. It backs up first and puts the old version back if the
  new one does not become healthy. That does not undo database migrations; restore the backup if the old version needs it.
- **Logs:** `ssh vhi journalctl -u crowdtrace -f`
- **Change a setting or key:** edit `/etc/crowdtrace/app.env` with sudo, then `sudo systemctl restart crowdtrace`.
  Backup settings are in `/etc/crowdtrace/backup.env` and need no restart. Values are described in `environment.md`.
- **Missed backups:** nothing alerts until `BACKUP_HEALTHCHECK_URL` in `backup.env` holds a Healthchecks.io ping URL.
- **Stop LastSeen only:** `sudo systemctl disable --now crowdtrace`

## Restore a backup

Download the dump on the laptop, then swap databases on the server. The old one is kept until you drop it.

```
aws s3 ls s3://lastseen-backups/nightly/ --region eu-north-1
aws s3 cp s3://lastseen-backups/nightly/<file> restore.dump --region eu-north-1
scp restore.dump vhi:
```

On the server:

```
sudo systemctl stop crowdtrace
sudo -u postgres psql -v ON_ERROR_STOP=1 -c 'ALTER DATABASE crowdtrace RENAME TO crowdtrace_before_restore' \
  -c 'CREATE DATABASE crowdtrace OWNER crowdtrace' -c 'REVOKE ALL ON DATABASE crowdtrace FROM PUBLIC'
sudo -u postgres pg_restore --no-owner --role=crowdtrace --exit-on-error -d crowdtrace < restore.dump
sudo systemctl start crowdtrace
rm restore.dump
```
