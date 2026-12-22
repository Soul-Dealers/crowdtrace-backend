#!/usr/bin/env bash
# CT-038 runbook smoke check. Boots the production stack (plus monitoring) through ops/production/compose.sh under a
# throwaway project, with LocalStack standing in for S3 and Caddy's internal CA for TLS, and proves the steps the
# runbooks rely on: HTTPS reaches the API and nothing else; only Caddy publishes ports; rate limits see real client
# addresses and ignore forged ones; make-super-admin.sh works and is audited; a backup restores with restore.sh;
# docs/runbooks/environment.md lists exactly the variables the stack reads. Removes everything it created.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"

export COMPOSE_PROJECT_NAME=crowdtrace-prod-smoke ENV_FILE=/dev/null APP_IMAGE_TAG=smoke
export SPRING_DATASOURCE_USERNAME=smoke SPRING_DATASOURCE_PASSWORD=smoke-db-password
export JWT_SECRET=$(openssl rand -base64 48) OTP_HMAC_SECRET=$(openssl rand -base64 48)
export RATE_LIMIT_HMAC_SECRET=$(openssl rand -base64 48)
export RESEND_API_KEY=re_smoke_not_a_key RESEND_FROM_EMAIL=noreply@example.com
export CROWDTRACE_WEB_BASE_URL=https://web.example.com CORS_ALLOWED_ORIGINS=https://web.example.com
export CROWDTRACE_STORAGE_S3_BUCKET=smoke-case-files CROWDTRACE_STORAGE_S3_REGION=us-east-1
export AWS_ACCESS_KEY_ID=test AWS_SECRET_ACCESS_KEY=test
export API_DOMAIN=localhost
export BACKUP_S3_BUCKET=smoke-backups BACKUP_S3_REGION=us-east-1
export BACKUP_AWS_ACCESS_KEY_ID=test BACKUP_AWS_SECRET_ACCESS_KEY=test BACKUP_HEALTHCHECK_URL=http://127.0.0.1:9/backup
export MONITORING_SCRAPE_TOKEN=smoke-scrape-token GRAFANA_ADMIN_PASSWORD=smoke-admin-password
export GRAFANA_ALERT_FROM=alerts@example.com GRAFANA_ALERT_EMAILS=ops@example.com
export HEALTHCHECKS_PING_URL=http://127.0.0.1:9/ping HEALTHCHECKS_EMAIL_FAIL_URL=http://127.0.0.1:9/fail

