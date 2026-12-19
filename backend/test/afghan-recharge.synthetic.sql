-- Only run in a newly initialized disposable synthetic cluster.
BEGIN;
DO $$ BEGIN IF current_setting('jahannet.synthetic_fx',true) IS DISTINCT FROM 'isolated' THEN RAISE EXCEPTION 'synthetic only'; END IF; END $$;
INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data)
SELECT ('10000000-0000-4000-8000-00000000000'||n)::uuid,'hawala-test-'||n||'@test.invalid',now(),
 '{"provider":"email"}'::jsonb,'{"full_name":"Synthetic Hawala Test"}'::jsonb FROM generate_series(1,3) n;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after)
SELECT ('20000000-0000-4000-8000-00000000000'||n)::uuid,('10000000-0000-4000-8000-00000000000'||n)::uuid,
 now(),now(),'aal1',now()+interval '10 minutes' FROM generate_series(1,3) n;
SET LOCAL ROLE jahannet_owner;
UPDATE public.profiles SET currency='USD',currency_selection_pending=false WHERE id='10000000-0000-4000-8000-000000000001';
UPDATE public.wallets SET currency='USD',balance_minor=5000 WHERE user_id='10000000-0000-4000-8000-000000000001';
INSERT INTO public.categories(id,slug,title,type) VALUES('fx-fixture','fx-fixture','Synthetic','recharge');
INSERT INTO public.games(id,category_id,name,subtitle,service_type) VALUES('fx-mobile','fx-fixture','Synthetic','Lab','mobile_recharge');
INSERT INTO public.telecom_providers(id,code,name,persian_name) VALUES('fx-awcc','AWCC','AWCC','AWCC');
INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible)
 VALUES('fx-mobile-p','fx-awcc','fx-mobile','Synthetic','100 AFN',100,125,0,true);
RESET ROLE;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000001","session_id":"20000000-0000-4000-8000-000000000001","aal":"aal1","amr":[{"method":"password"}]}',true) IS NOT NULL;
DO $$ DECLARE a public.orders; b public.orders;
BEGIN
 BEGIN
  PERFORM public.place_afghan_recharge_v3('fx-mobile-p','+93700000000','','afn3:wrong-price','USD',62,50);
  RAISE EXCEPTION 'stale quote accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 a:=public.place_afghan_recharge_v3('fx-mobile-p','+93700000000','','afn3:fixture','USD',63,50);
 b:=public.place_afghan_recharge_v3('fx-mobile-p','+93700000000','','afn3:fixture','USD',63,50);
 IF a.id IS DISTINCT FROM b.id OR a.price_minor<>63 OR a.package_label NOT LIKE '%50%' THEN RAISE EXCEPTION 'wrong receipt'; END IF;
 BEGIN
  PERFORM public.place_afghan_recharge_v3('fx-mobile-p','+93700000000','','afn3:fixture','USD',63,51);
  RAISE EXCEPTION 'changed face accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 IF (SELECT balance_minor FROM public.wallets WHERE user_id=auth.uid()) IS DISTINCT FROM 4937::bigint THEN RAISE EXCEPTION 'debit mismatch'; END IF;
END $$;
SELECT 'PASS: FX quote, receipt, stale quote, replay, changed face, single debit';
DO $$ BEGIN
 BEGIN PERFORM public.admin_catalog_sale_rate('AFN','USD',100,125,''); RAISE EXCEPTION 'customer permission';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
RESET ROLE;
SELECT set_config('request.jwt.claims','{}',true);
SET LOCAL ROLE jahannet_owner;
UPDATE public.profiles SET role='admin' WHERE id='10000000-0000-4000-8000-000000000003';
INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible)
 VALUES('fx-one','fx-awcc','fx-mobile','Single','50 AFN',50,0,0,true);
RESET ROLE;
INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr)
 VALUES('20000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000003',gen_random_uuid()::text,gen_random_uuid()::text,
 now()+interval '5 minutes',now()+interval '5 minutes','aal1','[{"method":"password"},{"method":"secondary_password"}]');
INSERT INTO jahannet_native.manager_secondary_credentials(user_id,secret_hash) VALUES('10000000-0000-4000-8000-000000000003',extensions.crypt(gen_random_uuid()::text,extensions.gen_salt('bf',12)));
INSERT INTO jahannet_native.manager_secondary_sessions(session_id,user_id,credential_revision)
 VALUES('20000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000003',1);
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000003","session_id":"20000000-0000-4000-8000-000000000003","aal":"aal1","amr":[{"method":"password"},{"method":"secondary_password"}]}',true) IS NOT NULL;
DO $$ DECLARE preview jsonb;
BEGIN
 preview:=public.admin_catalog_sale_rate('AFN','USD',100,125,'');
 IF jsonb_array_length(preview->'items')<>1 OR (preview->'items'->0->>'to')::bigint<>63 THEN RAISE EXCEPTION 'wrong preview'; END IF;
 BEGIN PERFORM public.admin_catalog_sale_rate('AFN','USD',100,126,preview->>'preview'); RAISE EXCEPTION 'stale rate accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 PERFORM public.admin_catalog_sale_rate('AFN','USD',100,125,preview->>'preview');
 IF (SELECT price_usd_minor FROM public.products WHERE id='fx-one')<>63 THEN RAISE EXCEPTION 'price missing'; END IF;
 preview:=public.admin_catalog_sale_rate('AFN','USD',100,150,'');
 PERFORM public.admin_catalog_sale_rate('AFN','USD',100,150,preview->>'preview');
 IF (SELECT price_usd_minor FROM public.products WHERE id='fx-one')<>75 OR
 (SELECT price_usd_minor FROM public.products WHERE id='fx-mobile-p')<>125 THEN RAISE EXCEPTION 'manual or generated price wrong'; END IF;
 preview:=public.admin_catalog_sale_rate('AFN','TOMAN',100,25000,'');
 PERFORM public.admin_catalog_sale_rate('AFN','TOMAN',100,25000,preview->>'preview');
 IF (SELECT price_toman FROM public.products WHERE id='fx-one')<>12500 THEN RAISE EXCEPTION 'toman price missing'; END IF;
