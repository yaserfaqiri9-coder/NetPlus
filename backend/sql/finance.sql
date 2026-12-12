-- Native only, after treasury, order-execution, api-grants and identity.
BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'wrong database'; END IF; END $$;

CREATE UNIQUE INDEX IF NOT EXISTS native_funding_document_normalized
 ON jahannet_native.treasury_entry(currency,arianagame_private.netplus_payment_key(reference))
 WHERE kind IN ('opening','funding');

-- The old core treated any existing key as success, even for a different wallet.
-- Scope new keys, recognize legacy entries and bind a retry to the original intent.
CREATE OR REPLACE FUNCTION public.admin_adjust_wallet_balance_v2(
 p_target_user_id uuid,p_amount_minor bigint,p_is_credit boolean,p_payment_reference text,p_notes text,
 p_idempotency_key text,p_expected_currency text
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE
 prior public.ledger_transactions;
 doc text:=btrim(p_payment_reference);
 note text:=btrim(p_notes);
 op text:='adjust:'||p_idempotency_key;
 rev uuid:=nullif(current_setting('jahannet.reverse_entry',true),'')::uuid;
BEGIN
 IF NOT public.is_admin() THEN RAISE insufficient_privilege; END IF;
 IF coalesce(length(doc),0) NOT BETWEEN 1 AND 200 OR coalesce(length(note),0) NOT BETWEEN 1 AND 500
 OR coalesce(p_amount_minor,0)<=0 OR p_is_credit IS NULL OR coalesce(length(btrim(p_idempotency_key)),0) NOT BETWEEN 4 AND 128
 OR p_expected_currency IS NULL OR p_expected_currency NOT IN ('AFN','USD','TOMAN')
 THEN RAISE EXCEPTION 'invalid document' USING ERRCODE='22023'; END IF;
 PERFORM 1 FROM public.wallets w JOIN public.profiles p ON p.id=w.user_id
  WHERE w.user_id=p_target_user_id AND w.currency=p_expected_currency AND p.role='customer'
    AND NOT p.currency_selection_pending FOR UPDATE OF w;
 IF NOT FOUND THEN RAISE EXCEPTION 'WALLET_CURRENCY_CHANGED' USING ERRCODE='PT409'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(op,0));
 SELECT * INTO prior FROM public.ledger_transactions
  WHERE idempotency_key IN (op,p_idempotency_key) ORDER BY (idempotency_key=op) DESC LIMIT 1;
 IF FOUND THEN
  IF ROW(prior.user_id,prior.amount_minor,prior.direction,prior.reference_id,prior.description,prior.currency,prior.created_by::text)
   IS DISTINCT FROM ROW(p_target_user_id,p_amount_minor,CASE WHEN p_is_credit THEN 'credit' ELSE 'debit' END,
    doc,note,p_expected_currency,auth.uid()::text)
   OR prior.type NOT IN ('admin_adjustment','manual_deposit')
   OR NOT EXISTS(SELECT FROM jahannet_native.treasury_entry WHERE wallet_entry=prior.id AND reverses IS NOT DISTINCT FROM rev)
  THEN RAISE EXCEPTION 'request conflict' USING ERRCODE='PT409'; END IF;
  RETURN;
 END IF;
 IF NOT p_is_credit AND rev IS NULL AND EXISTS(
  SELECT FROM public.ledger_transactions WHERE user_id=p_target_user_id AND type='admin_adjustment'
   AND arianagame_private.netplus_payment_key(reference_id)=arianagame_private.netplus_payment_key(doc))
 THEN RAISE EXCEPTION 'duplicate document' USING ERRCODE='PT409'; END IF;
 PERFORM arianagame_private.admin_adjust_wallet_balance(p_target_user_id,p_amount_minor,p_is_credit,doc,note,op);
END $$;

CREATE OR REPLACE FUNCTION jahannet_native.match_wallet_leg() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE rev uuid; debit boolean:=NEW.direction='debit';
BEGIN
 IF NEW.type IN ('manual_deposit','admin_adjustment') THEN
  IF debit THEN
   rev:=nullif(current_setting('jahannet.reverse_entry',true),'')::uuid;
   IF rev IS NULL AND (NEW.type<>'admin_adjustment' OR NEW.idempotency_key NOT LIKE 'adjust:%')
    THEN RAISE EXCEPTION 'invalid document' USING ERRCODE='22023'; END IF;
  END IF;
  PERFORM jahannet_native.post_treasury(NEW.currency,CASE WHEN debit THEN 'return' ELSE 'allocation' END,
    CASE WHEN debit THEN NEW.amount_minor ELSE -NEW.amount_minor END,NEW.user_id,NEW.id,rev,
    'wallet:'||NEW.id,NEW.reference_id,NEW.description);
 END IF;
 RETURN NEW;
END $$;


