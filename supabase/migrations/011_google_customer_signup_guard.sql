-- Keep public email auto-confirm OFF and protect administrator entry before enabling OAuth signup.
-- Existing confirmed Auth users are unchanged. Bootstrap any initial email-only owner securely
-- before this migration; GoTrue Admin CreateUser may confirm email only after its INSERT.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

CREATE FUNCTION arianagame_private.guard_new_auth_account_provider()
RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=''
AS $$
BEGIN
    -- The alphabetically earlier 005 BEFORE INSERT trigger independently requires
    -- and atomically consumes the server proof for every non-empty phone.
    IF COALESCE(NEW.phone,'')<>'' THEN RETURN NEW; END IF;
    IF pg_catalog.length(pg_catalog.btrim(COALESCE(NEW.email,'')))>0 AND (
          -- GoTrue sets app_metadata.provider before insert for actual OAuth.
          -- It confirms email later in the same Auth transaction.
          NEW.raw_app_meta_data->>'provider'='google'
          OR (NEW.raw_app_meta_data->>'provider'='email' AND NEW.email_confirmed_at IS NOT NULL)
       ) THEN RETURN NEW; END IF;
    RAISE EXCEPTION 'This enrollment method is not available' USING ERRCODE='42501';
END $$;
CREATE TRIGGER arianagame_guard_google_account_provider
  BEFORE INSERT ON auth.users FOR EACH ROW EXECUTE FUNCTION arianagame_private.guard_new_auth_account_provider();
REVOKE ALL ON FUNCTION arianagame_private.guard_new_auth_account_provider() FROM PUBLIC, anon, authenticated, service_role;

-- Do not automatically link Google to an existing manager identity. OAuth for
-- a brand-new customer already has the customer profile from the Auth INSERT.
CREATE FUNCTION arianagame_private.guard_google_customer_identity()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NEW.provider='google' AND NOT EXISTS(
   SELECT 1 FROM public.profiles p WHERE p.id=NEW.user_id AND p.role='customer'
 ) THEN RAISE EXCEPTION 'This identity is not available for this account' USING ERRCODE='42501'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER arianagame_guard_google_customer_identity
  BEFORE INSERT ON auth.identities FOR EACH ROW EXECUTE FUNCTION arianagame_private.guard_google_customer_identity();
REVOKE ALL ON FUNCTION arianagame_private.guard_google_customer_identity() FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION arianagame_private.has_manager_auth_methods(p_claims jsonb)
RETURNS boolean LANGUAGE sql IMMUTABLE SET search_path=''
AS $$
    SELECT CASE WHEN p_claims->>'aal'='aal2' AND pg_catalog.jsonb_typeof(p_claims->'amr')='array'
      THEN (p_claims->'amr') @> '[{"method":"password"},{"method":"totp"}]'::jsonb
       AND NOT (p_claims->'amr') @> '[{"method":"oauth"}]'::jsonb
      ELSE false END;
$$;
REVOKE ALL ON FUNCTION arianagame_private.has_manager_auth_methods(jsonb) FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
 SELECT arianagame_private.has_manager_auth_methods(auth.jwt())
    AND public.arianagame_has_live_session()
    AND EXISTS (SELECT 1 FROM public.profiles p WHERE p.id=auth.uid() AND p.role='admin' AND p.is_active);
$$;
REVOKE ALL ON FUNCTION public.is_admin() FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.is_admin() TO authenticated;
NOTIFY pgrst,'reload schema';
COMMIT;
