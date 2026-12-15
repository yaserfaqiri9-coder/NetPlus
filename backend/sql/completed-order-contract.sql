-- Reconstructed from owner-authorized read-only schema metadata, 2026-12-14.
-- Fresh-schema reconstruction only; existing production objects must not be recreated.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed' THEN RAISE EXCEPTION 'reviewed financial target required'; END IF; END $$;
CREATE TABLE arianagame_private.completed_order_changes (
    request_id uuid NOT NULL,
    order_id uuid NOT NULL,
    actor uuid NOT NULL,
    operation text NOT NULL,
    reason text NOT NULL,
    request jsonb NOT NULL,
    before_record jsonb NOT NULL,
    after_record jsonb NOT NULL,
    wallet_change bigint NOT NULL,
    ledger_id uuid,
    created_at timestamp with time zone DEFAULT clock_timestamp() NOT NULL,
    CONSTRAINT completed_order_changes_operation_check CHECK ((operation = ANY (ARRAY['edit'::text, 'cancel'::text])))
);


--
-- Name: completed_order_changes completed_order_changes_pkey; Type: CONSTRAINT; Schema: arianagame_private; Owner: -
--

ALTER TABLE ONLY arianagame_private.completed_order_changes
    ADD CONSTRAINT completed_order_changes_pkey PRIMARY KEY (request_id);


--
-- Name: completed_order_cancel_once; Type: INDEX; Schema: arianagame_private; Owner: -
--

CREATE UNIQUE INDEX completed_order_cancel_once ON arianagame_private.completed_order_changes USING btree (order_id) WHERE (operation = 'cancel'::text);


--
-- Name: completed_order_changes_order; Type: INDEX; Schema: arianagame_private; Owner: -
--

CREATE INDEX completed_order_changes_order ON arianagame_private.completed_order_changes USING btree (order_id, created_at);


--
-- Name: completed_order_changes completed_order_changes_ledger_id_fkey; Type: FK CONSTRAINT; Schema: arianagame_private; Owner: -
--

ALTER TABLE ONLY arianagame_private.completed_order_changes
    ADD CONSTRAINT completed_order_changes_ledger_id_fkey FOREIGN KEY (ledger_id) REFERENCES public.ledger_transactions(id);


--
-- Name: completed_order_changes completed_order_changes_order_id_fkey; Type: FK CONSTRAINT; Schema: arianagame_private; Owner: -
--

ALTER TABLE ONLY arianagame_private.completed_order_changes
    ADD CONSTRAINT completed_order_changes_order_id_fkey FOREIGN KEY (order_id) REFERENCES public.orders(id);



REVOKE ALL ON arianagame_private.completed_order_changes FROM PUBLIC,anon,authenticated,service_role;
CREATE OR REPLACE FUNCTION public.jahan_completed_order_change(p_order_id uuid, p_operation text, p_expected_updated timestamp with time zone, p_price_minor bigint, p_recipient text, p_notes text, p_reason text, p_key uuid)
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
    IF public.is_admin() IS DISTINCT FROM true OR actor_id IS NULL THEN RAISE EXCEPTION 'manager required' USING ERRCODE='42501'; END IF;
    IF p_key IS NULL OR p_expected_updated IS NULL OR p_operation IS NULL OR p_operation NOT IN ('edit','cancel')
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
    IF o.status<>'completed' OR date_trunc('milliseconds',o.updated_at)<>date_trunc('milliseconds',p_expected_updated)
    THEN RAISE EXCEPTION 'order changed; reopen details' USING ERRCODE='PT409'; END IF;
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
      event_label:='اصلاح سفارش تکمیل‌شده';
    ELSE
      IF p_price_minor IS NOT NULL OR p_recipient IS NOT NULL OR p_notes IS NOT NULL THEN RAISE EXCEPTION 'unexpected cancellation fields' USING ERRCODE='22023'; END IF;
      movement:=o.price_minor;
      event_label:='لغو سفارش و استرداد وجه';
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
        CASE WHEN p_operation='cancel' THEN 'refund:'||o.id ELSE 'completed-edit:'||p_key END) RETURNING id INTO new_leg;
    END IF;
    UPDATE public.orders SET status=CASE WHEN p_operation='cancel' THEN 'cancelled' ELSE status END,
      rejection_reason=CASE WHEN p_operation='cancel' THEN reason ELSE rejection_reason END,
      recipient_id=coalesce(btrim(p_recipient),recipient_id), notes=coalesce(p_notes,notes),price_minor=coalesce(p_price_minor,price_minor),
      updated_at=greatest(clock_timestamp(),o.updated_at+interval '1 millisecond') WHERE id=o.id RETURNING * INTO o;
    after_data:=jsonb_build_object('price',o.price_minor::text,'recipient',o.recipient_id,'notes',o.notes,'status',o.status);
    INSERT INTO arianagame_private.completed_order_changes(request_id,order_id,actor,operation,reason,request,before_record,after_record,wallet_change,ledger_id)
      VALUES(p_key,o.id,actor_id,p_operation,reason,request_data,before_data,after_data,movement,new_leg);
    IF p_operation='cancel' THEN
      INSERT INTO public.order_status_history(order_id,from_status,to_status,note,changed_by)
        SELECT o.id,'completed','cancelled',reason,full_name FROM public.profiles WHERE id=actor_id;
    END IF;
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(actor_id,
        CASE WHEN p_operation='cancel' THEN 'COMPLETED_ORDER_CANCEL' ELSE 'COMPLETED_ORDER_EDIT' END,'order',o.id::text,reason||' ['||p_key||']');
    INSERT INTO public.notifications(user_id,title,body,type,related_order_id) VALUES(o.user_id,event_label||' #'||o.order_number,reason,'order',o.id);
    RETURN p_key;
END $function$;

CREATE OR REPLACE FUNCTION public.jahan_completed_order_history(p_order_id uuid)
 RETURNS TABLE(operation text, reason text, before_record jsonb, after_record jsonb, wallet_change text)
 LANGUAGE plpgsql
 STABLE SECURITY DEFINER
 SET search_path TO ''
AS $function$
BEGIN
 IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'manager required' USING ERRCODE='42501'; END IF;
 RETURN QUERY SELECT c.operation,c.reason,c.before_record,c.after_record,c.wallet_change::text
 FROM arianagame_private.completed_order_changes c WHERE c.order_id=p_order_id ORDER BY c.created_at,c.request_id;
END $function$;


REVOKE ALL ON FUNCTION public.jahan_completed_order_change(uuid,text,timestamptz,bigint,text,text,text,uuid),public.jahan_completed_order_history(uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_completed_order_change(uuid,text,timestamptz,bigint,text,text,text,uuid),public.jahan_completed_order_history(uuid) TO authenticated;
COMMIT;
