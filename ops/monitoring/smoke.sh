#!/usr/bin/env bash
# CT-038 monitoring smoke check. Starts the dev stack plus Prometheus and Grafana under a throwaway compose project
# (no published app/db ports, own volumes), then proves: the config loads, Prometheus scrapes the app with the token,
# every alert rule and contact point is provisioned, every rule query parses, the watchdog fires, and stopping
# Postgres raises "Database down". Removes everything it created. Usage: ops/monitoring/smoke.sh
set -euo pipefail
cd "$(dirname "$0")/../.."

export COMPOSE_PROJECT_NAME=crowdtrace-monitoring-smoke
export SPRING_DATASOURCE_USERNAME=smoke SPRING_DATASOURCE_PASSWORD=smoke-db-password
export MONITORING_SCRAPE_TOKEN=smoke-scrape-token GRAFANA_ADMIN_PASSWORD=smoke-admin-password
export RESEND_API_KEY=re_smoke_not_a_key GRAFANA_ALERT_FROM=alerts@example.com GRAFANA_ALERT_EMAILS=ops@example.com
export HEALTHCHECKS_PING_URL=http://127.0.0.1:9/ping HEALTHCHECKS_EMAIL_FAIL_URL=http://127.0.0.1:9/fail

override=$(mktemp -t ct-smoke-XXXX.yaml)
cat > "$override" <<'EOF'
services:
  postgres: { ports: !reset [] }
  localstack: { ports: !reset [] }
  app: { ports: !reset [] }
EOF
compose() { docker compose -f docker-compose.yaml -f ops/monitoring/docker-compose.monitoring.yaml -f "$override" "$@"; }
cleanup() { compose down -v --remove-orphans >/dev/null 2>&1 || true; rm -f "$override"; }
trap cleanup EXIT

fail() { echo "SMOKE FAIL: $*" >&2; compose logs --tail 40 app grafana prometheus >&2 || true; exit 1; }
wait_for() { # wait_for <seconds> <description> <command...>
  local deadline=$((SECONDS + $1)) what=$2; shift 2
  until "$@" >/dev/null 2>&1; do (( SECONDS < deadline )) || fail "timed out waiting for $what"; sleep 5; done
  echo "ok: $what"
}
promql() { compose exec -T prometheus wget -qO- "http://localhost:9090/api/v1/query?query=$(jq -rn --arg q "$1" '$q|@uri')"; }
grafana() { curl -sf -u "admin:$GRAFANA_ADMIN_PASSWORD" "http://127.0.0.1:3001$1"; }
rule_state() { grafana /api/prometheus/grafana/api/v1/rules |
  jq -r --arg t "$1" '.data.groups[].rules[] | select(.name == $t) | .state'; }

compose up -d --build --wait postgres localstack
compose up -d --build app prometheus grafana

compose exec -T prometheus promtool check config /etc/prometheus/prometheus.yml >/dev/null || fail "promtool rejected prometheus.yml"
echo "ok: prometheus.yml"

wait_for 300 "Prometheus scrapes the app" sh -c "$(declare -f compose promql); override=$override; promql 'up{job=\"crowdtrace\"}' | jq -e '.data.result[0].value[1] == \"1\"'"
wait_for 120 "database gauge reports up" sh -c "$(declare -f compose promql); override=$override; promql 'crowdtrace_dependency_up{dependency=\"db\"}' | jq -e '.data.result[0].value[1] == \"1\"'"
wait_for 120 "Grafana is up" curl -sf http://127.0.0.1:3001/api/health

expected_rules='["App down","Database down","S3 down","Email failing","Server errors","Notifications exhausted","Retention failed","Retention stale","Monitoring stale","Watchdog"]'
grafana /api/v1/provisioning/alert-rules | jq -e --argjson want "$expected_rules" '[.[].title] | sort == ($want | sort)' >/dev/null \
  || fail "provisioned alert rules differ from: $expected_rules"
echo "ok: all alert rules provisioned"
grafana /api/v1/provisioning/contact-points | jq -e '[.[].name] as $have | ["email","healthchecks-email-failing","healthchecks-heartbeat"] | all(. as $n | $have | index($n))' >/dev/null \
  || fail "contact points missing"
echo "ok: contact points"
grafana '/api/search?query=CrowdTrace%20overview' | jq -e 'length == 1' >/dev/null || fail "dashboard not provisioned"
echo "ok: dashboard"

grafana /api/v1/provisioning/alert-rules | jq -r '.[] | .data[] | select(.refId == "A") | .model.expr' | while read -r expr; do
  promql "$expr" | jq -e '.status == "success"' >/dev/null || fail "Prometheus rejects rule query: $expr"
done
echo "ok: every rule query parses"

wait_for 180 "Watchdog fires" sh -c "$(declare -f grafana rule_state); GRAFANA_ADMIN_PASSWORD=$GRAFANA_ADMIN_PASSWORD; [ \"\$(rule_state Watchdog)\" = firing ]"
[ "$(rule_state 'Database down')" = inactive ] || fail "Database down is not inactive while the database is up"

compose stop postgres >/dev/null
wait_for 240 "Database down raised after stopping Postgres" sh -c "$(declare -f grafana rule_state); GRAFANA_ADMIN_PASSWORD=$GRAFANA_ADMIN_PASSWORD; s=\$(rule_state 'Database down'); [ \"\$s\" = pending ] || [ \"\$s\" = firing ]"

echo "SMOKE OK"
