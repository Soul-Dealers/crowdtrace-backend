#!/usr/bin/env bash
# Makes an existing, active account a Super Admin and records it in the audit log as a SYSTEM role change.
# The first Super Admin can only be made this way. Existing sessions of that account are revoked (credentials_version),
# so the person signs in again and no older token carries the new role.
# Usage: ops/production/make-super-admin.sh <email>
set -euo pipefail
email=${1:?usage: make-super-admin.sh <email>}
"$(dirname "$0")/compose.sh" exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -v email="$1" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' sh "$email" < "$(dirname "$0")/make-super-admin.sql"
echo "Super Admin granted; sign in again to use it."
