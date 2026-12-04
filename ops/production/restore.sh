#!/usr/bin/env bash
# Restores the database from a backup: stops the app, replaces the database, starts the app.
# Usage: ops/production/restore.sh <object key>   (list keys: see docs/runbooks/deploy-and-rollback.md)
set -euo pipefail
key=${1:?usage: restore.sh <object key>}
compose=$(dirname "$0")/compose.sh
"$compose" stop app
"$compose" exec -T backup restore-db.sh "$key"
"$compose" up -d --no-build app
