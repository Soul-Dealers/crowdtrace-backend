#!/usr/bin/env bash
# Creates a Super Admin on the shared server without the emailed sign-up code, for an address that cannot receive mail.
# Also finishes a sign-up still waiting for its code. An account that is already active is left alone.
# The password is hashed on this laptop; only the hash is sent. Usage: ops/shared-host/create-super-admin.sh <email>
set -euo pipefail
SSH_HOST=${SSH_HOST:-vhi}
email=$(printf '%s' "${1:?usage: create-super-admin.sh <email>}" | tr '[:upper:]' '[:lower:]')
[[ $email =~ ^[a-z0-9._+-]+@[a-z0-9.-]+\.[a-z]+$ ]] || { echo "!! not an email address: $email"; exit 1; }
here=$(cd "$(dirname "$0")" && pwd)

read -rsp "Password for $email (12 to 72 characters): " password; echo
[ "${#password}" -ge 12 ] && [ "$(printf '%s' "$password" | wc -c)" -le 72 ] || { echo "!! must be 12 to 72 characters"; exit 1; }
read -rsp "Same password again: " again; echo
[ "$password" = "$again" ] || { echo "!! the passwords differ"; exit 1; }
hash=$(printf '%s' "$password" | htpasswd -niBC 10 x | sed -n 's/^x://p')
[ "${#hash}" = 60 ] || { echo "!! could not hash the password"; exit 1; }

sql=$(mktemp)
trap 'rm -f "$sql"' EXIT
{
  cat <<SQL
\\set email '$email'
INSERT INTO users (email, password_hash, display_name, role, account_status)
VALUES (:'email', '$hash', 'Admin', 'REGISTERED_USER', 'ACTIVE')
ON CONFLICT (email) DO UPDATE SET password_hash = EXCLUDED.password_hash, account_status = 'ACTIVE', updated_at = now()
  WHERE users.account_status = 'PENDING_VERIFICATION';
SQL
  cat "$here/../production/make-super-admin.sql"
} > "$sql"
scp -q "$sql" "$SSH_HOST:create-super-admin.sql"
ssh -t "$SSH_HOST" 'sudo -u postgres psql -q -v ON_ERROR_STOP=1 -d crowdtrace < create-super-admin.sql; code=$?; rm -f create-super-admin.sql; exit $code'
echo "$email is a Super Admin. Sign in at https://lastseen.uk"
