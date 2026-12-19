BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN
 IF current_user<>'jahannet_owner' OR current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
 THEN RAISE EXCEPTION 'reviewed migration required'; END IF;
END $$;
ALTER TABLE jahannet_native.registrations ADD COLUMN pending_pin text, ADD COLUMN requested_currency text CHECK(requested_currency IN ('AFN','USD','TOMAN'));
CREATE TABLE jahannet_native.purchase_pin(
 owner uuid PRIMARY KEY REFERENCES public.profiles(id),hash text NOT NULL,
 failures int NOT NULL DEFAULT 0,blocked_until timestamptz,changed_at timestamptz NOT NULL DEFAULT now());
REVOKE ALL ON jahannet_native.purchase_pin FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE ON jahannet_native.purchase_pin TO jahannet_api;
ALTER TABLE public.games ADD COLUMN home_order integer NOT NULL DEFAULT 1000 CHECK(home_order>=0);
ALTER TABLE public.telecom_providers ADD COLUMN logo_key text NOT NULL DEFAULT '' CHECK(logo_key='' OR logo_key ~ '^np_media_[0-9a-f]{32}([.]jpg)?$');
ALTER TABLE public.games
 ADD COLUMN market_kind text NOT NULL DEFAULT '' CHECK(market_kind IN ('','internet','recharge','voice','sms')),
 ADD COLUMN country_name text NOT NULL DEFAULT '',
 ADD COLUMN dial_prefix text NOT NULL DEFAULT '+93',
 ADD COLUMN national_length integer NOT NULL DEFAULT 9,
 ADD COLUMN delivery_verified boolean NOT NULL DEFAULT false,
 ADD CONSTRAINT market_contract CHECK(market_kind='' OR
 (length(trim(country_name)) BETWEEN 2 AND 60 AND dial_prefix ~ '^[+][1-9][0-9]{0,2}$'
 AND national_length BETWEEN 5 AND 14 AND length(dial_prefix)+national_length<=16
 AND (dial_prefix<>'+93' OR national_length=9)
 AND ((market_kind='recharge' AND service_type='mobile_recharge') OR
 (market_kind IN ('internet','sms','voice') AND service_type='internet_package'))));
-- Preserve the domestic rules for all existing routes. Only a verified, explicitly
-- configured international market can use its own national numbering plan.
CREATE OR REPLACE FUNCTION jahannet_native.validate_order_recipient() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
DECLARE market public.games%ROWTYPE;
BEGIN
 IF NEW.service_type IN ('internet_package','mobile_recharge') THEN
  SELECT g.* INTO STRICT market FROM public.games g JOIN public.products p ON p.game_id=g.id WHERE p.id=NEW.product_id FOR SHARE OF g;
  IF market.market_kind<>'' AND market.dial_prefix<>'+93' THEN
   IF NOT market.delivery_verified OR NEW.recipient_id !~ '^[+][1-9][0-9]+$'
    OR left(NEW.recipient_id,length(market.dial_prefix))<>market.dial_prefix
    OR length(NEW.recipient_id)<>length(market.dial_prefix)+market.national_length
    THEN RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023'; END IF;
  ELSIF NEW.recipient_id !~ '^[+]937[0-9]{8}$' THEN RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023'; END IF;
 ELSIF NEW.service_type='game_topup' AND (length(btrim(NEW.recipient_id)) NOT BETWEEN 5 AND 128 OR NEW.recipient_id ~ '[[:cntrl:]]') THEN
   RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023';
 END IF;
 RETURN NEW;
END $$;
CREATE TABLE jahannet_native.order_snapshot(
 order_id uuid PRIMARY KEY REFERENCES public.orders(id),sender text,provider_code text,network text,logo text,
 face bigint,unit text,debit bigint NOT NULL,currency text NOT NULL,rate jsonb,created_at timestamptz NOT NULL DEFAULT now());
