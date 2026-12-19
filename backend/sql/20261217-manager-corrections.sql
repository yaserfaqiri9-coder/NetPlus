BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
    OR current_user<>'jahannet_owner' THEN RAISE EXCEPTION 'reviewed financial migration required'; END IF;
END $$;
CREATE FUNCTION public.jahan_open_order_change(p_order_id uuid, p_operation text, p_expected_updated timestamp with time zone, p_price_minor bigint, p_recipient text, p_notes text, p_reason text, p_key uuid)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
    o public.orders;
    w public.wallets;
    prior arianagame_private.completed_order_changes;
    actor_id uuid := auth.uid();
    request_data jsonb;
    before_data jsonb;
    after_data jsonb;
    movement bigint := 0;
    net_paid numeric;
    new_leg uuid;
    reason text := btrim(p_reason);
    event_label text;
BEGIN
    IF public.is_admin() IS DISTINCT FROM true OR actor_id IS NULL OR public.arianagame_has_live_session() IS NOT TRUE OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS NOT TRUE THEN RAISE EXCEPTION 'manager required' USING ERRCODE='42501'; END IF;
    IF p_key IS NULL OR p_expected_updated IS NULL OR p_operation IS NULL OR p_operation <> 'edit'
       OR coalesce(length(reason),0) NOT BETWEEN 1 AND 500 THEN RAISE EXCEPTION 'invalid correction' USING ERRCODE='22023'; END IF;
    SELECT * INTO STRICT o FROM public.orders WHERE id=p_order_id FOR UPDATE;
    request_data:=jsonb_build_array(p_operation,p_expected_updated,p_price_minor,p_recipient,p_notes,reason);
    SELECT * INTO prior FROM arianagame_private.completed_order_changes WHERE request_id=p_key;
    IF FOUND THEN
      IF prior.order_id<>o.id OR prior.actor<>actor_id OR prior.request<>request_data THEN
        RAISE EXCEPTION 'correction key conflict' USING ERRCODE='PT409';
      END IF;
      RETURN p_key;
    END IF;
    IF o.status NOT IN ('pending','processing') OR date_trunc('milliseconds',o.updated_at)<>date_trunc('milliseconds',p_expected_updated)
    THEN RAISE EXCEPTION 'order changed; reopen details' USING ERRCODE='PT409'; END IF;
    IF NOT EXISTS(SELECT 1 FROM jahannet_native.fulfillment f WHERE f.order_id=o.id AND f.manager_id=actor_id AND NOT f.uncertain FOR UPDATE)
       THEN RAISE EXCEPTION 'claim order first' USING ERRCODE='PT409'; END IF;
    before_data:=jsonb_build_object('price',o.price_minor::text,'recipient',o.recipient_id,'notes',o.notes,'status',o.status);
    IF p_operation='edit' THEN
      IF p_price_minor IS NULL OR p_price_minor<=0 OR coalesce(length(btrim(p_recipient)),0) NOT BETWEEN 4 AND 128
         OR p_recipient ~ '[[:cntrl:]]' OR p_notes IS NULL OR length(p_notes)>2000
         OR (o.recipient_id IS DISTINCT FROM btrim(p_recipient) AND
             ((o.service_type IN ('mobile_recharge','internet_package') AND btrim(p_recipient) !~ '^\+937[0-9]{8}$')
              OR (o.service_type='game_topup' AND length(btrim(p_recipient))<5))) THEN
        RAISE EXCEPTION 'invalid price or destination' USING ERRCODE='22023';
      END IF;
      IF (p_price_minor,btrim(p_recipient),p_notes) IS NOT DISTINCT FROM (o.price_minor,o.recipient_id,o.notes) THEN
        RAISE EXCEPTION 'no changes' USING ERRCODE='22023';
      END IF;
      movement:=o.price_minor-p_price_minor;
      event_label:='اصلاح سفارش در حال اجرا';
    END IF;
    IF movement<>0 THEN
      SELECT * INTO STRICT w FROM public.wallets WHERE user_id=o.user_id FOR UPDATE;
      IF w.currency<>o.currency OR NOT EXISTS (
         SELECT FROM public.ledger_transactions WHERE idempotency_key='debit:'||o.idempotency_key AND type='order_debit'
           AND direction='debit' AND wallet_id=w.id AND user_id=o.user_id AND currency=o.currency AND reference_id=o.order_number
      ) THEN RAISE EXCEPTION 'original payment not verified' USING ERRCODE='PT409'; END IF;
      SELECT sum(CASE WHEN direction='debit' THEN amount_minor ELSE -amount_minor END) INTO net_paid
        FROM public.ledger_transactions WHERE reference_id=o.order_number AND wallet_id=w.id AND user_id=o.user_id AND currency=o.currency AND type IN ('order_debit','order_refund');
      IF net_paid IS DISTINCT FROM o.price_minor::numeric THEN RAISE EXCEPTION 'order ledger mismatch' USING ERRCODE='PT409'; END IF;
      IF w.balance_minor::numeric+movement<0 THEN RAISE EXCEPTION 'موجودی کیف پول مشتری کافی نیست.' USING ERRCODE='PT409'; END IF;
      UPDATE public.wallets SET balance_minor=w.balance_minor+movement,updated_at=clock_timestamp() WHERE id=w.id;
      INSERT INTO public.ledger_transactions(user_id,wallet_id,type,direction,currency,amount_minor,balance_before_minor,balance_after_minor,reference_id,description,created_by,idempotency_key)
      VALUES(o.user_id,w.id,CASE WHEN movement>0 THEN 'order_refund' ELSE 'order_debit' END,CASE WHEN movement>0 THEN 'credit' ELSE 'debit' END,
        o.currency,abs(movement),w.balance_minor,w.balance_minor+movement,o.order_number,event_label,actor_id::text,
        'open-edit:'||p_key) RETURNING id INTO new_leg;
    END IF;
    UPDATE public.orders SET recipient_id=coalesce(btrim(p_recipient),recipient_id), notes=coalesce(p_notes,notes),price_minor=coalesce(p_price_minor,price_minor),
      updated_at=greatest(clock_timestamp(),o.updated_at+interval '1 millisecond') WHERE id=o.id RETURNING * INTO o;
    after_data:=jsonb_build_object('price',o.price_minor::text,'recipient',o.recipient_id,'notes',o.notes,'status',o.status);
    INSERT INTO arianagame_private.completed_order_changes(request_id,order_id,actor,operation,reason,request,before_record,after_record,wallet_change,ledger_id)
      VALUES(p_key,o.id,actor_id,p_operation,reason,request_data,before_data,after_data,movement,new_leg);
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(actor_id,
        'OPEN_ORDER_EDIT','order',o.id::text,reason||' ['||p_key||']');
    INSERT INTO public.notifications(user_id,title,body,type,related_order_id) VALUES(o.user_id,event_label||' #'||o.order_number,reason,'order',o.id);
    RETURN p_key;
