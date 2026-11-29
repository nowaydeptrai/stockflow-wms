ALTER TABLE users
    ADD COLUMN failed_login_attempts integer NOT NULL DEFAULT 0 CHECK (failed_login_attempts >= 0),
    ADD COLUMN locked_until timestamptz,
    ADD COLUMN security_version bigint NOT NULL DEFAULT 0 CHECK (security_version >= 0);

CREATE FUNCTION bump_user_security_version() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.status IS DISTINCT FROM OLD.status OR NEW.deleted_at IS DISTINCT FROM OLD.deleted_at
        OR NEW.password_hash IS DISTINCT FROM OLD.password_hash THEN
        NEW.security_version := OLD.security_version + 1;
        -- An account-state transition also ends refresh sessions, including after reactivation.
        UPDATE refresh_tokens SET revoked_at = greatest(clock_timestamp(), created_at)
        WHERE user_id = OLD.id AND revoked_at IS NULL;
    END IF;
    RETURN NEW;
END;
$$;

ALTER TABLE refresh_tokens
    ADD COLUMN family_id uuid,
    ADD COLUMN rotated_at timestamptz;

-- Legacy rows have no verifiable family membership. Preserve them as revoked history.
UPDATE refresh_tokens
SET family_id = gen_random_uuid(), revoked_at = coalesce(revoked_at, greatest(clock_timestamp(), created_at));

ALTER TABLE refresh_tokens
    ALTER COLUMN family_id SET NOT NULL,
    ADD CONSTRAINT ck_refresh_tokens_rotation CHECK (
        rotated_at IS NULL OR (revoked_at IS NOT NULL AND rotated_at = revoked_at)
    );

CREATE INDEX ix_refresh_tokens_user_family ON refresh_tokens (user_id, family_id);
CREATE UNIQUE INDEX uq_refresh_tokens_active_family ON refresh_tokens (family_id) WHERE revoked_at IS NULL;

CREATE TRIGGER users_security_version
BEFORE UPDATE OF status, deleted_at, password_hash ON users
FOR EACH ROW EXECUTE FUNCTION bump_user_security_version();
