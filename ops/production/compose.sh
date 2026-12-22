#!/usr/bin/env bash
# The production stack (app, Postgres, Caddy, backups) plus the CT-038 monitoring overlay, with the server's .env.
# Run from anywhere: ops/production/compose.sh up -d --build
# The app image is tagged with the checked-out commit unless APP_IMAGE_TAG is set (rollback sets it).
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
export APP_IMAGE_TAG=${APP_IMAGE_TAG:-$(git -C "$root" rev-parse --short HEAD)}
exec docker compose --project-directory "$root" --env-file "${ENV_FILE:-$root/.env}" \
  -f "$root/ops/production/docker-compose.prod.yaml" -f "$root/ops/monitoring/docker-compose.monitoring.yaml" \
  ${EXTRA_COMPOSE_FILE:+-f "$EXTRA_COMPOSE_FILE"} "$@"
