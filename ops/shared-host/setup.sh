#!/usr/bin/env bash
# Sets up the CrowdTrace API on the VPS it shares with VHI Ops: no Docker, the Postgres, Java and nginx already there.
# It installs no packages and restarts neither Postgres nor VHI. Safe to run again.
#
#   sudo bash setup.sh --check   looks, changes nothing
#   sudo bash setup.sh           asks for the Resend and AWS keys on the first run, then sets everything up
set -euo pipefail

API_HOST=api.lastseen.uk
WEB_ORIGIN=https://lastseen.uk
PORT=8081
DEPLOY_USER=edem
S3_REGION=eu-north-1
CONF=/etc/crowdtrace
APP_ENV=$CONF/app.env
BACKUP_ENV=$CONF/backup.env
SITE=/etc/nginx/sites-available/crowdtrace
LINK=/etc/nginx/sites-enabled/crowdtrace

die() { echo "!! $*" >&2; exit 1; }
[ "$(id -u)" = 0 ] || die "run it with sudo"

echo "== Checks (nothing is changed here)"
bad=0
check() { # check <description> <command...>
  local what=$1; shift
  if "$@" >/dev/null 2>&1; then echo "   ok   $what"; else echo "   FAIL $what"; bad=1; fi
}
port_ours_or_free() { systemctl is-active -q crowdtrace || ! ss -ltnH "sport = :$PORT" | grep -q .; }
java_ok() { [ "$(/usr/bin/java -version 2>&1 | sed -n '1s/^[^"]*"\([0-9]*\).*/\1/p')" -ge 21 ]; }
postgres_ok() { [ "$(sudo -u postgres psql -p 5432 -Atc "SHOW server_version_num")" -ge 160000 ]; }
trgm_ok() { [ "$(sudo -u postgres psql -p 5432 -Atc "SELECT 1 FROM pg_available_extensions WHERE name='pg_trgm'")" = 1 ]; }
dns_ok() { getent ahostsv4 "$API_HOST" | awk '{print $1}' | grep -qxFf <(hostname -I | tr ' ' '\n' | grep .); }
tools_ok() { local t; for t in certbot curl openssl pg_dump; do command -v "$t" || return 1; done; }
memory_ok() { [ "$(awk '/MemAvailable/ {print $2}' /proc/meminfo)" -ge "${MIN_MEMORY_KB:-2000000}" ]; }
check "VHI Ops is running" systemctl is-active vhi-ops
check "Postgres 16 or newer answers on port 5432" postgres_ok
check "Postgres has the pg_trgm extension available" trgm_ok
check "Java 21 or newer is installed" java_ok
check "nginx's current configuration is valid" nginx -t
check "certbot, curl, openssl and pg_dump are installed" tools_ok
check "port $PORT is free" port_ours_or_free
check "$API_HOST points at this server" dns_ok
check "2 GB of memory is available" memory_ok
[ "$bad" = 0 ] || die "fix the FAIL lines first; nothing was changed"
[ "${1:-}" != --check ] || { echo "== All good; nothing was changed"; exit 0; }

echo "== Settings in $CONF"
id crowdtrace >/dev/null 2>&1 || useradd --system --no-create-home --shell /usr/sbin/nologin crowdtrace
install -d -m 750 -o root -g crowdtrace "$CONF"
ask() { # ask <variable> <prompt>; typed text stays hidden
  local value=
  while [ -z "$value" ]; do read -rsp "   $2: " value; echo; done
  printf -v "$1" '%s' "$value"
}
if [ "$(ls "$APP_ENV" "$BACKUP_ENV" 2>/dev/null | wc -l)" = 1 ]; then
  die "only one of $APP_ENV and $BACKUP_ENV exists. Restore the other; making new secrets would break the running app"
fi
if [ ! -f "$APP_ENV" ]; then
  ask RESEND "Resend API key"
  ask APP_ID "AWS access key ID of lastseen-app"
  ask APP_SECRET "AWS secret access key of lastseen-app"
  ask BACKUP_ID "AWS access key ID of lastseen-backup"
  ask BACKUP_SECRET "AWS secret access key of lastseen-backup"
  DB_PW=$(openssl rand -hex 24)
  umask 077
  cat > "$BACKUP_ENV.new" <<ENV
PGHOST=127.0.0.1
PGPORT=5432
PGDATABASE=crowdtrace
PGUSER=crowdtrace
PGPASSWORD=$DB_PW
BACKUP_S3_BUCKET=lastseen-backups
BACKUP_S3_REGION=$S3_REGION
BACKUP_AWS_ACCESS_KEY_ID=$BACKUP_ID
BACKUP_AWS_SECRET_ACCESS_KEY=$BACKUP_SECRET
BACKUP_HEALTHCHECK_URL=
ENV
  cat > "$APP_ENV.new" <<ENV
