-- Run by make-super-admin.sh, or on the shared host as docs/runbooks/shared-host.md shows. Needs psql -v email=<email>.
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
