-- Apply after 20261217-catalog-rates.sql. Reviewed staging migration. New quotes bind the SIM face amount separately from the debit.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
    OR current_user <> 'jahannet_owner' THEN RAISE EXCEPTION 'reviewed financial migration required'; END IF;
END $$;
CREATE TABLE jahannet_native.afghan_recharge_quotes (
 order_id uuid PRIMARY KEY REFERENCES public.orders(id),
 face_afn bigint NOT NULL CHECK(face_afn>0),
 base_afn bigint NOT NULL CHECK(base_afn>0),
 target_minor bigint NOT NULL CHECK(target_minor>0)
);
REVOKE ALL ON jahannet_native.afghan_recharge_quotes FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
-- Keep the original approved ratio for arbitrary amounts, avoiding double rounding.
CREATE FUNCTION public.afghan_recharge_rate(p_product_id text,p_currency text) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE base bigint; target bigint; approved jahannet_native.sale_rates;
BEGIN
 IF public.arianagame_has_live_session() IS NOT TRUE OR NOT EXISTS (
    SELECT 1 FROM public.wallets WHERE user_id=auth.uid() AND currency=p_currency
 ) THEN RAISE EXCEPTION 'Invalid wallet' USING ERRCODE='42501'; END IF;
 SELECT p.price_afn, CASE p_currency WHEN 'AFN' THEN p.price_afn WHEN 'USD' THEN p.price_usd_minor WHEN 'TOMAN' THEN p.price_toman END
 INTO base,target FROM public.products p JOIN public.games g ON g.id=p.game_id
 WHERE p.id=p_product_id AND p.catalog_visible AND p.is_active AND g.is_active AND g.service_type='mobile_recharge'
 AND (p.provider_id IS NULL OR EXISTS(SELECT 1 FROM public.telecom_providers t WHERE t.id=p.provider_id AND t.is_active))
 FOR SHARE OF p;
 IF base IS NULL OR target IS NULL OR base<=0 OR target<=0 THEN
  RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409'; END IF;
 SELECT r.* INTO approved FROM jahannet_native.sale_price_sources s JOIN jahannet_native.sale_rates r USING(src,dst)
 WHERE s.product=p_product_id AND ((s.src='AFN' AND s.dst=p_currency) OR (s.dst='AFN' AND s.src=p_currency));
 IF FOUND THEN
    IF approved.src='AFN' THEN base:=approved.base; target:=approved.quote;
    ELSE base:=approved.quote; target:=approved.base; END IF;
 END IF;
 RETURN jsonb_build_object('base',base::text,'quote',target::text);
END $$;
REVOKE ALL ON FUNCTION public.afghan_recharge_rate(text,text) FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.afghan_recharge_rate(text,text) TO authenticated;
CREATE FUNCTION public.place_afghan_recharge_v3(
 p_product_id text,p_recipient_id text,p_notes text,p_idempotency_key text,
 p_expected_currency text,p_expected_price_minor bigint,p_custom_amount_minor bigint
) RETURNS public.orders LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE
 result public.orders;
 original public.orders;
 rate jsonb;
 base bigint;
 target bigint;
BEGIN
 IF auth.uid() IS NULL OR public.arianagame_has_live_session() IS NOT TRUE THEN
  RAISE EXCEPTION 'Session expired' USING ERRCODE='42501';
 END IF;
 IF p_custom_amount_minor IS NULL OR p_custom_amount_minor<=0 OR p_expected_price_minor IS NULL OR p_expected_price_minor<=0
    OR p_idempotency_key IS NULL OR p_idempotency_key !~ '^afn3:[a-zA-Z0-9._:-]{1,123}$' THEN
  RAISE EXCEPTION 'ORDER_INVALID_REQUEST' USING ERRCODE='22023';
 END IF;
 PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_idempotency_key,27161));
 SELECT * INTO original FROM public.orders WHERE idempotency_key=p_idempotency_key;
 IF FOUND THEN
  IF original.user_id IS DISTINCT FROM auth.uid() OR NOT EXISTS (
    SELECT 1 FROM jahannet_native.afghan_recharge_quotes WHERE order_id=original.id AND face_afn=p_custom_amount_minor
  ) THEN RAISE EXCEPTION 'ORDER_RETRY_MISMATCH' USING ERRCODE='PT409'; END IF;
  -- v2 verifies all other fields and returns the original order before catalog checks.
  RETURN public.place_order_quoted_v2(p_product_id,p_recipient_id,p_notes,p_idempotency_key,
     p_expected_currency,p_expected_price_minor,p_expected_price_minor);
 END IF;
 PERFORM 1 FROM public.wallets WHERE user_id=auth.uid() FOR UPDATE;
 rate:=public.afghan_recharge_rate(p_product_id,p_expected_currency);
 base:=(rate->>'base')::bigint;
 target:=(rate->>'quote')::bigint;
 IF base IS NULL OR target IS NULL OR base<=0 OR target<=0 OR
    pg_catalog.div(p_custom_amount_minor::numeric*target*2+base,base::numeric*2) <> p_expected_price_minor THEN
  RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
 END IF;
 -- v2 enforces the linked game/network, wallet, session, sufficient balance and single ledger write.
 result:=public.place_order_quoted_v2(p_product_id,p_recipient_id,p_notes,p_idempotency_key,
    p_expected_currency,p_expected_price_minor,p_expected_price_minor);
 INSERT INTO jahannet_native.afghan_recharge_quotes VALUES(result.id,p_custom_amount_minor,base,target);
 UPDATE public.orders SET package_label='شارژ '||p_custom_amount_minor||' افغانی'
 WHERE id=result.id RETURNING * INTO STRICT result;
 RETURN result;
END $$;
REVOKE ALL ON FUNCTION public.place_afghan_recharge_v3(text,text,text,text,text,bigint,bigint)
 FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.place_afghan_recharge_v3(text,text,text,text,text,bigint,bigint) TO authenticated;
COMMIT;
