#!/usr/bin/env bash
# Usage: BASE=<base branch> APPROVED=<true|false> ACTION=<pull_request action> api-breaking-changes.sh <oasdiff binary>
# Compares docs/api/openapi.json with origin/$BASE and fails on breaking changes unless APPROVED is true.
# An approval covers the commits it was given for: a run for new commits (ACTION=synchronize) ignores it.
set -euo pipefail

oasdiff="$1"
spec=docs/api/openapi.json

if ! git cat-file -e "origin/${BASE}:${spec}" 2>/dev/null; then
  echo "::notice::origin/${BASE} has no ${spec} yet; nothing to compare."
  exit 0
fi
base_spec="$(mktemp)"
git show "origin/${BASE}:${spec}" > "$base_spec"

if "$oasdiff" breaking "$base_spec" "$spec" --fail-on ERR; then
  exit 0
fi
if [ "${APPROVED:-false}" = "true" ] && [ "${ACTION:-}" != "synchronize" ]; then
  echo "::warning::Breaking API changes approved with the api-breaking-approved label."
  exit 0
fi
echo "::error::Breaking API changes. Make them compatible, or agree them with the frontend and add the api-breaking-approved label (again after every push)."
exit 1
