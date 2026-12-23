#!/usr/bin/env bash
# Deploys by hand; normally GitHub does it on every push to main. Builds origin/main on this laptop and ships it to the
# shared server. Needs Java 21 here, and setup-ci.sh to have run once. Usage: ops/shared-host/deploy.sh [git ref]
set -euo pipefail
REF=${1:-origin/main}
SSH_HOST=${SSH_HOST:-vhi}
cd "$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"

git fetch -q origin
commit=$(git rev-parse "$REF^{commit}")
build=$(mktemp -d)
trap 'git worktree remove --force "$build/src" 2>/dev/null || true; rm -rf "$build"' EXIT
echo "== Building $REF (${commit:0:7})"
git worktree add -q --detach "$build/src" "$commit"
(cd "$build/src" && ./mvnw -B -q package -DskipTests)

echo "== Deploying"
jar=$(ls "$build"/src/target/*-SNAPSHOT.jar)
ssh "$SSH_HOST" /usr/local/bin/crowdtrace-deploy "$commit" "$(shasum -a 256 "$jar" | cut -d' ' -f1)" < "$jar"
echo "== ${commit:0:7} is live on https://api.lastseen.uk"
