BEGIN;
SET LOCAL lock_timeout='3s';
CREATE TABLE IF NOT EXISTS jahannet_native.manager_passkeys (
    user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    credential_id text NOT NULL UNIQUE,
    public_key bytea NOT NULL,
    counter bigint NOT NULL CHECK (counter >= 0)
);
CREATE TABLE IF NOT EXISTS jahannet_native.passkey_challenges (
    session_id uuid PRIMARY KEY REFERENCES auth.sessions(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
    ceremony text NOT NULL CHECK (ceremony IN ('register','activate','authenticate','rotate')),
    challenge text NOT NULL,
    expires_at timestamptz NOT NULL,
    personal_hash text,
    credential_id text,
    public_key bytea,
    counter bigint
);
CREATE TABLE IF NOT EXISTS jahannet_native.passkey_sessions (
    session_id uuid PRIMARY KEY REFERENCES auth.sessions(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES jahannet_native.manager_passkeys(user_id) ON DELETE CASCADE
);
REVOKE ALL ON jahannet_native.manager_passkeys,jahannet_native.passkey_challenges,jahannet_native.passkey_sessions FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE,DELETE ON jahannet_native.manager_passkeys,jahannet_native.passkey_challenges,jahannet_native.passkey_sessions TO jahannet_api;
GRANT USAGE ON SCHEMA jahannet_native TO jahannet_owner;
GRANT SELECT ON jahannet_native.passkey_sessions TO jahannet_owner;
CREATE OR REPLACE FUNCTION arianagame_private.has_manager_auth_methods(p_claims jsonb)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
 SELECT CASE WHEN p_claims->>'aal'='aal2' AND jsonb_typeof(p_claims->'amr')='array'
   AND (p_claims->'amr') @> '[{"method":"password"}]'::jsonb
   AND NOT (p_claims->'amr') @> '[{"method":"oauth"}]'::jsonb THEN
   (p_claims->'amr') @> '[{"method":"totp"}]'::jsonb OR
   ((p_claims->'amr') @> '[{"method":"webauthn"}]'::jsonb AND EXISTS(
      SELECT 1 FROM jahannet_native.passkey_sessions s
      WHERE s.session_id::text=p_claims->>'session_id' AND s.user_id::text=p_claims->>'sub'))
 ELSE false END;
$$;
REVOKE ALL ON FUNCTION arianagame_private.has_manager_auth_methods(jsonb) FROM PUBLIC,anon,authenticated,service_role;
COMMIT;
