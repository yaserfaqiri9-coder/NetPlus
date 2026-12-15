-- Owner-approved dual-static-password-v2. Honest AAL1; manager authorization uses DB proof.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN
 IF current_setting('jahannet.manager_secondary_migration',true) IS DISTINCT FROM 'owner-approved-v2'
 OR coalesce(current_setting('jahannet.manager_secondary_review_sha256',true),'') !~ '^[0-9a-f]{64}$'
 THEN RAISE EXCEPTION 'exact reviewed owner policy-v2 migration required'; END IF;
END $$;
CREATE TABLE jahannet_native.manager_secondary_credentials(
 user_id uuid PRIMARY KEY REFERENCES auth.users(id),
 secret_hash text NOT NULL CHECK(secret_hash ~ '^\$2[aby]\$12\$'),
 revision bigint NOT NULL DEFAULT 1 CHECK(revision>0),
 created_at timestamptz NOT NULL DEFAULT now(),updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE jahannet_native.manager_secondary_sessions(
 session_id uuid PRIMARY KEY REFERENCES auth.sessions(id) ON DELETE CASCADE,
 user_id uuid NOT NULL REFERENCES auth.users(id),credential_revision bigint NOT NULL,
 expires_at timestamptz NOT NULL DEFAULT now()+interval '30 days'
);
CREATE INDEX manager_secondary_session_owner ON jahannet_native.manager_secondary_sessions(user_id);
CREATE TABLE jahannet_native.manager_secondary_attempts(
 user_id uuid PRIMARY KEY REFERENCES auth.users(id),attempts integer NOT NULL,until_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.manager_secondary_ip_attempts(
 ip_hash text PRIMARY KEY CHECK(ip_hash ~ '^[0-9a-f]{64}$'),
 attempts integer NOT NULL CHECK(attempts>0),until_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.manager_secondary_grants(
 token_hash text PRIMARY KEY,user_id uuid NOT NULL REFERENCES auth.users(id),
 purpose text NOT NULL CHECK(purpose IN ('enroll','recover')),
 expires_at timestamptz NOT NULL,used_at timestamptz,issued_at timestamptz NOT NULL DEFAULT now(),
 issued_by text NOT NULL,reason text NOT NULL
);
CREATE TABLE jahannet_native.manager_secondary_audit(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),user_id uuid NOT NULL REFERENCES auth.users(id),
 session_id uuid,event text NOT NULL,created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX manager_secondary_audit_owner_time ON jahannet_native.manager_secondary_audit(user_id,created_at DESC);
CREATE TABLE jahannet_native.manager_auth_policy(
 policy text PRIMARY KEY CHECK(policy='dual-static-password-v2'),
 owner_review_sha256 text NOT NULL CHECK(owner_review_sha256 ~ '^[0-9a-f]{64}$'),
 approved_at timestamptz NOT NULL DEFAULT now(),enforce_secondary boolean NOT NULL DEFAULT false
);
INSERT INTO jahannet_native.manager_auth_policy(policy,owner_review_sha256)
 VALUES('dual-static-password-v2',current_setting('jahannet.manager_secondary_review_sha256'));
REVOKE ALL ON jahannet_native.manager_secondary_credentials,jahannet_native.manager_secondary_sessions,
 jahannet_native.manager_secondary_attempts,jahannet_native.manager_secondary_ip_attempts,jahannet_native.manager_secondary_grants,
 jahannet_native.manager_secondary_audit,jahannet_native.manager_auth_policy FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE ON jahannet_native.manager_secondary_credentials,jahannet_native.manager_secondary_sessions,
 jahannet_native.manager_secondary_attempts,jahannet_native.manager_secondary_ip_attempts TO jahannet_api;
GRANT SELECT,UPDATE ON jahannet_native.manager_secondary_grants TO jahannet_api;
GRANT INSERT ON jahannet_native.manager_secondary_audit TO jahannet_api;
GRANT SELECT ON jahannet_native.manager_auth_policy TO jahannet_api;
GRANT SELECT ON jahannet_native.manager_secondary_credentials,jahannet_native.manager_secondary_sessions,
 jahannet_native.manager_auth_policy,jahannet_native.sessions TO jahannet_owner;

CREATE FUNCTION arianagame_private.has_legacy_manager_auth(p_claims jsonb)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT CASE WHEN p_claims->>'aal'='aal2' AND jsonb_typeof(p_claims->'amr')='array'
 AND (p_claims->'amr') @> '[{"method":"password"}]'::jsonb
 AND NOT (p_claims->'amr') @> '[{"method":"oauth"}]'::jsonb THEN
 (p_claims->'amr') @> '[{"method":"totp"}]'::jsonb OR
 ((p_claims->'amr') @> '[{"method":"webauthn"}]'::jsonb AND EXISTS(
 SELECT 1 FROM jahannet_native.passkey_sessions s
 WHERE s.session_id::text=p_claims->>'session_id' AND s.user_id::text=p_claims->>'sub'))
 ELSE false END;
$$;
REVOKE ALL ON FUNCTION arianagame_private.has_legacy_manager_auth(jsonb) FROM PUBLIC,anon,authenticated,service_role;
CREATE FUNCTION public.jahan_legacy_manager_auth(p_claims jsonb)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT arianagame_private.has_legacy_manager_auth(p_claims);
$$;
REVOKE ALL ON FUNCTION public.jahan_legacy_manager_auth(jsonb) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_legacy_manager_auth(jsonb) TO jahannet_api;
CREATE OR REPLACE FUNCTION arianagame_private.has_manager_auth_methods(p_claims jsonb)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT CASE WHEN
 p_claims->>'aal'='aal1' AND jsonb_typeof(p_claims->'amr')='array'
 AND (p_claims->'amr') @> '[{"method":"password"},{"method":"secondary_password"}]'::jsonb
 AND NOT (p_claims->'amr') @> '[{"method":"oauth"}]'::jsonb
 AND EXISTS(SELECT 1 FROM jahannet_native.manager_auth_policy WHERE policy='dual-static-password-v2')
 AND EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_sessions proof
 JOIN jahannet_native.manager_secondary_credentials credential ON credential.user_id=proof.user_id AND credential.revision=proof.credential_revision
 JOIN jahannet_native.sessions n ON n.id=proof.session_id AND n.user_id=proof.user_id
 WHERE proof.session_id::text=p_claims->>'session_id' AND proof.user_id::text=p_claims->>'sub'
 AND proof.expires_at>now() AND n.aal='aal1'
 AND n.amr @> '[{"method":"password"},{"method":"secondary_password"}]'::jsonb)
 THEN true
 WHEN EXISTS(SELECT 1 FROM jahannet_native.manager_auth_policy WHERE enforce_secondary) THEN false
 ELSE arianagame_private.has_legacy_manager_auth(p_claims) END;
$$;
REVOKE ALL ON FUNCTION arianagame_private.has_manager_auth_methods(jsonb) FROM PUBLIC,anon,authenticated,service_role;
-- Same role/live-session/row restrictions; method validation is centralized and versioned.
CREATE OR REPLACE FUNCTION public.jahan_hawala_is_manager() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT coalesce(public.is_admin() AND public.arianagame_has_live_session()
 AND arianagame_private.has_manager_auth_methods(auth.jwt()),false);
$$;
GRANT EXECUTE ON FUNCTION arianagame_private.has_manager_auth_methods(jsonb),
 arianagame_private.has_legacy_manager_auth(jsonb) TO jahannet_owner;
CREATE OR REPLACE FUNCTION public.jahan_registration_evidence_access(p_registration uuid,p_kind text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF public.is_admin() IS DISTINCT FROM true
 OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
  RAISE EXCEPTION 'verified manager session required' USING ERRCODE='42501';
 END IF;
 IF p_kind NOT IN ('document','selfie') OR NOT EXISTS(
  SELECT 1 FROM jahannet_native.registrations r JOIN jahannet_native.registration_assets a
   ON a.intake_id=r.identity_intake_id WHERE r.id=p_registration AND a.kind=p_kind
 ) THEN RAISE EXCEPTION 'evidence not found' USING ERRCODE='PT404'; END IF;
 INSERT INTO jahannet_native.registration_evidence_access(registration_id,reviewer,session_id,kind)
 VALUES(p_registration,auth.uid(),(auth.jwt()->>'session_id')::uuid,p_kind)
 ON CONFLICT(registration_id,reviewer,session_id,kind) DO UPDATE SET accessed_at=now();
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'REGISTRATION_EVIDENCE_VIEW','registration',p_registration::text,p_kind);
END $$;
COMMIT;
