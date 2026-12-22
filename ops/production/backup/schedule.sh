#!/bin/sh
# Runs backup.sh nightly at 02:30 UTC (before the 03:30 retention run) and reports each result to
# Healthchecks.io, which emails if a night is missed or fails.
set -u
while :; do
  now=$(( $(date -u +%s) % 86400 ))
  wait=$(( (9000 - now + 86400) % 86400 ))
  sleep $(( wait == 0 ? 86400 : wait ))
  if backup.sh nightly; then
    wget -q -T 10 -O /dev/null "$BACKUP_HEALTHCHECK_URL" || true
  else
    wget -q -T 10 -O /dev/null "$BACKUP_HEALTHCHECK_URL/fail" || true
  fi
done
