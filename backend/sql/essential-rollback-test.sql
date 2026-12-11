\set ON_ERROR_STOP on
BEGIN;
SET LOCAL statement_timeout='15s';
SET LOCAL lock_timeout='3s';
SET LOCAL TIME ZONE 'UTC';
-- This is the final target only. Everything in this test, including ledger/audit, rolls back.
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'Wrong test database'; END IF; END $$;
CREATE TEMP TABLE validation_actors AS
SELECT (SELECT id FROM public.profiles WHERE role='admin' AND is_active LIMIT 1) admin_id,
 (SELECT user_id FROM public.orders ORDER BY created_at LIMIT 1) customer_id,
 gen_random_uuid() admin_session,gen_random_uuid() customer_session,
 'native-validation-'||gen_random_uuid()::text operation;
DO $$ BEGIN IF EXISTS(SELECT 1 FROM validation_actors WHERE admin_id IS NULL OR customer_id IS NULL) THEN RAISE EXCEPTION 'No existing reviewed actors'; END IF; END $$;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after)
 SELECT admin_session,admin_id,now(),now(),'aal1'::auth.aal_level,now()+interval '1 minute' FROM validation_actors
 UNION ALL SELECT customer_session,customer_id,now(),now(),'aal1'::auth.aal_level,now()+interval '1 minute' FROM validation_actors;
INSERT INTO public.products
 SELECT (jsonb_populate_record(NULL::public.products,to_jsonb(p)||jsonb_build_object(
   'id','native-validation-preview','title','rollback-only','is_active',false,'catalog_visible',true,
   'price_afn',987654321,'price_usd_minor',987654321,'price_toman',987654321))).*
 FROM public.products p ORDER BY id LIMIT 1;
GRANT SELECT ON validation_actors TO authenticated;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims',json_build_object('sub',customer_id,'session_id',customer_session,'aal','aal1','amr',json_build_array(json_build_object('method','oauth')))::text,true) IS NOT NULL FROM validation_actors;
DO $$ BEGIN
 IF (SELECT count(*) FROM public.wallets WHERE user_id<>(auth.uid()))<>0 THEN RAISE EXCEPTION 'Cross customer wallet exposure'; END IF;
 IF public.is_admin() THEN RAISE EXCEPTION 'Customer promoted'; END IF;
 IF EXISTS(SELECT 1 FROM public.products WHERE id='native-validation-preview') THEN RAISE EXCEPTION 'Draft product exposes raw prices'; END IF;
 IF NOT EXISTS(SELECT 1 FROM public.catalog_products WHERE id='native-validation-preview' AND price_afn=0 AND price_usd_minor=0 AND price_toman=0) THEN
   RAISE EXCEPTION 'Visible draft catalog masking failed'; END IF;
 BEGIN UPDATE public.wallets SET balance_minor=balance_minor+1; RAISE EXCEPTION 'Direct wallet write allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
SELECT set_config('request.jwt.claims',json_build_object('sub',admin_id,'session_id',admin_session,'aal','aal1','amr',json_build_array(json_build_object('method','password')))::text,true) IS NOT NULL FROM validation_actors;
DO $$ BEGIN IF public.is_admin() THEN RAISE EXCEPTION 'Unbound manager promoted'; END IF; END $$;
SELECT set_config('request.jwt.claims',json_build_object('sub',admin_id,'session_id',admin_session,'aal','aal2','amr','[{"method":"password"},{"method":"totp"}]'::json)::text,true) IS NOT NULL FROM validation_actors;
DO $$ BEGIN IF public.is_admin() THEN RAISE EXCEPTION 'Forged claims promoted'; END IF; END $$;
RESET ROLE;
INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr,manager_access)
 SELECT admin_session,admin_id,gen_random_uuid()::text,gen_random_uuid()::text,now()+interval '1 minute',now()+interval '1 minute','aal1','[{"method":"password"}]',true FROM validation_actors;
SELECT set_config('test.expected_users',(SELECT count(*) FROM auth.users)::text,true);
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims',json_build_object('sub',admin_id,'session_id',admin_session,'aal','aal1','amr','[{"method":"password"}]'::json)::text,true) IS NOT NULL FROM validation_actors;
DO $$
DECLARE a record;before_balance bigint;after_balance bigint;unit text;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'Verified manager denied'; END IF;
 SELECT * INTO a FROM validation_actors;
 SELECT balance_minor,currency INTO before_balance,unit FROM public.wallets WHERE user_id=a.customer_id;
 PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,5,true,'rollback-only','rollback-only',a.operation,unit);
 PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,5,true,'rollback-only','rollback-only',a.operation,unit);
 SELECT balance_minor INTO after_balance FROM public.wallets WHERE user_id=a.customer_id;
 IF after_balance<>before_balance+5 THEN RAISE EXCEPTION 'Financial balance retry delta=%',after_balance-before_balance; END IF;
 IF (SELECT count(*) FROM public.ledger_transactions WHERE idempotency_key='adjust:'||a.operation)<>1 THEN
   RAISE EXCEPTION 'Financial retry ledger count mismatch'; END IF;
END $$;
SELECT set_config('request.jwt.claims',json_build_object('sub',customer_id,'session_id',customer_session,'aal','aal1','amr','[{"method":"oauth"}]'::json)::text,true) IS NOT NULL FROM validation_actors;
DO $$
DECLARE o public.orders;replay public.orders;custom bigint;balance_before bigint;after_balance bigint;
BEGIN
 SELECT * INTO o FROM public.orders WHERE user_id=auth.uid() ORDER BY created_at LIMIT 1;
 SELECT balance_minor INTO balance_before FROM public.wallets WHERE user_id=auth.uid();
 -- Replay the existing accepted quote: this must never debit a second time.
 RESET ROLE;
 SELECT q.custom_amount_minor INTO custom FROM arianagame_private.order_quote_bindings q WHERE q.order_id=o.id;
 SET LOCAL ROLE authenticated;
 replay:=public.place_order_quoted_v2(o.product_id,o.recipient_id,o.notes,o.idempotency_key,o.currency,o.price_minor,custom);
 SELECT balance_minor INTO after_balance FROM public.wallets WHERE user_id=auth.uid();
 IF replay.id<>o.id OR after_balance<>balance_before THEN RAISE EXCEPTION 'Order replay changed money'; END IF;
 BEGIN
  PERFORM public.place_order_quoted_v2(o.product_id,o.recipient_id,o.notes,o.idempotency_key,o.currency,o.price_minor+1,custom);
  RAISE EXCEPTION 'Changed quote accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
END $$;
RESET ROLE;
SET LOCAL ROLE jahannet_api;
DO $$ BEGIN
 IF (SELECT count(*) FROM auth.users)<>current_setting('test.expected_users')::int OR (SELECT count(*) FROM public.profiles)<>current_setting('test.expected_users')::int THEN RAISE EXCEPTION 'Native auth gateway cannot read migrated identities'; END IF;
END $$;
RESET ROLE;
ROLLBACK;
SELECT 'essential_security_session_wallet_order_rollback_pass';
