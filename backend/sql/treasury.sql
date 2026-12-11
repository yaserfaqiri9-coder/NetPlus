BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'wrong database'; END IF; END $$;
CREATE TABLE jahannet_native.treasury_currency(revision bigint NOT NULL DEFAULT 0,currency text PRIMARY KEY CHECK(currency IN ('AFN','USD','TOMAN')));
INSERT INTO jahannet_native.treasury_currency(currency) VALUES ('AFN'),('USD'),('TOMAN');
CREATE TABLE jahannet_native.treasury_entry(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), currency text NOT NULL REFERENCES jahannet_native.treasury_currency,
 kind text NOT NULL CHECK(kind IN ('opening','funding','allocation','return','correction')),
 delta bigint NOT NULL CHECK(delta<>0 OR kind='opening'),before_minor bigint NOT NULL CHECK(before_minor>=0),after_minor bigint NOT NULL CHECK(after_minor>=0),
 CONSTRAINT treasury_arithmetic CHECK(before_minor::numeric+delta=after_minor),
 actor uuid NOT NULL REFERENCES public.profiles,customer uuid REFERENCES public.profiles,wallet_entry uuid UNIQUE REFERENCES public.ledger_transactions,
 reverses uuid UNIQUE REFERENCES jahannet_native.treasury_entry,request_key text NOT NULL UNIQUE,
 reference text NOT NULL,reason text NOT NULL,created_at timestamptz NOT NULL DEFAULT clock_timestamp());
CREATE UNIQUE INDEX treasury_opening_once ON jahannet_native.treasury_entry(currency) WHERE kind='opening';
CREATE UNIQUE INDEX treasury_funding_document ON jahannet_native.treasury_entry(currency,lower(btrim(reference))) WHERE kind IN ('opening','funding');
CREATE INDEX treasury_history ON jahannet_native.treasury_entry(currency,created_at DESC);
CREATE FUNCTION jahannet_native.treasury_immutable() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$ BEGIN RAISE EXCEPTION 'immutable ledger'; END $$;
CREATE TRIGGER treasury_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON jahannet_native.treasury_entry FOR EACH STATEMENT EXECUTE FUNCTION jahannet_native.treasury_immutable();
CREATE FUNCTION jahannet_native.post_treasury(c text,k text,d bigint,customer_id uuid,leg uuid,rev uuid,rkey text,doc text,note text)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE bal bigint; old jahannet_native.treasury_entry; orig jahannet_native.treasury_entry; eid uuid;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501'; END IF;
 IF length(btrim(doc)) NOT BETWEEN 1 AND 200 OR length(btrim(note)) NOT BETWEEN 1 AND 500 OR length(rkey) NOT BETWEEN 4 AND 250 OR (d=0 AND k<>'opening') THEN RAISE EXCEPTION 'invalid document' USING ERRCODE='22023'; END IF;
 UPDATE jahannet_native.treasury_currency SET revision=revision+1 WHERE currency=c;
 IF NOT FOUND THEN RAISE EXCEPTION 'invalid currency' USING ERRCODE='22023'; END IF;
 SELECT * INTO old FROM jahannet_native.treasury_entry WHERE request_key=rkey;
 IF FOUND THEN
 IF ROW(old.currency,old.kind,old.delta,old.customer,old.wallet_entry,old.reverses,old.reference,old.reason,old.actor) IS DISTINCT FROM ROW(c,k,d,customer_id,leg,rev,doc,note,auth.uid()) THEN RAISE EXCEPTION 'request conflict' USING ERRCODE='PT409'; END IF;
 RETURN old.id; END IF;
 IF k<>'opening' AND NOT EXISTS(SELECT 1 FROM jahannet_native.treasury_entry WHERE currency=c AND kind='opening') THEN RAISE EXCEPTION 'documented opening required' USING ERRCODE='PT409'; END IF;
 IF rev IS NOT NULL THEN
 SELECT * INTO STRICT orig FROM jahannet_native.treasury_entry WHERE id=rev;
 IF orig.currency<>c OR orig.delta<>-d OR orig.customer IS DISTINCT FROM customer_id OR
 NOT ((orig.kind='allocation' AND k='return') OR (orig.kind IN ('opening','funding') AND k='correction')) THEN RAISE EXCEPTION 'invalid reversal' USING ERRCODE='PT409'; END IF;
 END IF;
 SELECT coalesce(sum(delta),0) INTO bal FROM jahannet_native.treasury_entry WHERE currency=c;
 IF bal::numeric+d<0 THEN RAISE EXCEPTION 'insufficient treasury balance' USING ERRCODE='PT409'; END IF;
 INSERT INTO jahannet_native.treasury_entry(currency,kind,delta,before_minor,after_minor,actor,customer,wallet_entry,reverses,request_key,reference,reason)
 VALUES(c,k,d,bal,bal+d,auth.uid(),customer_id,leg,rev,rkey,doc,note) RETURNING id INTO eid;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(auth.uid(),'TREASURY_POST','treasury_entry',eid::text,k||':'||c);
 RETURN eid;
