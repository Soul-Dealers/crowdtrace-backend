#!/bin/sh
# Dumps the database (custom format) and uploads it to s3://$BACKUP_S3_BUCKET/<label>/. Prints the object key.
# Usage: backup.sh [label]   (label defaults to "manual"; the nightly schedule uses "nightly")
set -eu
label=${1:-manual}
key="$label/crowdtrace-$(date -u +%Y%m%dT%H%M%SZ).dump"
file=$(mktemp)
trap 'rm -f "$file"' EXIT
pg_dump --format=custom --file="$file"
aws s3 cp --only-show-errors "$file" "s3://$BACKUP_S3_BUCKET/$key"
echo "$key"
