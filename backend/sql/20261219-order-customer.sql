BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN
 IF current_user<>'jahannet_owner' OR current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
 THEN RAISE EXCEPTION 'reviewed migration required'; END IF;
END $$;
-- No backfill. A historical sender is not proof of the final customer's name.
ALTER TABLE jahannet_native.order_snapshot ADD COLUMN customer text, ADD COLUMN for_other boolean;
CREATE FUNCTION jahannet_native.capture_customer() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
DECLARE
 beneficiary text:=nullif(btrim(current_setting('jahannet.final_customer',true)),'');
 item record; inferred text; chosen text;
BEGIN
 SELECT o.recipient_id,o.service_type,g.dial_prefix,p.provider_id INTO STRICT item
 FROM public.orders o JOIN public.products p ON p.id=o.product_id JOIN public.games g ON g.id=p.game_id
 WHERE o.id=NEW.order_id AND o.user_id=auth.uid();
 IF beneficiary IS NOT NULL AND (char_length(beneficiary) NOT BETWEEN 2 AND 100 OR beneficiary ~ '[[:cntrl:]]')
 THEN RAISE EXCEPTION 'invalid_customer' USING ERRCODE='22023'; END IF;
 NEW.customer:=coalesce(beneficiary,nullif(btrim(NEW.sender),''));
 NEW.for_other:=beneficiary IS NOT NULL;
 IF item.service_type IN ('mobile_recharge','internet_package') AND item.dial_prefix='+93' THEN
  inferred:=CASE
   WHEN item.recipient_id ~ '^[+]93(70|711)' THEN 'AWCC'
   WHEN item.recipient_id ~ '^[+]93(79|72[89])' THEN 'ROSHAN'
   WHEN item.recipient_id ~ '^[+]93(78|730)' THEN 'ETISALAT'
   WHEN item.recipient_id ~ '^[+]9374[4789]' THEN 'SALAAM'
   WHEN item.recipient_id ~ '^[+]93(77|76[4-7])' THEN 'ATOMA'
   WHEN item.recipient_id ~ '^[+]9375' THEN 'AFGHAN_TELECOM' END;
  chosen:=coalesce(NEW.provider_code,inferred);
  IF (item.provider_id IS NOT NULL OR item.service_type='mobile_recharge') THEN
   IF chosen IS NULL OR (inferred IS NOT NULL AND inferred<>chosen AND NOT (inferred='ATOMA' AND chosen='MTN'))
   THEN RAISE EXCEPTION 'order_network_mismatch' USING ERRCODE='PT409'; END IF;
   SELECT t.code,t.persian_name,t.logo_key INTO NEW.provider_code,NEW.network,NEW.logo
     FROM public.telecom_providers t WHERE t.code=chosen AND t.is_active FOR SHARE;
   IF NOT FOUND THEN RAISE EXCEPTION 'network_unavailable' USING ERRCODE='PT409'; END IF;
  END IF;
 END IF;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION jahannet_native.capture_customer() FROM PUBLIC,anon,authenticated,service_role;
CREATE TRIGGER capture_customer BEFORE INSERT ON jahannet_native.order_snapshot
 FOR EACH ROW EXECUTE FUNCTION jahannet_native.capture_customer();
CREATE OR REPLACE FUNCTION public.jahan_receipt_info(p_id uuid) RETURNS jsonb LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT jsonb_build_object('sender',s.sender,'customer',s.customer,'for_other',s.for_other,'code',s.provider_code,'network',s.network,'logo',s.logo,
 'face',coalesce(s.face,q.face_afn,CASE WHEN o.currency='AFN' THEN binding.custom_amount_minor END)::text,'unit',coalesce(s.unit,CASE WHEN q.face_afn IS NOT NULL OR (o.currency='AFN' AND binding.custom_amount_minor IS NOT NULL) THEN 'AFN' END),
 'rate',coalesce(s.rate,CASE WHEN q.face_afn IS NOT NULL THEN jsonb_build_object('base',q.base_afn::text,'quote',q.target_minor::text) END))
 FROM public.orders o LEFT JOIN jahannet_native.order_snapshot s ON s.order_id=o.id
 LEFT JOIN arianagame_private.order_quote_bindings binding ON binding.order_id=o.id
 LEFT JOIN jahannet_native.afghan_recharge_quotes q ON q.order_id=o.id
 WHERE o.id=p_id AND public.arianagame_has_live_session() AND (o.user_id=auth.uid() OR public.is_admin())
$$;
REVOKE ALL ON FUNCTION public.jahan_receipt_info(uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_receipt_info(uuid) TO authenticated;
COMMIT;