REVOKE ALL ON jahannet_native.order_snapshot FROM PUBLIC,anon,authenticated,service_role;
CREATE FUNCTION jahannet_native.snapshot_checkout() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE amount bigint:=nullif(current_setting('jahannet.face',true),'')::bigint; ratio jsonb; face_unit text; labelled text;
BEGIN
 IF current_setting('jahannet.purchase_owner',true) IS DISTINCT FROM NEW.user_id::text OR NEW.user_id IS DISTINCT FROM auth.uid()
 THEN RAISE EXCEPTION 'purchase_upgrade_required' USING ERRCODE='PT426'; END IF;
 IF EXISTS(SELECT 1 FROM public.products p JOIN public.games g ON g.id=p.game_id
  WHERE p.id=NEW.product_id AND g.market_kind<>'' AND
   (NOT g.delivery_verified OR p.provider_id IS NULL OR
    (g.dial_prefix<>'+93' AND amount IS NOT NULL) OR
    left(NEW.recipient_id,length(g.dial_prefix))<>g.dial_prefix OR
    NEW.recipient_id !~ '^[+][1-9][0-9]+$' OR length(NEW.recipient_id)<>length(g.dial_prefix)+g.national_length OR
    (g.dial_prefix='+93' AND NEW.recipient_id !~ '^[+]937[0-9]{8}$'))) THEN
  RAISE EXCEPTION 'ORDER_NETWORK_MISMATCH' USING ERRCODE='PT409'; END IF;
 IF amount IS NOT NULL AND NEW.currency<>'AFN' THEN
  IF current_setting('jahannet.purchase_method',true) IS DISTINCT FROM 'place_afghan_recharge_v3'
  THEN RAISE EXCEPTION 'purchase_upgrade_required' USING ERRCODE='PT426'; END IF;
  ratio:=public.afghan_recharge_rate(NEW.product_id,NEW.currency);
 ELSE
  SELECT jsonb_build_object('source',r.src,'target',r.dst,'base',r.base::text,'quote',r.quote::text,'version',r.changed_at)
  INTO ratio FROM jahannet_native.sale_price_sources s JOIN jahannet_native.sale_rates r USING(src,dst)
  WHERE s.product=NEW.product_id AND s.dst=NEW.currency;
 END IF;
 -- The amount label is a contract only for explicitly configured fixed top-ups.
 -- Whole units, not wallet minor units. Never parse historic free-form labels.
 IF amount IS NOT NULL THEN face_unit:='AFN';
 ELSIF NEW.service_type='mobile_recharge' THEN
  SELECT p.amount_label INTO labelled FROM public.products p JOIN public.games g ON g.id=p.game_id
   WHERE p.id=NEW.product_id AND g.market_kind='recharge' AND g.delivery_verified;
  IF FOUND THEN
   IF labelled IS NULL OR labelled !~ '^[1-9][0-9]{0,11} [A-Z]{3}$' THEN
    RAISE EXCEPTION 'recharge_face_required' USING ERRCODE='PT409'; END IF;
   amount:=split_part(labelled,' ',1)::bigint;
   face_unit:=split_part(labelled,' ',2);
  END IF;
 END IF;
 INSERT INTO jahannet_native.order_snapshot(order_id,sender,provider_code,network,logo,face,unit,debit,currency,rate)
 SELECT NEW.id,u.full_name,t.code,t.persian_name,t.logo_key,amount,face_unit,NEW.price_minor,NEW.currency,ratio
 FROM public.profiles u JOIN public.products p ON p.id=NEW.product_id
 LEFT JOIN public.telecom_providers t ON t.id=p.provider_id OR (p.provider_id IS NULL AND NEW.service_type='mobile_recharge' AND split_part(NEW.notes,chr(10),1)='شبکه: '||t.code)
 WHERE u.id=NEW.user_id;
 IF NOT FOUND THEN RAISE EXCEPTION 'missing order snapshot'; END IF;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION jahannet_native.snapshot_checkout() FROM PUBLIC,anon,authenticated,service_role;
CREATE TRIGGER snapshot_checkout AFTER INSERT ON public.orders FOR EACH ROW EXECUTE FUNCTION jahannet_native.snapshot_checkout();
CREATE FUNCTION public.jahan_receipt_info(p_id uuid) RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT jsonb_build_object('sender',s.sender,'code',s.provider_code,'network',s.network,'logo',s.logo,
 'face',coalesce(s.face,q.face_afn,CASE WHEN o.currency='AFN' THEN binding.custom_amount_minor END)::text,'unit',coalesce(s.unit,CASE WHEN q.face_afn IS NOT NULL OR (o.currency='AFN' AND binding.custom_amount_minor IS NOT NULL) THEN 'AFN' END),
 'rate',coalesce(s.rate,CASE WHEN q.face_afn IS NOT NULL THEN jsonb_build_object('base',q.base_afn::text,'quote',q.target_minor::text) END))
 FROM public.orders o LEFT JOIN jahannet_native.order_snapshot s ON s.order_id=o.id
 LEFT JOIN arianagame_private.order_quote_bindings binding ON binding.order_id=o.id
 LEFT JOIN jahannet_native.afghan_recharge_quotes q ON q.order_id=o.id
 WHERE o.id=p_id AND public.arianagame_has_live_session() AND (o.user_id=auth.uid() OR public.is_admin())
$$;
REVOKE ALL ON FUNCTION public.jahan_receipt_info(uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_receipt_info(uuid) TO authenticated;
CREATE INDEX orders_recharge_window ON public.orders(user_id,created_at DESC,id DESC) WHERE service_type='mobile_recharge';
COMMIT;