SPRING_PROFILES_ACTIVE=prod
SERVER_ADDRESS=127.0.0.1
SERVER_PORT=$PORT
SERVER_FORWARD_HEADERS_STRATEGY=native
SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES=127[.]0[.]0[.]1
SPRING_DATASOURCE_URL=jdbc:postgresql://127.0.0.1:5432/crowdtrace
SPRING_DATASOURCE_USERNAME=crowdtrace
SPRING_DATASOURCE_PASSWORD=$DB_PW
JWT_SECRET=$(openssl rand -base64 48)
OTP_HMAC_SECRET=$(openssl rand -base64 48)
RATE_LIMIT_HMAC_SECRET=$(openssl rand -base64 48)
RESEND_API_KEY=$RESEND
RESEND_FROM_EMAIL=noreply@lastseen.uk
CROWDTRACE_WEB_BASE_URL=$WEB_ORIGIN
CORS_ALLOWED_ORIGINS=$WEB_ORIGIN
CROWDTRACE_RETENTION_MODE=DRY_RUN
CROWDTRACE_STORAGE_S3_BUCKET=lastseen-case-files
CROWDTRACE_STORAGE_S3_REGION=$S3_REGION
AWS_ACCESS_KEY_ID=$APP_ID
AWS_SECRET_ACCESS_KEY=$APP_SECRET
ENV
  # Root only: systemd reads these before it drops to the crowdtrace user.
  mv "$BACKUP_ENV.new" "$BACKUP_ENV"
  mv "$APP_ENV.new" "$APP_ENV"
  umask 022
else
  echo "   kept as they are"
fi

echo "== Database"
# Its own login and database. VHI's database already refuses other logins; this one refuses VHI's.
DB_PW=$(sed -n 's/^SPRING_DATASOURCE_PASSWORD=//p' "$APP_ENV")
sudo -u postgres psql -p 5432 -q -v ON_ERROR_STOP=1 <<SQL
SELECT 'CREATE ROLE crowdtrace' WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crowdtrace') \gexec
ALTER ROLE crowdtrace LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE CONNECTION LIMIT 20 PASSWORD '$DB_PW';
SELECT 'CREATE DATABASE crowdtrace OWNER crowdtrace' WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = 'crowdtrace') \gexec
REVOKE ALL ON DATABASE crowdtrace FROM PUBLIC;
SQL

echo "== API service"
install -d -m 755 -o "$DEPLOY_USER" -g "$DEPLOY_USER" /opt/crowdtrace
cat > /etc/systemd/system/crowdtrace.service <<'UNIT'
[Unit]
Description=CrowdTrace API
After=network.target postgresql.service
Wants=postgresql.service
ConditionPathExists=/opt/crowdtrace/crowdtrace.jar

[Service]
User=crowdtrace
Group=crowdtrace
WorkingDirectory=/opt/crowdtrace
EnvironmentFile=/etc/crowdtrace/app.env
ExecStart=/usr/bin/java -Xms256m -Xmx768m -jar /opt/crowdtrace/crowdtrace.jar
SuccessExitStatus=143
Restart=on-failure
RestartSec=5
# Limits that keep VHI Ops healthy if CrowdTrace misbehaves.
MemoryMax=1536M
MemorySwapMax=0
CPUWeight=50
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
PrivateTmp=yes

[Install]
WantedBy=multi-user.target
UNIT

echo "== Nightly backup"
cat > /usr/local/bin/crowdtrace-backup <<'BACKUP'
#!/usr/bin/env bash
# Dumps the CrowdTrace database to s3://$BACKUP_S3_BUCKET/nightly/ (kept 14 days by the bucket).
# Run now: sudo systemctl start crowdtrace-backup
set -euo pipefail
file=$(mktemp)
trap 'code=$?; rm -f "$file"; if [ -n "${BACKUP_HEALTHCHECK_URL:-}" ]; then
  curl -fsS -m 10 -o /dev/null -K - <<<"url = \"$BACKUP_HEALTHCHECK_URL$([ $code = 0 ] || echo /fail)\"" || true; fi' EXIT
key="nightly/crowdtrace-$(date -u +%Y%m%dT%H%M%SZ).dump"
pg_dump --format=custom --file="$file"
# The key goes in through stdin so it never shows in the process list.
status=$(curl -sS --retry 3 -m 900 -o /dev/null -w '%{http_code}' -K - -T "$file" --aws-sigv4 "aws:amz:$BACKUP_S3_REGION:s3" \
  "https://$BACKUP_S3_BUCKET.s3.$BACKUP_S3_REGION.amazonaws.com/$key" \
  <<<"user = \"$BACKUP_AWS_ACCESS_KEY_ID:$BACKUP_AWS_SECRET_ACCESS_KEY\"")