END $$;
CREATE FUNCTION jahannet_native.match_wallet_leg() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE rev uuid;
BEGIN
 IF NEW.type IN ('manual_deposit','admin_adjustment') THEN
 IF NEW.direction='debit' THEN
 rev:=nullif(current_setting('jahannet.reverse_entry',true),'')::uuid;
 IF rev IS NULL THEN RAISE EXCEPTION 'use a linked reversal' USING ERRCODE='PT409'; END IF;
 END IF;
 PERFORM jahannet_native.post_treasury(NEW.currency,CASE WHEN rev IS NULL THEN 'allocation' ELSE 'return' END,CASE WHEN rev IS NULL THEN -NEW.amount_minor ELSE NEW.amount_minor END,NEW.user_id,NEW.id,rev,'wallet:'||NEW.id,NEW.reference_id,NEW.description);
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER treasury_match_wallet AFTER INSERT ON public.ledger_transactions FOR EACH ROW EXECUTE FUNCTION jahannet_native.match_wallet_leg();
CREATE FUNCTION public.jahan_treasury_fund(p_currency text,p_kind text,p_amount bigint,p_document text,p_reason text,p_key uuid) RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN IF p_kind NOT IN ('opening','funding') OR p_amount<0 OR (p_amount=0 AND p_kind<>'opening') THEN RAISE EXCEPTION 'invalid funding' USING ERRCODE='22023'; END IF;
RETURN jahannet_native.post_treasury(p_currency,p_kind,p_amount,NULL,NULL,NULL,'fund:'||p_key,btrim(p_document),btrim(p_reason)); END $$;
CREATE FUNCTION public.jahan_treasury_reverse(p_entry uuid,p_reason text,p_key uuid) RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE orig jahannet_native.treasury_entry; result uuid;
BEGIN IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501'; END IF;
 SELECT * INTO STRICT orig FROM jahannet_native.treasury_entry WHERE id=p_entry;
 IF orig.kind IN ('opening','funding') THEN RETURN jahannet_native.post_treasury(orig.currency,'correction',-orig.delta,NULL,NULL,orig.id,'reverse:'||p_key,orig.reference,p_reason); END IF;
 IF orig.kind<>'allocation' OR length(trim(p_reason)) NOT BETWEEN 1 AND 500 THEN RAISE EXCEPTION 'invalid reversal' USING ERRCODE='22023'; END IF;
 PERFORM set_config('jahannet.reverse_entry',orig.id::text,true);
 PERFORM public.admin_adjust_wallet_balance_v2(orig.customer,-orig.delta,false,orig.id::text,p_reason,p_key::text,orig.currency);
 SELECT id INTO STRICT result FROM jahannet_native.treasury_entry WHERE reverses=orig.id; RETURN result;
