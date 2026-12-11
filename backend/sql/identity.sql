-- Native, after api-grants. Run as the database owner with the API stopped.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'wrong database'; END IF; END $$;
CREATE OR REPLACE FUNCTION jahannet_native.mobile(value text)
RETURNS text IMMUTABLE STRICT LANGUAGE sql SET search_path='' AS $$
 SELECT '+93' || (regexp_match(regexp_replace(translate(value,
    '۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩','01234567890123456789'), '[[:space:]().  ‎‏‐‑‒–—―-]', '', 'g'),
    '^(?:(?:\+|00)?93)?0?(7[0-9]{8})$'))[1]
$$;
REVOKE ALL ON FUNCTION jahannet_native.mobile(text) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION jahannet_native.mobile(text) TO jahannet_api;
-- Fail the entire migration on ambiguous history. Never silently merge identities.
CREATE UNIQUE INDEX IF NOT EXISTS native_phone_identity ON auth.users(jahannet_native.mobile(phone));
CREATE UNIQUE INDEX IF NOT EXISTS native_registration_identity
 ON jahannet_native.registrations(jahannet_native.mobile(phone)) WHERE status IN ('pending','approved');
UPDATE auth.users SET phone=jahannet_native.mobile(phone)
 WHERE jahannet_native.mobile(phone) IS NOT NULL AND phone<>jahannet_native.mobile(phone);
UPDATE jahannet_native.registrations SET phone=jahannet_native.mobile(phone)
 WHERE jahannet_native.mobile(phone) IS NOT NULL AND phone<>jahannet_native.mobile(phone);
UPDATE public.profiles p SET phone=u.phone FROM auth.users u
 WHERE p.id=u.id AND p.role='customer' AND u.phone_confirmed_at IS NOT NULL
 AND jahannet_native.mobile(u.phone) IS NOT NULL AND p.phone<>u.phone
 AND (p.phone='' OR jahannet_native.mobile(p.phone)=u.phone);

-- The API marks only fresh password sessions issued to active, permanent managers.
-- Existing AAL1 sessions do not acquire new privileges by migration or refresh.
ALTER TABLE jahannet_native.sessions ADD COLUMN IF NOT EXISTS manager_access boolean NOT NULL DEFAULT false;
CREATE OR REPLACE FUNCTION public.assistance_operator_session_valid(p_actor uuid,p_session uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT arianagame_private.live_session(p_actor,p_session) AND EXISTS(
  SELECT FROM jahannet_native.sessions n JOIN auth.users u ON u.id=n.user_id
  JOIN public.profiles p ON p.id=u.id
  WHERE n.id=p_session AND n.user_id=p_actor AND n.manager_access
    AND n.access_expires>statement_timestamp() AND n.refresh_expires>statement_timestamp()
    AND n.amr @> '[{"method":"password"}]'::jsonb
    AND p.role='admin' AND p.is_active AND coalesce(u.raw_app_meta_data->>'owner_bootstrap','false')='false'
    AND (u.banned_until IS NULL OR u.banned_until<=statement_timestamp()))
$$;
CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT public.assistance_operator_session_valid(auth.uid(),(auth.jwt()->>'session_id')::uuid)
$$;
CREATE OR REPLACE FUNCTION jahannet_native.session_audit() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF EXISTS(SELECT FROM public.profiles WHERE id=NEW.user_id AND role='admin') THEN
  INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
  VALUES(NEW.user_id,'MANAGER_LOGIN','session',NEW.id::text,
    CASE WHEN NEW.manager_access THEN 'personal' ELSE 'setup' END);
 END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER native_session_audit AFTER INSERT ON jahannet_native.sessions
 FOR EACH ROW EXECUTE FUNCTION jahannet_native.session_audit();
-- Throttle state survives a gateway restart. No identifiers or passwords are stored here.
CREATE TABLE IF NOT EXISTS jahannet_native.login_windows(
 key_hash text PRIMARY KEY CHECK (length(key_hash)=64),
 expires timestamptz NOT NULL,
 attempts integer NOT NULL CHECK (attempts BETWEEN 1 AND 10)
);
CREATE INDEX IF NOT EXISTS login_window_expiry ON jahannet_native.login_windows(expires);
REVOKE ALL ON jahannet_native.login_windows FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE,DELETE ON jahannet_native.login_windows TO jahannet_api;

CREATE OR REPLACE FUNCTION jahannet_native.audit_manager_password() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.encrypted_password IS DISTINCT FROM OLD.encrypted_password
 AND EXISTS(SELECT FROM public.profiles WHERE id=NEW.id AND role='admin') THEN
  INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
  VALUES(NEW.id,'MANAGER_PASSWORD_CHANGED','profile',NEW.id::text,'password updated');
 END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER native_manager_password_audit AFTER UPDATE OF encrypted_password ON auth.users
 FOR EACH ROW EXECUTE FUNCTION jahannet_native.audit_manager_password();
COMMIT;
