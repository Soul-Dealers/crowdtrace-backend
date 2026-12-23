#!/usr/bin/env bash
# Run once from your laptop, to let GitHub deploy the API on every push to main. Safe to run again: it replaces the key.
#   1. installs crowdtrace-deploy on the server (asks for your sudo password)
#   2. adds a new SSH key there that can only run that command
#   3. stores the key in GitHub, where only workflows on main can use it, and deletes it from this laptop
# It does not touch VHI, nginx, Postgres or the server's SSH settings. Needs `ssh vhi` and `gh` signed in as an admin.
set -euo pipefail
SSH_HOST=${SSH_HOST:-vhi}
REPO=${REPO:-Soul-Dealers/lastseen}
cd "$(dirname "$0")"
keys=$(mktemp -d)
trap 'rm -rf "$keys"' EXIT

[ "$(gh api "repos/$REPO" -q .permissions.admin)" = true ] || { echo "!! gh is not signed in as an admin of $REPO"; exit 1; }
host=$(ssh -G "$SSH_HOST" 2>/dev/null | awk '$1 == "hostname" {print $2}')

echo "== Installing the deploy command (your server password)"
scp -q crowdtrace-deploy "$SSH_HOST:crowdtrace-deploy.new"
ssh -t "$SSH_HOST" 'sudo install -m 755 -o root -g root crowdtrace-deploy.new /usr/local/bin/crowdtrace-deploy && rm crowdtrace-deploy.new'

echo "== Adding GitHub's key"
ssh-keygen -q -t ed25519 -N '' -C lastseen-github-actions -f "$keys/key"
# Added next to any earlier key, which keeps working until the new one is stored.
ssh "$SSH_HOST" 'set -e; f=~/.ssh/authorized_keys; [ -z "$(tail -c1 "$f")" ] || echo >> "$f"
  sed "s|^|restrict,command=\"/usr/local/bin/crowdtrace-deploy\" |" >> "$f"' < "$keys/key.pub"
# Read over the connection you already trust, not from an unverified scan.
known_hosts="$host $(ssh "$SSH_HOST" cat /etc/ssh/ssh_host_ed25519_key.pub | cut -d' ' -f1,2)"
echo "$known_hosts" > "$keys/known_hosts"
ssh -F /dev/null -i "$keys/key" -o IdentitiesOnly=yes -o BatchMode=yes -o UserKnownHostsFile="$keys/known_hosts" \
  "$(ssh -G "$SSH_HOST" 2>/dev/null | awk '$1 == "user" {print $2}')@$host" status >/dev/null
echo "   the key works"

echo "== Storing it in GitHub"
gh api -X PUT "repos/$REPO/environments/production" --input - >/dev/null \
  <<<'{"deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}}'
gh api "repos/$REPO/environments/production/deployment-branch-policies" -q '.branch_policies[].name' | grep -qx main \
  || gh api -X POST "repos/$REPO/environments/production/deployment-branch-policies" -f name=main >/dev/null
branches=$(gh api "repos/$REPO/environments/production/deployment-branch-policies" -q '.branch_policies[].name')
[ "$branches" = main ] || { echo "!! These branches can use the production environment, expected only main: $branches"; exit 1; }
gh secret set DEPLOY_SSH_KEY --env production -R "$REPO" < "$keys/key"
gh secret set DEPLOY_HOST --env production -R "$REPO" --body "$host"
gh secret set DEPLOY_KNOWN_HOSTS --env production -R "$REPO" --body "$known_hosts"
# Now drop the keys earlier runs added: only lines locked to this command, never your own keys.
ssh "$SSH_HOST" 'set -e; umask 077; f=~/.ssh/authorized_keys; read -r _ new _; tmp=$(mktemp ~/.ssh/authorized_keys.XXXXXX)
  awk -v new="$new" "index(\$0, \"restrict,command=\\\"/usr/local/bin/crowdtrace-deploy\\\" \") != 1 || index(\$0, new)" "$f" > "$tmp"
  grep -qF "$new" "$tmp" && mv "$tmp" "$f"' < "$keys/key.pub"
echo "== Done. Pushes to main now deploy the API once the tests pass."
