#!/usr/bin/env bash
# Makes an existing, active account a Super Admin and records it in the audit log as a SYSTEM role change.
# The first Super Admin can only be made this way. Existing sessions of that account are revoked (credentials_version),
# so the person signs in again and no older token carries the new role.
# Usage: ops/production/make-super-admin.sh <email>
set -euo pipefail
email=${1:?usage: make-super-admin.sh <email>}
"$(dirname "$0")/compose.sh" exec -T postgres sh -c 'psql -v ON_ERROR_STOP=1 -v email="$1" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' sh "$email" <<'SQL'
BEGIN;
CREATE TEMP TABLE promoted (id BIGINT, from_role VARCHAR(32)) ON COMMIT DROP;
WITH target AS (
    SELECT id, role FROM users
    WHERE lower(email) = lower(trim(:'email')) AND account_status = 'ACTIVE' AND deleted_at IS NULL AND role <> 'SUPER_ADMIN'
    FOR UPDATE),
  updated AS (
    UPDATE users u SET role = 'SUPER_ADMIN', credentials_version = u.credentials_version + 1, updated_at = now()
    FROM target t WHERE u.id = t.id
    RETURNING u.id, t.role)
INSERT INTO promoted SELECT id, role FROM updated;
DO $$ BEGIN
  IF (SELECT count(*) FROM promoted) <> 1 THEN
    RAISE EXCEPTION 'no active, non-Super-Admin account with that email';
  END IF;
END $$;
INSERT INTO audit_events (actor_id, actor_role, action, target_type, target_id, metadata)
  SELECT NULL, 'SYSTEM', 'USER.ROLE_CHANGED', 'USER', id,
         jsonb_build_object('fromRole', from_role, 'toRole', 'SUPER_ADMIN')
  FROM promoted;
COMMIT;
SQL
echo "Super Admin granted; sign in again to use it."
