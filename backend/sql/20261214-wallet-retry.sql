-- Preserve every ledger entry. Exact retries are no-ops; changed retries are conflicts.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed' THEN
  RAISE EXCEPTION 'reviewed financial migration target required';
 END IF;
END $$;
CREATE OR REPLACE FUNCTION arianagame_private.admin_adjust_wallet_balance(
 p_target_user_id uuid,p_amount_minor bigint,p_is_credit boolean,
 p_payment_reference text,p_notes text,p_idempotency_key text
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='pg_catalog','pg_temp' AS $$
DECLARE
 v_admin_id uuid:=auth.uid(); v_wallet public.wallets; v_prior public.ledger_transactions;
 v_new_balance bigint;
 v_reference text:=coalesce(nullif(btrim(p_payment_reference),''),'ADMIN');
 v_description text:=coalesce(nullif(btrim(p_notes),''),'تعدیل دستی توسط مدیر');
BEGIN
 IF public.is_admin() IS DISTINCT FROM true THEN
  RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501';
 END IF;
 IF p_is_credit IS NULL OR p_amount_minor IS NULL OR p_amount_minor<=0
  OR coalesce(length(btrim(p_idempotency_key)),0) NOT BETWEEN 1 AND 128 THEN
  RAISE EXCEPTION 'invalid wallet operation' USING ERRCODE='22023';
 END IF;
 -- Across wallets, the same request key must not race into two different payloads.
 PERFORM pg_advisory_xact_lock(hashtextextended('adjust:'||p_idempotency_key,27162));
 SELECT * INTO v_wallet FROM public.wallets WHERE user_id=p_target_user_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'wallet not found' USING ERRCODE='PT404'; END IF;
 SELECT * INTO v_prior FROM public.ledger_transactions WHERE idempotency_key='adjust:'||p_idempotency_key;
 IF FOUND THEN
  IF ROW(v_prior.user_id,v_prior.wallet_id,v_prior.amount_minor,v_prior.direction,v_prior.currency,
         v_prior.reference_id,v_prior.description,v_prior.created_by)
   IS DISTINCT FROM ROW(p_target_user_id,v_wallet.id,p_amount_minor,
         CASE WHEN p_is_credit THEN 'credit' ELSE 'debit' END,v_wallet.currency,
         v_reference,v_description,v_admin_id::text) THEN
   RAISE EXCEPTION 'wallet retry mismatch' USING ERRCODE='PT409';
  END IF;
  RETURN;
 END IF;
 IF p_is_credit AND (v_reference='ADMIN' OR lower(v_reference)='admin') THEN
  RAISE EXCEPTION 'actual payment reference required' USING ERRCODE='22023';
 END IF;
 IF NOT p_is_credit AND v_wallet.balance_minor<p_amount_minor THEN
  RAISE EXCEPTION 'insufficient wallet balance' USING ERRCODE='PT409';
 END IF;
 v_new_balance:=CASE WHEN p_is_credit THEN v_wallet.balance_minor+p_amount_minor
                    ELSE v_wallet.balance_minor-p_amount_minor END;
 UPDATE public.wallets SET balance_minor=v_new_balance,updated_at=now() WHERE id=v_wallet.id;
 INSERT INTO public.ledger_transactions(user_id,wallet_id,type,direction,currency,amount_minor,
  balance_before_minor,balance_after_minor,reference_id,description,created_by,idempotency_key)
 VALUES(p_target_user_id,v_wallet.id,CASE WHEN p_is_credit THEN 'manual_deposit' ELSE 'admin_adjustment' END,
  CASE WHEN p_is_credit THEN 'credit' ELSE 'debit' END,v_wallet.currency,p_amount_minor,
  v_wallet.balance_minor,v_new_balance,v_reference,v_description,v_admin_id::text,'adjust:'||p_idempotency_key);
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(v_admin_id,CASE WHEN p_is_credit THEN 'MANUAL_CREDIT' ELSE 'MANUAL_DEBIT' END,'wallet',
  v_wallet.id::text,'amount='||p_amount_minor||' '||v_wallet.currency||' ref='||coalesce(p_payment_reference,''));
 INSERT INTO public.notifications(user_id,title,body,type)
 VALUES(p_target_user_id,CASE WHEN p_is_credit THEN 'حساب شما شارژ شد' ELSE 'تعدیل موجودی حساب' END,
  coalesce(nullif(btrim(p_notes),''),'موجودی کیف پول شما توسط مدیریت به‌روزرسانی شد.'),'wallet');
END $$;
COMMIT;
-- Roll back code only with the pre-migration pg_get_functiondef backup; never reverse ledger rows.
