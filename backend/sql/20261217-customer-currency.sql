-- Run as jahannet_owner after the manager-secondary policy. No balance or opening is created.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
    OR current_user <> 'jahannet_owner' THEN
   RAISE EXCEPTION 'reviewed financial migration target and owner required';
 END IF;
END $$;

-- Restore only missing per-currency mutex rows, preserving all revisions and documents.
INSERT INTO jahannet_native.treasury_currency(currency) VALUES ('AFN'),('USD'),('TOMAN')
ON CONFLICT(currency) DO NOTHING;

CREATE TABLE jahannet_native.customer_currency_changes(
 request_id uuid PRIMARY KEY,
 actor uuid NOT NULL REFERENCES public.profiles(id),
 customer uuid NOT NULL REFERENCES public.profiles(id),
 old_currency text NOT NULL CHECK(old_currency IN ('AFN','USD','TOMAN')),
 new_currency text NOT NULL CHECK(new_currency IN ('AFN','USD','TOMAN')),
 changed_at timestamptz NOT NULL DEFAULT now(),
 CHECK(old_currency <> new_currency)
);
REVOKE ALL ON jahannet_native.customer_currency_changes FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
ALTER TABLE jahannet_native.customer_currency_changes ENABLE ROW LEVEL SECURITY;

CREATE FUNCTION public.admin_change_customer_currency(
 p_customer uuid, p_expected_currency text, p_currency text, p_request_id uuid
) RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE
 w public.wallets;
 customer_profile public.profiles;
 prior jahannet_native.customer_currency_changes;
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR public.arianagame_has_live_session() IS DISTINCT FROM true
    OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
   RAISE EXCEPTION 'verified manager required' USING ERRCODE='42501';
 END IF;
 IF p_customer IS NULL OR p_request_id IS NULL OR p_expected_currency IS NULL OR p_currency IS NULL
    OR p_expected_currency NOT IN ('AFN','USD','TOMAN') OR p_currency NOT IN ('AFN','USD','TOMAN')
    OR p_expected_currency=p_currency THEN
   RAISE EXCEPTION 'invalid currency request' USING ERRCODE='22023';
 END IF;
 PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('currency:'||p_request_id::text,27162));
 SELECT * INTO prior FROM jahannet_native.customer_currency_changes WHERE request_id=p_request_id;
 IF FOUND THEN
   IF ROW(prior.actor,prior.customer,prior.old_currency,prior.new_currency)
      IS DISTINCT FROM ROW(auth.uid(),p_customer,p_expected_currency,p_currency) THEN
     RAISE EXCEPTION 'REQUEST_CONFLICT' USING ERRCODE='PT409';
   END IF;
   RETURN jsonb_build_object('request_id',p_request_id,'currency',prior.new_currency);
 END IF;
 -- Same wallet lock as deposits, checkout and manual credit. Never re-denominate money.
 SELECT * INTO w FROM public.wallets WHERE user_id=p_customer FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'wallet not found' USING ERRCODE='PT404'; END IF;
 SELECT * INTO customer_profile FROM public.profiles WHERE id=p_customer AND role='customer' FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'customer required' USING ERRCODE='42501'; END IF;
 IF w.currency IS DISTINCT FROM p_expected_currency OR customer_profile.currency IS DISTINCT FROM w.currency
    OR customer_profile.currency_selection_pending THEN
   RAISE EXCEPTION 'WALLET_CURRENCY_CHANGED' USING ERRCODE='PT409';
 END IF;
 IF w.balance_minor IS DISTINCT FROM 0 THEN
   RAISE EXCEPTION 'NONZERO_WALLET' USING ERRCODE='PT409';
 END IF;
 IF EXISTS(SELECT 1 FROM public.orders WHERE user_id=p_customer AND status IN ('pending','processing'))
    OR EXISTS(SELECT 1 FROM public.deposit_requests WHERE user_id=p_customer AND status='pending') THEN
   RAISE EXCEPTION 'OPEN_FINANCIAL_REQUEST' USING ERRCODE='PT409';
 END IF;
 UPDATE public.profiles SET currency=p_currency,updated_at=now() WHERE id=p_customer;
 UPDATE public.wallets SET currency=p_currency,updated_at=now() WHERE id=w.id;
 INSERT INTO jahannet_native.customer_currency_changes(request_id,actor,customer,old_currency,new_currency)
 VALUES(p_request_id,auth.uid(),p_customer,w.currency,p_currency);
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'CUSTOMER_CURRENCY_CHANGED','wallet',w.id::text,
        w.currency||' -> '||p_currency||' customer='||p_customer::text||' request='||p_request_id::text);
 RETURN jsonb_build_object('request_id',p_request_id,'currency',p_currency);
END $$;
REVOKE ALL ON FUNCTION public.admin_change_customer_currency(uuid,text,text,uuid)
 FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.admin_change_customer_currency(uuid,text,text,uuid) TO authenticated;

-- Match the treasury report's last completion date. Amounts stay exact and separate.
CREATE FUNCTION public.admin_sales_week() RETURNS jsonb
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE today date := (now() AT TIME ZONE 'Asia/Kabul')::date;
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR public.arianagame_has_live_session() IS DISTINCT FROM true
    OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
   RAISE EXCEPTION 'verified manager required' USING ERRCODE='42501';
 END IF;
 RETURN (
   WITH completed AS (
     SELECT order_id, (max(created_at) AT TIME ZONE 'Asia/Kabul')::date AS day
     FROM public.order_status_history
     WHERE to_status='completed' AND created_at >= ((today-6)::timestamp AT TIME ZONE 'Asia/Kabul')
     GROUP BY order_id
   ), sales AS (
     SELECT c.day,o.currency,sum(o.price_minor) AS amount,count(*) AS n
     FROM completed c JOIN public.orders o ON o.id=c.order_id AND o.status='completed'
     GROUP BY c.day,o.currency
   )
   SELECT jsonb_agg(jsonb_build_object('day',today-i,'currency',unit,
      'amount',coalesce(s.amount,0)::text,'count',coalesce(s.n,0)) ORDER BY i DESC,unit)
   FROM generate_series(0,6) AS days(i)
   CROSS JOIN unnest(ARRAY['AFN','USD','TOMAN']) AS currencies(unit)
   LEFT JOIN sales s ON s.day=today-i AND s.currency=unit
 );
END $$;
REVOKE ALL ON FUNCTION public.admin_sales_week() FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.admin_sales_week() TO authenticated;
COMMIT;