END $$;
DO $$ DECLARE o public.orders; key1 uuid:=gen_random_uuid(); allocation uuid; actual uuid; actor uuid:='10000000-0000-4000-8000-000000000001'; initial_balance bigint;
BEGIN
 SELECT balance_minor INTO initial_balance FROM public.wallets WHERE user_id=actor;
 SELECT * INTO STRICT o FROM public.orders WHERE idempotency_key='afn3:fixture';
 PERFORM public.jahan_order_execution(o.id,'claim','');
 PERFORM public.jahan_open_order_change(o.id,'edit',o.updated_at,65,'+93700000001','test','synthetic',key1);
 PERFORM public.jahan_open_order_change(o.id,'edit',o.updated_at,65,'+93700000001','test','synthetic',key1);
 IF (SELECT balance_minor FROM public.wallets WHERE user_id=actor)<>initial_balance-2 THEN RAISE EXCEPTION 'edit price mismatch'; END IF;
 PERFORM public.admin_update_order_status(o.id,'completed','test-only');
 SELECT * INTO STRICT o FROM public.orders WHERE id=o.id;
 PERFORM public.jahan_completed_order_change(o.id,'cancel',o.updated_at,NULL,NULL,NULL,'synthetic',gen_random_uuid());
 IF (SELECT balance_minor FROM public.wallets WHERE user_id=actor)<>initial_balance+63 THEN RAISE EXCEPTION 'refund mismatch'; END IF;
 PERFORM public.jahan_treasury_fund('USD','opening',50000,'test-only','fixture',gen_random_uuid());
 PERFORM public.admin_adjust_wallet_balance_v2(actor,150,true,'test-credit','fixture',gen_random_uuid()::text,'USD');
END $$;
RESET ROLE;
SELECT set_config('jahannet.fixture_allocation',(SELECT id::text FROM jahannet_native.treasury_entry WHERE kind='allocation' AND reference='test-credit'),true);
SET LOCAL ROLE authenticated;
DO $$ DECLARE k uuid:=gen_random_uuid(); orig uuid:=current_setting('jahannet.fixture_allocation')::uuid; result uuid;
BEGIN
 result:=public.jahan_allocation_replace(orig,200,'revised',k);
 IF public.jahan_allocation_replace(orig,200,'revised',k) IS DISTINCT FROM result THEN RAISE EXCEPTION 'duplicate adjustment'; END IF;
 IF (SELECT balance_minor FROM public.wallets WHERE user_id='10000000-0000-4000-8000-000000000001')<>5200 THEN RAISE EXCEPTION 'wrong replacement'; END IF;
 PERFORM public.jahan_treasury_reverse(result,'reverse',gen_random_uuid());
 IF (SELECT balance_minor FROM public.wallets WHERE user_id='10000000-0000-4000-8000-000000000001')<>5000 THEN RAISE EXCEPTION 'wrong final balance'; END IF;
END $$;
SELECT 'PASS: open order edit, idempotency, completion, cancellation and linked wallet correction';
RESET ROLE;
SET LOCAL ROLE jahannet_owner;
INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,catalog_visible)
 VALUES('fx-new','fx-awcc','fx-mobile','Future','80 AFN',80,0,0,true);
DO $$ BEGIN IF (SELECT price_usd_minor FROM public.products WHERE id='fx-new')<>120 THEN RAISE EXCEPTION 'new price missing'; END IF; END $$;
INSERT INTO public.products(id,provider_id,game_id,title,amount_label,price_afn,price_usd_minor,price_toman,is_active,catalog_visible)
 VALUES('fx-draft','fx-awcc','fx-mobile','Draft','80 AFN',80,0,0,false,false);
DO $$ BEGIN IF (SELECT price_usd_minor FROM public.products WHERE id='fx-draft')<>0 THEN RAISE EXCEPTION 'draft changed'; END IF; END $$;
UPDATE public.products SET is_active=true,catalog_visible=true WHERE id='fx-draft';
DO $$ BEGIN IF (SELECT price_toman FROM public.products WHERE id='fx-draft')<>20000 THEN RAISE EXCEPTION 'draft conversion missing'; END IF; END $$;
UPDATE public.products SET price_usd_minor=115 WHERE id='fx-new';
UPDATE public.products SET price_afn=100 WHERE id='fx-new';
DO $$ BEGIN IF (SELECT price_usd_minor FROM public.products WHERE id='fx-new')<>115 THEN RAISE EXCEPTION 'manual override lost'; END IF; END $$;
RESET ROLE;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000001","session_id":"20000000-0000-4000-8000-000000000001","aal":"aal1","amr":[{"method":"password"}]}',true) IS NOT NULL;
DO $$ DECLARE rate jsonb;
BEGIN
 rate:=public.afghan_recharge_rate('fx-one','USD');
 IF rate IS DISTINCT FROM '{"base":"100","quote":"150"}'::jsonb THEN RAISE EXCEPTION 'missing original rate'; END IF;
END $$;
SELECT 'PASS: manager rate, denied customer, preview, stale rate, conversion, repricing, new product and manual protection';
ROLLBACK;
