-- Additive support for owner-approved password + TOTP. Existing MFA/RLS gates are unchanged.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_setting('jahannet.manager_code_migration',true) IS DISTINCT FROM 'reviewed'
 THEN RAISE EXCEPTION 'reviewed manager code migration target required'; END IF; END $$;
CREATE TABLE jahannet_native.manager_code_grants(
 token_hash text PRIMARY KEY,user_id uuid NOT NULL REFERENCES auth.users(id),
 purpose text NOT NULL CHECK(purpose IN ('enroll','recover')),
 expires_at timestamptz NOT NULL,used_at timestamptz,
 issued_at timestamptz NOT NULL DEFAULT now(),issued_by text NOT NULL,reason text NOT NULL
);
CREATE TABLE jahannet_native.manager_code_enrollments(
 factor_id uuid PRIMARY KEY REFERENCES auth.mfa_factors(id) ON DELETE CASCADE,
 user_id uuid NOT NULL REFERENCES auth.users(id),
 session_id uuid NOT NULL REFERENCES auth.sessions(id) ON DELETE CASCADE,
 grant_hash text REFERENCES jahannet_native.manager_code_grants(token_hash),
 expires_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.manager_code_attempts(
 user_id uuid PRIMARY KEY REFERENCES auth.users(id),attempts integer NOT NULL,until_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.manager_code_audit(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),user_id uuid NOT NULL REFERENCES auth.users(id),
 session_id uuid,event text NOT NULL,created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX manager_code_audit_owner_time ON jahannet_native.manager_code_audit(user_id,created_at DESC);
REVOKE ALL ON jahannet_native.manager_code_grants,jahannet_native.manager_code_enrollments,
 jahannet_native.manager_code_attempts,jahannet_native.manager_code_audit FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,UPDATE ON jahannet_native.manager_code_grants TO jahannet_api;
GRANT SELECT,INSERT,UPDATE,DELETE ON jahannet_native.manager_code_enrollments,jahannet_native.manager_code_attempts TO jahannet_api;
GRANT INSERT ON jahannet_native.manager_code_audit TO jahannet_api;
COMMIT;
