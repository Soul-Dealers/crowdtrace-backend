#!/usr/bin/env bash
# Builds origin/main on this laptop and ships it to the shared server. If the new version does not become healthy,
# the previous one is put back. Needs Java 21 here. Usage: ops/shared-host/deploy.sh [git ref]
set -euo pipefail
REF=${1:-origin/main}
SSH_HOST=${SSH_HOST:-vhi}
cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"

git fetch -q origin
commit=$(git rev-parse --short "$REF^{commit}")
build=$(mktemp -d)
trap 'git worktree remove --force "$build/src" 2>/dev/null || true; rm -rf "$build"' EXIT
echo "== Building $REF ($commit)"
git worktree add -q --detach "$build/src" "$commit"
(cd "$build/src" && ./mvnw -B -q package -DskipTests)

echo "== Uploading"
scp -q "$build"/src/target/crowdtrace-backend-*-SNAPSHOT.jar "$SSH_HOST:/opt/crowdtrace/crowdtrace.jar.new"

echo "== Starting $commit"
ssh "$SSH_HOST" bash -s <<'REMOTE'
set -euo pipefail
cd /opt/crowdtrace
exec 9> deploy.lock
flock -n 9 || { echo "!! Another deploy is running"; exit 1; }
crashes() { systemctl show -p NRestarts --value crowdtrace; }
healthy() {
  local before; before=$(crashes)
  for _ in $(seq 60); do
    curl -fsS -m 3 -o /dev/null http://127.0.0.1:8081/actuator/health/readiness 2>/dev/null && return 0
    [ "$(crashes)" = "$before" ] || return 1
    sleep 2
  done
  return 1
}
if [ -f crowdtrace.jar ]; then
  # Putting the old jar back does not undo database migrations; this backup does.
  sudo -n systemctl start crowdtrace-backup || { echo "!! Backup failed, nothing deployed: journalctl -u crowdtrace-backup"; exit 1; }
  echo "   database backed up"
  mv -f crowdtrace.jar crowdtrace.jar.previous
fi
mv crowdtrace.jar.new crowdtrace.jar
chmod 644 crowdtrace.jar
if sudo -n systemctl restart crowdtrace && healthy; then echo "   healthy"; exit 0; fi
echo "!! The new version did not become healthy. Its last log lines:"
journalctl -u crowdtrace -n 30 --no-pager || true
if [ -f crowdtrace.jar.previous ]; then
  mv crowdtrace.jar.previous crowdtrace.jar
  sudo -n systemctl restart crowdtrace
  if healthy; then echo "!! Put the previous version back; it is healthy."; else echo "!! The previous version is not healthy either."; fi
else
  # Without a jar the service stays stopped instead of restarting forever.
  mv crowdtrace.jar crowdtrace.jar.failed
  sudo -n systemctl restart crowdtrace
fi
exit 1
REMOTE
echo "== $commit is live on https://api.lastseen.uk"
