#!/usr/bin/env bash
# Usage: BASE=<base branch> REPO=<owner/name> PR=<number> HEAD_SHA=<PR head commit> GH_TOKEN=<read token> \
#        api-breaking-changes.sh <oasdiff binary>
# Compares docs/api/openapi.json with origin/$BASE and fails on breaking changes unless they are approved.
# Approval is the api-breaking-approved label, added after the PR's head commit was pushed: an approval covers only
# the commits that were there when it was given. Read-only API calls, so it also works for fork PRs.
set -euo pipefail

oasdiff="$1"
spec=docs/api/openapi.json
label=api-breaking-approved

if ! git cat-file -e "origin/${BASE}:${spec}" 2>/dev/null; then
  echo "::notice::origin/${BASE} has no ${spec} yet; nothing to compare."
  exit 0
fi
base_spec="$(mktemp)"
git show "origin/${BASE}:${spec}" > "$base_spec"

if "$oasdiff" breaking "$base_spec" "$spec" --fail-on ERR; then
  exit 0
fi

# When the label was last added, if it is on the PR now.
labeled_at=""
if gh api "repos/${REPO}/issues/${PR}/labels" --jq '.[].name' | grep -qx "$label"; then
  labeled_at="$(gh api --paginate "repos/${REPO}/issues/${PR}/events" \
    --jq ".[] | select(.event == \"labeled\" and .label.name == \"${label}\") | .created_at" | sort | tail -n 1)"
fi
# When the head commit last became this PR's head: the latest run of this workflow that a push, open or reopen of
# this PR started for it (the run-name records the action and PR). Cancelled runs count too.
pushed_at="$(gh api --paginate "repos/${REPO}/actions/workflows/api-contract.yml/runs?head_sha=${HEAD_SHA}&event=pull_request" \
  --jq ".workflow_runs[] | select(.display_title | test(\"^API contract \\\\((opened|synchronize|reopened) #${PR}\\\\)$\")) | .created_at" \
  | sort | tail -n 1)"

# ISO-8601 UTC timestamps sort as strings.
if [ -n "$labeled_at" ] && [ -n "$pushed_at" ] && [[ "$labeled_at" > "$pushed_at" ]]; then
  echo "::warning::Breaking API changes approved with the ${label} label (added ${labeled_at}, head pushed ${pushed_at})."
  exit 0
fi
if [ -n "$labeled_at" ]; then
  echo "::error::Breaking API changes. The ${label} label (added ${labeled_at}) predates the latest push (${pushed_at}): review the new commits, then remove and re-add it."
else
  echo "::error::Breaking API changes. Make them compatible, or agree them with the frontend and add the ${label} label."
fi
exit 1