EXTRA_COMPOSE_FILE=$(mktemp -t ct-prod-smoke-XXXX.yaml)
export EXTRA_COMPOSE_FILE
cat > "$EXTRA_COMPOSE_FILE" <<'EOF'
services:
  localstack:
    image: localstack/localstack:4.4
    environment: { SERVICES: s3 }
  app:
    environment:
      CROWDTRACE_STORAGE_S3_ENDPOINT: http://localstack:4566
      CROWDTRACE_STORAGE_S3_PATH_STYLE_ACCESS: "true"
  backup:
    environment: { AWS_ENDPOINT_URL: http://localstack:4566 }
  caddy:
    ports: !override ["127.0.0.1:18443:443"]
  grafana:
    ports: !reset []
EOF
compose() { ops/production/compose.sh "$@"; }
cleanup() { compose down -v --remove-orphans >/dev/null 2>&1 || true; rm -f "$EXTRA_COMPOSE_FILE"; }
trap cleanup EXIT

fail() { echo "SMOKE FAIL: $*" >&2; compose logs --tail 40 app caddy backup >&2 || true; exit 1; }
ok() { echo "ok: $*"; }
api() { curl -sk --path-as-is -o /dev/null -w '%{http_code}' "https://localhost:18443$1" "${@:2}"; }
psql_q() { compose exec -T postgres psql -U smoke -d crowdtrace -tAc "$1"; }
wait_for() { # wait_for <seconds> <description> <command...>
  local deadline=$((SECONDS + $1)) what=$2; shift 2
  until "$@" >/dev/null 2>&1; do (( SECONDS < deadline )) || fail "timed out waiting for $what"; sleep 5; done
  ok "$what"
}
api_up() { [ "$(api '/api/public/cases?size=1')" = 200 ]; }

# The environment doc and the stack agree, both ways.
used=$(grep -ohE '(^|[^$])\$\{[A-Z][A-Z0-9_]*' ops/production/docker-compose.prod.yaml ops/monitoring/docker-compose.monitoring.yaml \
  | sed 's/.*{//' | sort -u)
documented=$(grep -oE '^\| `[A-Z][A-Z0-9_]*`' docs/runbooks/environment.md | tr -d '|` ' | sort -u)
[ "$used" = "$documented" ] || fail "environment.md and the compose files differ: $(diff <(echo "$used") <(echo "$documented") | grep '^[<>]' | tr '\n' ' ')"
ok "environment.md lists exactly the variables the stack reads"

compose up -d --build --wait postgres localstack
compose run --rm --no-deps --entrypoint sh backup -c 'aws s3 mb s3://smoke-case-files && aws s3 mb s3://smoke-backups' >/dev/null
compose up -d --build

wait_for 300 "HTTPS reaches the public API through Caddy" api_up
for path in /actuator/health /actuator/prometheus /actuator/%70rometheus /api/../actuator/prometheus \
            /api/%2e%2e/actuator/prometheus /v3/api-docs /swagger-ui/index.html / //actuator/prometheus '/api/..;/actuator/prometheus' \
            /api/%2factuator/prometheus '/api/;/../actuator/health'; do
  code=$(api "$path")
  [ "$code" != 200 ] || fail "$path is served from outside (200)"
done
ok "only /api/* is served from outside"

published=$(docker ps --filter "label=com.docker.compose.project=$COMPOSE_PROJECT_NAME" --format '{{.Label "com.docker.compose.service"}} {{.Ports}}' \
  | grep -- '->' | cut -d' ' -f1 | sort -u | tr '\n' ' ')
[ "$published" = "caddy " ] || fail "services publishing ports: $published (only caddy may)"
ok "only Caddy publishes ports"

prom_up() { compose exec -T prometheus wget -qO- 'http://localhost:9090/api/v1/query?query=up%7Bjob%3D%22crowdtrace%22%7D' \
  | jq -e '.data.result[0].value[1] == "1"'; }
wait_for 120 "Prometheus scrapes the app" prom_up
s3_up() { compose exec -T prometheus wget -qO- 'http://localhost:9090/api/v1/query?query=crowdtrace_dependency_up%7Bdependency%3D%22s3%22%7D' \
  | jq -e '.data.result[0].value[1] == "1"'; }
wait_for 120 "case files use S3 and it is reachable" s3_up

# First Super Admin, as launch.md does it (the account is inserted directly: the smoke has no inbox for the OTP).
hash='$2y$10$LKVOLJ.xfe4jgcUYkoGVQeunlynOBPQt.66XKpvzMkneqbm6ZICnK' # Password123!
psql_q "INSERT INTO users (email, password_hash, display_name, role, account_status, credentials_version, created_at, updated_at)
        VALUES ('first.admin@example.com', '$hash', 'First Admin', 'REGISTERED_USER', 'ACTIVE', 0, now(), now())" >/dev/null
ops/production/make-super-admin.sh First.Admin@example.com >/dev/null || fail "make-super-admin.sh failed"
ops/production/make-super-admin.sh first.admin@example.com >/dev/null 2>&1 && fail "make-super-admin.sh accepted an existing Super Admin"
[ "$(psql_q "SELECT count(*) FROM audit_events WHERE action = 'USER.ROLE_CHANGED' AND actor_role = 'SYSTEM'
             AND metadata->>'toRole' = 'SUPER_ADMIN'")" = 1 ] || fail "the grant was not audited exactly once"
token=$(curl -sk https://localhost:18443/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"first.admin@example.com","password":"Password123!"}' | jq -r '.data.token')
[ "$(api /api/v1/admin/retention/preview -H "Authorization: Bearer $token")" = 200 ] \
  || fail "the new Super Admin cannot open the retention preview"
[ "$(psql_q "SELECT credentials_version FROM users WHERE email = 'first.admin@example.com'")" = 1 ] \
  || fail "make-super-admin.sh did not revoke existing sessions"
ok "make-super-admin.sh grants, audits and refuses a repeat"

# Backup, then a change, then restore: the change is gone and the app serves again.
key=$(compose exec -T backup backup.sh smoke | tail -1)
[ -n "$key" ] || fail "backup.sh printed no object key"
psql_q "INSERT INTO users (email, password_hash, display_name, role, account_status, credentials_version, created_at, updated_at)
        VALUES ('after.backup@example.com', '$hash', 'After Backup', 'REGISTERED_USER', 'ACTIVE', 0, now(), now())" >/dev/null
ops/production/restore.sh "$key" >/dev/null || fail "restore.sh failed"
[ "$(psql_q "SELECT count(*) FROM users WHERE email IN ('first.admin@example.com', 'after.backup@example.com')")" = 1 ] \
  || fail "the restored database does not match the backup"
wait_for 300 "the app serves again after restore.sh" api_up

# Rate limits key on the real client: 60 logins per address per 5 min (ip-login). Forged X-Forwarded-For values
# do not get fresh buckets, and a second client is unaffected.
for i in $(seq 1 60); do
  api /api/v1/auth/login -H 'Content-Type: application/json' -H "X-Forwarded-For: 203.0.113.$i" \
    -d "{\"email\":\"nobody$i@example.com\",\"password\":\"Wrong-Passw0rd\"}" >/dev/null
done
[ "$(api /api/v1/auth/login -H 'Content-Type: application/json' -H 'X-Forwarded-For: 198.51.100.7' \
  -d '{"email":"nobody61@example.com","password":"Wrong-Passw0rd"}')" = 429 ] || fail "a forged X-Forwarded-For escaped the IP limit"
other=$(docker run --rm --network "${COMPOSE_PROJECT_NAME}_default" curlimages/curl:8.11.1 -sk -o /dev/null -w '%{http_code}' \
  --resolve localhost:443:172.30.0.10 https://localhost/api/v1/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"nobody62@example.com","password":"Wrong-Passw0rd"}')
[[ "$other" =~ ^4 && "$other" != 429 ]] || fail "a second client got $other, not a 4xx other than 429 (its IP limit is shared or the request failed)"
ok "IP limits see each client and ignore forged X-Forwarded-For"

echo "SMOKE OK"
