-- Enforce two-password proof for enrolled managers; preserve other managers until safe enrollment.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN
 IF current_setting('jahannet.manager_secondary_transition',true) IS DISTINCT FROM 'owner-approved-v2'
 OR NOT EXISTS(SELECT 1 FROM jahannet_native.manager_auth_policy WHERE policy='dual-static-password-v2')
 THEN RAISE EXCEPTION 'Reviewed policy-v2 transition required'; END IF;
END $$;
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
 WHEN EXISTS(SELECT 1 FROM jahannet_native.manager_auth_policy WHERE enforce_secondary)
 OR EXISTS(SELECT 1 FROM jahannet_native.manager_secondary_credentials WHERE user_id::text=p_claims->>'sub') THEN false
 ELSE arianagame_private.has_legacy_manager_auth(p_claims) END;
$$;
COMMIT;
