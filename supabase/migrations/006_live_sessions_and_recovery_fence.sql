-- Only promote after the staging Auth / Android verification in STAGING-ACCOUNT-ASSISTANCE.md.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

CREATE SCHEMA arianagame_private;
REVOKE ALL ON SCHEMA arianagame_private FROM PUBLIC, anon, authenticated, service_role;
CREATE TABLE arianagame_private.recovery_fences (
    user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    request_id uuid NOT NULL UNIQUE,
    started_at timestamptz NOT NULL,
    session_after timestamptz,
    CHECK (session_after IS NULL OR session_after >= started_at)
);
ALTER TABLE arianagame_private.recovery_fences ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON arianagame_private.recovery_fences FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION arianagame_private.live_session(p_user uuid,p_session uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
    SELECT EXISTS (
      SELECT 1 FROM auth.sessions s
      JOIN public.profiles p ON p.id=s.user_id AND p.is_active
      LEFT JOIN arianagame_private.recovery_fences f ON f.user_id=s.user_id
      WHERE s.id=p_session AND s.user_id=p_user
      AND (s.not_after IS NULL OR s.not_after>pg_catalog.statement_timestamp())
      AND (f.user_id IS NULL OR (f.session_after IS NOT NULL AND s.created_at>f.session_after))
    );
$$;
REVOKE ALL ON FUNCTION arianagame_private.live_session(uuid,uuid) FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.arianagame_has_live_session()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
 SELECT arianagame_private.live_session(auth.uid(), CASE
   WHEN auth.jwt()->>'session_id' ~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$'
   THEN (auth.jwt()->>'session_id')::uuid END);
$$;
REVOKE ALL ON FUNCTION public.arianagame_has_live_session() FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.arianagame_has_live_session() TO authenticated;

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
 SELECT COALESCE(auth.jwt()->>'aal'='aal2',false)
    AND public.arianagame_has_live_session()
    AND EXISTS (SELECT 1 FROM public.profiles p WHERE p.id=auth.uid() AND p.role='admin' AND p.is_active);
$$;
REVOKE ALL ON FUNCTION public.is_admin() FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.is_admin() TO authenticated;

-- An additional restrictive policy is ANDed with the existing ownership/role policies.
DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['profiles','wallets','categories','banners','games','telecom_providers','products','orders',
      'order_status_history','ledger_transactions','deposit_requests','notifications','audit_logs','app_settings']
  LOOP
    EXECUTE pg_catalog.format('CREATE POLICY arianagame_live_session ON public.%I AS RESTRICTIVE FOR ALL TO authenticated USING ((SELECT public.arianagame_has_live_session())) WITH CHECK ((SELECT public.arianagame_has_live_session()))',t);
  END LOOP;
END $$;
CREATE POLICY arianagame_receipt_live_session ON storage.objects AS RESTRICTIVE FOR ALL TO authenticated
  USING (bucket_id IS DISTINCT FROM 'receipts' OR (SELECT public.arianagame_has_live_session()))
  WITH CHECK (bucket_id IS DISTINCT FROM 'receipts' OR (SELECT public.arianagame_has_live_session()));

-- SECURITY DEFINER RPCs bypass RLS. Keep their audited implementations private; preserve client signatures.
ALTER FUNCTION public.select_initial_currency(text) SET SCHEMA arianagame_private;
ALTER FUNCTION public.place_order_atomic(text,text,text,text,bigint) SET SCHEMA arianagame_private;
ALTER FUNCTION public.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text) SET SCHEMA arianagame_private;
ALTER FUNCTION public.admin_review_deposit_request(uuid,boolean,text) SET SCHEMA arianagame_private;
ALTER FUNCTION public.admin_update_order_status(uuid,text,text) SET SCHEMA arianagame_private;
REVOKE ALL ON ALL FUNCTIONS IN SCHEMA arianagame_private FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.select_initial_currency(p_currency text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.arianagame_has_live_session() THEN RAISE EXCEPTION 'Session expired' USING ERRCODE='42501'; END IF;
 PERFORM arianagame_private.select_initial_currency(p_currency);
END $$;

CREATE FUNCTION public.place_order_atomic(p_product_id text,p_recipient_id text,p_notes text,p_idempotency_key text,p_custom_amount_minor bigint DEFAULT NULL)
RETURNS public.orders LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.arianagame_has_live_session() THEN RAISE EXCEPTION 'Session expired' USING ERRCODE='42501'; END IF;
 RETURN arianagame_private.place_order_atomic(p_product_id,p_recipient_id,p_notes,p_idempotency_key,p_custom_amount_minor);
END $$;

CREATE FUNCTION public.admin_adjust_wallet_balance(p_target_user_id uuid,p_amount_minor bigint,p_is_credit boolean,p_payment_reference text,p_notes text,p_idempotency_key text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 PERFORM arianagame_private.admin_adjust_wallet_balance(p_target_user_id,p_amount_minor,p_is_credit,p_payment_reference,p_notes,p_idempotency_key);
END $$;

CREATE FUNCTION public.admin_review_deposit_request(p_deposit_id uuid,p_approve boolean,p_admin_note text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 PERFORM arianagame_private.admin_review_deposit_request(p_deposit_id,p_approve,p_admin_note);
END $$;

CREATE FUNCTION public.admin_update_order_status(p_order_id uuid,p_new_status text,p_note text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$ BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501'; END IF;
 PERFORM arianagame_private.admin_update_order_status(p_order_id,p_new_status,p_note);
END $$;

REVOKE ALL ON FUNCTION public.select_initial_currency(text),public.place_order_atomic(text,text,text,text,bigint),
  public.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text),public.admin_review_deposit_request(uuid,boolean,text),
  public.admin_update_order_status(uuid,text,text) FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.select_initial_currency(text),public.place_order_atomic(text,text,text,text,bigint),
  public.admin_adjust_wallet_balance(uuid,bigint,boolean,text,text,text),public.admin_review_deposit_request(uuid,boolean,text),
  public.admin_update_order_status(uuid,text,text) TO authenticated;

-- The Edge handler queries Auth for the signed token and checks its AAL2 before calling this server-only function.
CREATE FUNCTION public.assistance_operator_session_valid(p_actor uuid,p_session uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
 SELECT arianagame_private.live_session(p_actor,p_session)
   AND EXISTS(SELECT 1 FROM public.profiles p WHERE p.id=p_actor AND p.role='admin' AND p.is_active);
$$;

CREATE FUNCTION public.begin_assisted_recovery(p_request uuid,p_target uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
BEGIN
 IF NOT EXISTS (
   SELECT 1 FROM public.account_assistance_requests q
   JOIN public.profiles a ON a.id=q.reviewed_by AND a.role='admin' AND a.is_active
   JOIN public.profiles c ON c.id=q.target_user_id AND c.role='customer' AND c.is_active
   JOIN auth.users u ON u.id=c.id AND u.phone_confirmed_at IS NOT NULL
              AND u.phone IN (q.phone_e164,substring(q.phone_e164 from 2))
   WHERE q.id=p_request AND q.target_user_id=p_target AND q.request_type='password_recovery'
     AND q.status='consumed' AND q.consumed_at>pg_catalog.statement_timestamp()-interval '2 minutes'
 ) THEN RAISE EXCEPTION 'Recovery unavailable' USING ERRCODE='42501'; END IF;
 INSERT INTO arianagame_private.recovery_fences AS f(user_id,request_id,started_at,session_after)
 VALUES (p_target,p_request,pg_catalog.statement_timestamp(),NULL)
 ON CONFLICT (user_id) DO UPDATE SET request_id=EXCLUDED.request_id,started_at=EXCLUDED.started_at,session_after=NULL
 WHERE f.request_id IS DISTINCT FROM EXCLUDED.request_id
   AND (f.session_after IS NOT NULL OR f.started_at<pg_catalog.statement_timestamp()-interval '5 minutes');
 IF NOT FOUND THEN RAISE EXCEPTION 'Recovery is already being processed' USING ERRCODE='55000'; END IF;
END $$;

CREATE FUNCTION public.finish_assisted_recovery(p_request uuid,p_target uuid)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
BEGIN
 UPDATE arianagame_private.recovery_fences SET session_after=COALESCE(session_after,pg_catalog.statement_timestamp())
 WHERE user_id=p_target AND request_id=p_request;
 IF NOT FOUND THEN RAISE EXCEPTION 'Recovery unavailable' USING ERRCODE='42501'; END IF;
END $$;

REVOKE ALL ON FUNCTION public.assistance_operator_session_valid(uuid,uuid),public.begin_assisted_recovery(uuid,uuid),
 public.finish_assisted_recovery(uuid,uuid) FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.assistance_operator_session_valid(uuid,uuid),public.begin_assisted_recovery(uuid,uuid),
 public.finish_assisted_recovery(uuid,uuid) TO service_role;
NOTIFY pgrst, 'reload schema';
COMMIT;
