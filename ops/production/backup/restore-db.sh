#!/bin/sh
# Replaces the database with a dump from the backups bucket. The app must be stopped (ops/production/restore.sh
# does that). Usage: restore-db.sh <object key, e.g. nightly/crowdtrace-20261203T023000Z.dump>
set -eu
key=${1:?usage: restore-db.sh <object key>}
file=$(mktemp)
trap 'rm -f "$file"' EXIT
aws s3 cp --only-show-errors "s3://$BACKUP_S3_BUCKET/$key" "$file"
dropdb --maintenance-db=postgres --if-exists --force "$PGDATABASE"
createdb --maintenance-db=postgres "$PGDATABASE"
pg_restore --no-owner --exit-on-error --dbname="$PGDATABASE" "$file"
echo "restored $key"