END $$;
CREATE TABLE jahannet_native.documented_cost(
 id uuid PRIMARY KEY,currency text NOT NULL REFERENCES jahannet_native.treasury_currency,product text REFERENCES public.products,order_id uuid REFERENCES public.orders,
 amount_minor bigint NOT NULL CHECK(amount_minor>=0),document text NOT NULL,actor uuid NOT NULL REFERENCES public.profiles,
 created_at timestamptz NOT NULL DEFAULT clock_timestamp(),CHECK((product IS NULL)<>(order_id IS NULL)));
CREATE INDEX cost_product_lookup ON jahannet_native.documented_cost(product,currency,created_at DESC);
CREATE INDEX expense_order_lookup ON jahannet_native.documented_cost(order_id,created_at DESC);
CREATE TRIGGER cost_immutable BEFORE UPDATE OR DELETE OR TRUNCATE ON jahannet_native.documented_cost FOR EACH STATEMENT EXECUTE FUNCTION jahannet_native.treasury_immutable();
CREATE FUNCTION public.jahan_cost(p_product text,p_order uuid,p_currency text,p_amount bigint,p_document text,p_key uuid,p_previous uuid)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE prior jahannet_native.documented_cost; existing jahannet_native.documented_cost;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager access required' USING ERRCODE='42501'; END IF;
 IF (p_product IS NULL)=(p_order IS NULL) OR p_currency NOT IN ('AFN','USD','TOMAN') THEN RAISE EXCEPTION 'invalid target' USING ERRCODE='22023'; END IF;
 IF p_amount IS NOT NULL THEN
 IF p_amount<0 OR p_document IS NULL OR length(btrim(p_document)) NOT BETWEEN 2 AND 200 OR p_key IS NULL THEN RAISE EXCEPTION 'invalid document' USING ERRCODE='22023'; END IF;
 IF p_order IS NULL THEN PERFORM 1 FROM public.products WHERE id=p_product FOR UPDATE; ELSE PERFORM 1 FROM public.orders WHERE id=p_order AND currency=p_currency FOR UPDATE; END IF;
 IF NOT FOUND THEN RAISE EXCEPTION 'missing target' USING ERRCODE='22023';END IF;
 END IF;
 SELECT * INTO prior FROM jahannet_native.documented_cost WHERE product IS NOT DISTINCT FROM p_product AND order_id IS NOT DISTINCT FROM p_order AND currency=p_currency ORDER BY created_at DESC,id DESC LIMIT 1;
 IF p_amount IS NULL THEN RETURN to_jsonb(prior);END IF;
 SELECT * INTO existing FROM jahannet_native.documented_cost WHERE id=p_key;
 IF FOUND THEN IF ROW(existing.product,existing.order_id,existing.amount_minor,existing.currency,existing.document,existing.actor) IS DISTINCT FROM ROW(p_product,p_order,p_amount,p_currency,p_document,auth.uid()) THEN RAISE EXCEPTION 'request conflict' USING ERRCODE='PT409';END IF; RETURN to_jsonb(existing); END IF;
 IF p_previous IS DISTINCT FROM prior.id THEN RAISE EXCEPTION 'cost changed' USING ERRCODE='PT409';END IF;
 INSERT INTO jahannet_native.documented_cost(id,currency,product,order_id,amount_minor,document,actor) VALUES(p_key,p_currency,p_product,p_order,p_amount,p_document,auth.uid()) RETURNING * INTO existing;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(auth.uid(),'COST_DOCUMENT','documented_cost',p_key::text,p_document);
 RETURN to_jsonb(existing);END $$;