[ "$status" = 200 ] || { echo "upload failed: S3 answered $status" >&2; exit 1; }
echo "uploaded $key ($(stat -c %s "$file") bytes)"
BACKUP
chmod 755 /usr/local/bin/crowdtrace-backup
cat > /etc/systemd/system/crowdtrace-backup.service <<'UNIT'
[Unit]
Description=CrowdTrace database backup
After=network-online.target postgresql.service

[Service]
Type=oneshot
# A throwaway user, so the API's user can never read the backup key.
DynamicUser=yes
EnvironmentFile=/etc/crowdtrace/backup.env
ExecStart=/usr/local/bin/crowdtrace-backup
ProtectHome=yes
Nice=10
# A runaway dump stops here instead of filling the disk or memory VHI Ops needs.
LimitFSIZE=10G
MemoryMax=512M
TimeoutStartSec=30min
UNIT
cat > /etc/systemd/system/crowdtrace-backup.timer <<'UNIT'
[Unit]
Description=CrowdTrace database backup every night

[Timer]
OnCalendar=*-*-* 02:30:00 UTC
Persistent=true

[Install]
WantedBy=timers.target
UNIT
systemctl daemon-reload
systemctl enable -q crowdtrace
systemctl enable -q --now crowdtrace-backup.timer

# Lets deploy.sh back up, restart this one service and read its logs without the sudo password.
usermod -aG systemd-journal "$DEPLOY_USER"
echo "$DEPLOY_USER ALL=(root) NOPASSWD: /usr/bin/systemctl restart crowdtrace, /usr/bin/systemctl start crowdtrace-backup" > /etc/sudoers.d/crowdtrace.new
chmod 440 /etc/sudoers.d/crowdtrace.new
visudo -qcf /etc/sudoers.d/crowdtrace.new || { rm -f /etc/sudoers.d/crowdtrace.new; die "sudo rule rejected; removed it"; }
mv /etc/sudoers.d/crowdtrace.new /etc/sudoers.d/crowdtrace

echo "== nginx site for $API_HOST"
# nginx is shared with VHI. If it rejects the new site, the previous one goes back (or none), so nginx can always restart.
apply_site() { # reads the site from stdin
  cat > "$SITE.new"
  rm -f "$SITE.old"
  [ ! -f "$SITE" ] || cp -p "$SITE" "$SITE.old"
  mv "$SITE.new" "$SITE"
  ln -sf "$SITE" "$LINK"
  if ! nginx -t; then
    if [ -f "$SITE.old" ]; then mv "$SITE.old" "$SITE"; else rm -f "$LINK" "$SITE"; fi
    die "nginx rejected the CrowdTrace site; put back what was there before, VHI is unaffected"
  fi
  rm -f "$SITE.old"
  systemctl reload nginx
}
http_site() {
  cat <<NGINX
server {
    listen 80;
    listen [::]:80;
    server_name $API_HOST;
    location ^~ /.well-known/acme-challenge/ { root /var/www/letsencrypt; }
    location / { return 301 https://\$host\$request_uri; }
}
NGINX
}
if [ ! -f "/etc/letsencrypt/live/$API_HOST/fullchain.pem" ]; then
  install -d /var/www/letsencrypt
  http_site | apply_site
  certbot certonly --webroot -w /var/www/letsencrypt -d "$API_HOST" \
    --non-interactive --agree-tos --deploy-hook "systemctl reload nginx" \
    || die "certificate failed; VHI is unaffected. Fix the cause certbot printed and run this again"
fi
{ http_site; cat <<NGINX

# Only the public API leaves the server; health, metrics and docs answer 404 from outside.
server {
    listen 443 ssl http2;
    listen [::]:443 ssl http2;
    server_name $API_HOST;

    ssl_certificate     /etc/letsencrypt/live/$API_HOST/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/$API_HOST/privkey.pem;
    ssl_protocols TLSv1.2 TLSv1.3;

    client_max_body_size 21m;

    location /api/ {
        proxy_pass http://127.0.0.1:$PORT;
        proxy_set_header Host \$host;
        # Replaces whatever the client sent, so a forged address cannot get around rate limits.
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header X-Forwarded-Proto https;
        proxy_read_timeout 60s;
    }
    location / { return 404; }
}
NGINX
} | apply_site

systemctl is-active -q vhi-ops || die "VHI Ops is not running; check: systemctl status vhi-ops"
echo "== Done, and VHI Ops is still running. Next, from your laptop: ops/shared-host/deploy.sh"
