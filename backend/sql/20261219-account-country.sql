BEGIN;
SET LOCAL lock_timeout='5s';
ALTER TABLE jahannet_native.registrations ADD COLUMN country text CHECK(country ~ '^[A-Z]{2}$');
SET LOCAL ROLE jahannet_owner;
ALTER TABLE public.account_assistance_requests DROP CONSTRAINT account_assistance_requests_phone_e164_check,
 ADD CONSTRAINT account_assistance_requests_phone_e164_check CHECK(phone_e164 ~ '^\+(937[0-9]{8}|(?!93)[1-9][0-9]{7,14})$');
DO $country$
DECLARE f record; n int:=0;
BEGIN
 FOR f IN SELECT pg_get_functiondef(p.oid) AS body FROM pg_proc p JOIN pg_namespace ns ON ns.oid=p.pronamespace
 WHERE ns.nspname='public' AND p.proname IN ('guard_assisted_auth_insert','submit_account_assistance_request','issue_verified_account_invitation')
 LOOP
  IF position('^\+937[0-9]{8}$' in f.body)=0 THEN RAISE EXCEPTION 'unexpected phone contract'; END IF;
  EXECUTE replace(f.body,'^\+937[0-9]{8}$','^\+(937[0-9]{8}|(?!93)[1-9][0-9]{7,14})$');
  n:=n+1;
 END LOOP;
 IF n<>3 THEN RAISE EXCEPTION 'phone contract count'; END IF;
END $country$;
RESET ROLE;
-- Keep the source posting visible for audit and mark reversals on every page.
DO $report$
DECLARE body text;
BEGIN
 SELECT pg_get_functiondef('public.jahan_treasury_report(text,timestamptz,timestamptz,uuid,uuid,text,bigint,integer)'::regprocedure) INTO body;
 IF position('page AS (SELECT * FROM filtered ORDER BY created_at DESC,id LIMIT 50 OFFSET p_offset)' IN body)=0 THEN
   RAISE EXCEPTION 'unexpected treasury report';
 END IF;
 EXECUTE replace(body,'page AS (SELECT * FROM filtered ORDER BY created_at DESC,id LIMIT 50 OFFSET p_offset)',
 'page AS (SELECT f.*, EXISTS(SELECT 1 FROM jahannet_native.treasury_entry r WHERE r.reverses=f.id) AS reversed FROM filtered f ORDER BY f.created_at DESC,f.id LIMIT 50 OFFSET p_offset)');
END $report$;
COMMIT;