REVOKE ALL ON jahannet_native.documented_cost FROM PUBLIC,jahannet_api,authenticated,anon,service_role;
REVOKE ALL ON FUNCTION public.jahan_cost(text,uuid,text,bigint,text,uuid,uuid) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_cost(text,uuid,text,bigint,text,uuid,uuid) TO authenticated;
CREATE FUNCTION public.jahan_treasury_report(p_currency text,p_from timestamptz,p_to timestamptz,p_customer uuid,p_manager uuid,p_kind text,p_amount bigint,p_offset integer)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE result jsonb;
BEGIN IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501'; END IF;
IF p_currency NOT IN ('AFN','USD','TOMAN') OR p_offset<0 THEN RAISE EXCEPTION 'invalid filter' USING ERRCODE='22023'; END IF;
WITH allrows AS (SELECT * FROM jahannet_native.treasury_entry WHERE currency=p_currency),filtered AS
(SELECT * FROM allrows WHERE (p_from IS NULL OR created_at>=p_from) AND (p_to IS NULL OR created_at<p_to) AND (p_customer IS NULL OR customer=p_customer) AND (p_manager IS NULL OR actor=p_manager) AND (p_kind IS NULL OR kind=p_kind) AND (p_amount IS NULL OR abs(delta)=p_amount)),
sold AS (SELECT o.id,o.price_minor,fc.cost_minor,ex.amount_minor expense FROM public.orders o LEFT JOIN public.order_fulfillment_costs fc ON fc.order_id=o.id
 LEFT JOIN LATERAL (SELECT dc.amount_minor FROM jahannet_native.documented_cost dc WHERE dc.order_id=o.id ORDER BY dc.created_at DESC,dc.id DESC LIMIT 1) ex ON true
 LEFT JOIN LATERAL (SELECT max(h.created_at) at_time FROM public.order_status_history h WHERE h.order_id=o.id AND h.to_status='completed') done ON true
 WHERE o.currency=p_currency AND o.status='completed' AND (p_customer IS NULL OR o.user_id=p_customer) AND (p_from IS NULL OR done.at_time>=p_from) AND (p_to IS NULL OR done.at_time<p_to)),
page AS (SELECT * FROM filtered ORDER BY created_at DESC,id LIMIT 50 OFFSET p_offset)
SELECT jsonb_build_object('currency',p_currency,'balance',coalesce((SELECT sum(delta) FROM allrows),0),'sales',(SELECT coalesce(sum(price_minor),0) FROM sold),'profit',(SELECT CASE WHEN count(*)=count(cost_minor) AND count(*)=count(expense) THEN coalesce(sum(price_minor::numeric-cost_minor-expense),0) END FROM sold),'pending_payments',(SELECT count(*) FROM public.deposit_requests WHERE status='pending' AND currency=p_currency),'opened',EXISTS(SELECT 1 FROM allrows WHERE kind='opening'),'wallet_total',(SELECT coalesce(sum(w.balance_minor),0) FROM public.wallets w JOIN public.profiles p ON p.id=w.user_id WHERE w.currency=p_currency AND p.role='customer'),'totals',(SELECT coalesce(jsonb_object_agg(kind,n),'{}') FROM (SELECT kind,sum(delta) n FROM filtered GROUP BY kind) t),'entries',(SELECT coalesce(jsonb_agg(to_jsonb(page) ORDER BY created_at DESC,id),'[]') FROM page)) INTO result;
RETURN result; END $$;
REVOKE ALL ON jahannet_native.treasury_currency,jahannet_native.treasury_entry FROM PUBLIC,jahannet_api,authenticated,anon,service_role;
REVOKE ALL ON FUNCTION jahannet_native.post_treasury(text,text,bigint,uuid,uuid,uuid,text,text,text),jahannet_native.match_wallet_leg(),jahannet_native.treasury_immutable() FROM PUBLIC,authenticated,anon,service_role,jahannet_api;
REVOKE ALL ON FUNCTION public.jahan_treasury_fund(text,text,bigint,text,text,uuid),public.jahan_treasury_reverse(uuid,text,uuid),public.jahan_treasury_report(text,timestamptz,timestamptz,uuid,uuid,text,bigint,integer) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_treasury_fund(text,text,bigint,text,text,uuid),public.jahan_treasury_reverse(uuid,text,uuid),public.jahan_treasury_report(text,timestamptz,timestamptz,uuid,uuid,text,bigint,integer) TO authenticated;
COMMIT;