-- Validate documents before posting, leaving ledger rules and authorization unchanged.
CREATE OR REPLACE FUNCTION public.jahan_treasury_fund(p_currency text,p_kind text,p_amount bigint,p_document text,p_reason text,p_key uuid)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NOT public.is_admin() THEN RAISE insufficient_privilege; END IF;
 IF p_currency IS NULL OR p_currency NOT IN ('AFN','USD','TOMAN')
 OR p_kind IS NULL OR p_kind NOT IN ('opening','funding')
 OR p_amount IS NULL OR p_amount<0 OR (p_amount=0 AND p_kind<>'opening')
 OR p_key IS NULL OR coalesce(length(btrim(p_document)),0) NOT BETWEEN 1 AND 200
 OR coalesce(length(btrim(p_reason)),0) NOT BETWEEN 1 AND 500
 THEN RAISE EXCEPTION 'invalid funding' USING ERRCODE='22023'; END IF;
 RETURN jahannet_native.post_treasury(p_currency,p_kind,p_amount,NULL,NULL,NULL,'fund:'||p_key,btrim(p_document),btrim(p_reason));
END $$;

CREATE OR REPLACE FUNCTION public.jahan_treasury_report(p_currency text,p_from timestamptz,p_to timestamptz,p_customer uuid,p_manager uuid,p_kind text,p_amount bigint,p_offset integer)
RETURNS jsonb LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path='' AS $$
DECLARE result jsonb;
BEGIN IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager required' USING ERRCODE='42501'; END IF;
IF p_currency IS NULL OR p_currency NOT IN ('AFN','USD','TOMAN') OR p_offset IS NULL OR p_offset<0
 OR (p_from IS NOT NULL AND p_to IS NOT NULL AND p_to<=p_from) OR p_amount<0
 OR (p_kind IS NOT NULL AND p_kind NOT IN ('opening','funding','allocation','return','correction'))
 THEN RAISE EXCEPTION 'invalid filter' USING ERRCODE='22023'; END IF;
WITH allrows AS (SELECT e.*,p.full_name actor_name FROM jahannet_native.treasury_entry e JOIN public.profiles p ON p.id=e.actor WHERE e.currency=p_currency),filtered AS
(SELECT * FROM allrows WHERE (p_from IS NULL OR created_at>=p_from) AND (p_to IS NULL OR created_at<p_to) AND (p_customer IS NULL OR customer=p_customer) AND (p_manager IS NULL OR actor=p_manager) AND (p_kind IS NULL OR kind=p_kind) AND (p_amount IS NULL OR abs(delta)=p_amount)),
sold AS (SELECT o.id,o.price_minor,fc.cost_minor,ex.amount_minor expense FROM public.orders o LEFT JOIN public.order_fulfillment_costs fc ON fc.order_id=o.id
 LEFT JOIN LATERAL (SELECT dc.amount_minor FROM jahannet_native.documented_cost dc WHERE dc.order_id=o.id ORDER BY dc.created_at DESC,dc.id DESC LIMIT 1) ex ON true
 LEFT JOIN LATERAL (SELECT max(h.created_at) at_time FROM public.order_status_history h WHERE h.order_id=o.id AND h.to_status='completed') done ON true
 WHERE o.currency=p_currency AND o.status='completed' AND (p_customer IS NULL OR o.user_id=p_customer) AND (p_from IS NULL OR done.at_time>=p_from) AND (p_to IS NULL OR done.at_time<p_to)),
page AS (SELECT * FROM filtered ORDER BY created_at DESC,id LIMIT 50 OFFSET p_offset)
SELECT jsonb_build_object('currency',p_currency,'balance',coalesce((SELECT sum(delta) FROM allrows),0),'cash_net',(SELECT coalesce(sum(delta),0) FROM allrows WHERE kind IN ('opening','funding','correction')),
 'allocated_net',(SELECT coalesce(-sum(delta),0) FROM allrows WHERE kind IN ('allocation','return')),
 'expenses',(SELECT CASE WHEN count(*)=count(expense) THEN coalesce(sum(expense),0) END FROM sold),
 'sales',(SELECT coalesce(sum(price_minor),0) FROM sold),'profit',(SELECT CASE WHEN count(*)=count(cost_minor) AND count(*)=count(expense) THEN coalesce(sum(price_minor::numeric-cost_minor-expense),0) END FROM sold),'pending_payments',(SELECT count(*) FROM public.deposit_requests WHERE status='pending' AND currency=p_currency),'opened',EXISTS(SELECT 1 FROM allrows WHERE kind='opening'),'wallet_total',(SELECT coalesce(sum(w.balance_minor),0) FROM public.wallets w JOIN public.profiles p ON p.id=w.user_id WHERE w.currency=p_currency AND p.role='customer'),'totals',(SELECT coalesce(jsonb_object_agg(kind,n),'{}') FROM (SELECT kind,sum(delta) n FROM filtered GROUP BY kind) t),'entries',(SELECT coalesce(jsonb_agg(to_jsonb(page) ORDER BY created_at DESC,id),'[]') FROM page)) INTO result;
RETURN result; END $$;
COMMIT;