END $function$;


-- Keep linked network checks for changed recipients as well as initial orders.
CREATE TRIGGER jahan_validate_open_recipient BEFORE UPDATE OF recipient_id ON public.orders
 FOR EACH ROW WHEN (OLD.status IN ('processing','pending') AND NEW.recipient_id IS DISTINCT FROM OLD.recipient_id)
 EXECUTE FUNCTION arianagame_private.require_visible_order_product();
CREATE TABLE jahannet_native.allocation_replacements(
 request_id uuid PRIMARY KEY, actor uuid NOT NULL REFERENCES public.profiles(id),
 original uuid NOT NULL UNIQUE REFERENCES jahannet_native.treasury_entry(id),
 replacement uuid NOT NULL UNIQUE REFERENCES jahannet_native.treasury_entry(id),
 amount bigint NOT NULL CHECK(amount>0),reason text NOT NULL,created_at timestamptz NOT NULL DEFAULT now());
REVOKE ALL ON jahannet_native.allocation_replacements FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
CREATE FUNCTION public.jahan_allocation_replace(p_entry uuid,p_amount bigint,p_reason text,p_key uuid) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE orig jahannet_native.treasury_entry; prior jahannet_native.allocation_replacements; replacement_id uuid;
BEGIN
 IF public.is_admin() IS NOT TRUE OR public.arianagame_has_live_session() IS NOT TRUE OR
    arianagame_private.has_manager_auth_methods(auth.jwt()) IS NOT TRUE THEN RAISE EXCEPTION 'manager required' USING ERRCODE='42501'; END IF;
 IF p_key IS NULL OR p_entry IS NULL OR coalesce(length(btrim(p_reason)),0) NOT BETWEEN 1 AND 500
    OR coalesce(p_amount,0)<=0 THEN RAISE EXCEPTION 'invalid correction' USING ERRCODE='22023'; END IF;
 PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_key::text,27165));
 SELECT * INTO prior FROM jahannet_native.allocation_replacements WHERE request_id=p_key;
 IF FOUND THEN
  IF (prior.actor,prior.original,prior.amount,prior.reason) IS DISTINCT FROM (auth.uid(),p_entry,p_amount,btrim(p_reason))
   THEN RAISE EXCEPTION 'correction mismatch' USING ERRCODE='PT409'; END IF;
  RETURN prior.replacement;
 END IF;
 SELECT * INTO STRICT orig FROM jahannet_native.treasury_entry WHERE id=p_entry FOR UPDATE;
 IF orig.kind<>'allocation' OR orig.customer IS NULL OR -orig.delta=p_amount OR
    EXISTS(SELECT 1 FROM jahannet_native.treasury_entry WHERE reverses=orig.id)
 THEN RAISE EXCEPTION 'not an open allocation' USING ERRCODE='PT409'; END IF;
 PERFORM public.jahan_treasury_reverse(orig.id,btrim(p_reason),p_key);
 PERFORM set_config('jahannet.reverse_entry','',true);
 PERFORM public.admin_adjust_wallet_balance_v2(orig.customer,p_amount,true,orig.id::text,btrim(p_reason),'replace:'||p_key,orig.currency);
 SELECT t.id INTO STRICT replacement_id FROM jahannet_native.treasury_entry t JOIN public.ledger_transactions l ON l.id=t.wallet_entry
  WHERE t.customer=orig.customer AND t.kind='allocation' AND l.idempotency_key='adjust:replace:'||p_key;
 INSERT INTO jahannet_native.allocation_replacements VALUES(p_key,auth.uid(),orig.id,replacement_id,p_amount,btrim(p_reason),now());
 RETURN replacement_id;
END $$;
REVOKE ALL ON FUNCTION public.jahan_open_order_change(uuid,text,timestamptz,bigint,text,text,text,uuid),
 public.jahan_allocation_replace(uuid,bigint,text,uuid) FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.jahan_open_order_change(uuid,text,timestamptz,bigint,text,text,text,uuid),
 public.jahan_allocation_replace(uuid,bigint,text,uuid) TO authenticated;
COMMIT;
