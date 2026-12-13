\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN IF current_database()<>'jahan_hawala_schema_20261213' THEN RAISE EXCEPTION 'synthetic lab only'; END IF; END $$;
-- Every identity below is synthetic. No real records have been restored to this lab.
INSERT INTO auth.users(id,email,email_confirmed_at,raw_app_meta_data,raw_user_meta_data)
SELECT ('10000000-0000-4000-8000-00000000000'||n)::uuid,'hawala-test-'||n||'@test.invalid',now(),
 '{"provider":"email"}'::jsonb,'{"full_name":"Synthetic Hawala Test"}'::jsonb FROM generate_series(1,3) n;
SET LOCAL ROLE jahannet_owner;
UPDATE public.profiles SET role='admin' WHERE id='10000000-0000-4000-8000-000000000003';
RESET ROLE;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after)
SELECT ('20000000-0000-4000-8000-00000000000'||n)::uuid,('10000000-0000-4000-8000-00000000000'||n)::uuid,
 now(),now(),'aal1'::auth.aal_level,now()+interval '10 minutes' FROM generate_series(1,3) n;
CREATE TEMP TABLE results(id uuid,receipt uuid);
GRANT ALL ON results TO authenticated;
SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000003","session_id":"20000000-0000-4000-8000-000000000003","aal":"aal1","amr":[{"method":"password"}]}',true) IS NOT NULL;
DO $$ BEGIN
 BEGIN PERFORM public.jahan_hawala_save_settings(0,true,'',''); RAISE EXCEPTION 'MFA bypass';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000003","session_id":"20000000-0000-4000-8000-000000000003","aal":"aal2","amr":[{"method":"password"},{"method":"totp"}]}',true) IS NOT NULL;
DO $$ BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'synthetic manager denied'; END IF;
 PERFORM public.jahan_hawala_save_settings(0,true,'+93700000001','+93700000002');
END $$;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000001","session_id":"20000000-0000-4000-8000-000000000001","aal":"aal1","amr":[{"method":"password"}]}',true) IS NOT NULL;
DO $$
DECLARE receipt uuid:=gen_random_uuid(); k uuid:=gen_random_uuid(); p jsonb; r jsonb; replay jsonb;
BEGIN
 PERFORM public.jahan_hawala_register_receipt(receipt,'application/pdf',32);
 p:=jsonb_build_object('sender_name','Synthetic Sender','sender_phone','+93700000001','recipient_name','Synthetic Receiver',
 'recipient_phone','+93700000002','destination_country','Test Country','destination_city','Test City','amount','123.45',
 'currency','USD','description','synthetic only','receipt_id',receipt);
 r:=public.jahan_hawala_submit(k,p);
 replay:=public.jahan_hawala_submit(k,p);
 IF r->>'id'<>replay->>'id' OR r->>'status'<>'pending' THEN RAISE EXCEPTION 'idempotency failed'; END IF;
 BEGIN PERFORM public.jahan_hawala_submit(k,p||'{"amount":"124.00"}'); RAISE EXCEPTION 'changed retry accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 BEGIN PERFORM public.jahan_hawala_remove_receipt(receipt); RAISE EXCEPTION 'submitted receipt removed';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 BEGIN UPDATE public.hawala_requests SET status='completed'; RAISE EXCEPTION 'direct status write';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
 INSERT INTO results VALUES((r->>'id')::uuid,receipt);
END $$;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000002","session_id":"20000000-0000-4000-8000-000000000002","aal":"aal1","amr":[{"method":"password"}]}',true) IS NOT NULL;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM public.hawala_requests) OR EXISTS(SELECT 1 FROM public.hawala_history) OR EXISTS(SELECT 1 FROM public.hawala_receipts) THEN
 RAISE EXCEPTION 'cross customer exposure'; END IF;
 BEGIN PERFORM public.jahan_hawala_access_receipt((SELECT receipt FROM results)); RAISE EXCEPTION 'cross customer download';
 EXCEPTION WHEN SQLSTATE 'PT404' THEN NULL; END;
 BEGIN PERFORM public.jahan_hawala_review((SELECT id FROM results),0,'approved','',''); RAISE EXCEPTION 'customer review';
 EXCEPTION WHEN insufficient_privilege THEN NULL; END;
END $$;
SELECT set_config('request.jwt.claims','{"sub":"10000000-0000-4000-8000-000000000003","session_id":"20000000-0000-4000-8000-000000000003","aal":"aal2","amr":[{"method":"password"},{"method":"totp"}]}',true) IS NOT NULL;
DO $$
DECLARE id uuid:=(SELECT id FROM results); r jsonb;
BEGIN
 BEGIN PERFORM public.jahan_hawala_review(id,0,'completed','',''); RAISE EXCEPTION 'skipped approval';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 PERFORM public.jahan_hawala_access_receipt((SELECT receipt FROM results));
 PERFORM public.jahan_hawala_review(id,0,'approved','verified manually','');
 PERFORM public.jahan_hawala_review(id,0,'approved','verified manually','');
 BEGIN PERFORM public.jahan_hawala_review(id,0,'rejected','','reason'); RAISE EXCEPTION 'stale revision accepted';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 PERFORM public.jahan_hawala_review(id,1,'processing','in progress','');
 r:=public.jahan_hawala_review(id,2,'completed','done','');
 IF r->>'status'<>'completed' OR (r->>'revision')::int<>3 THEN RAISE EXCEPTION 'completion failed'; END IF;
 BEGIN PERFORM public.jahan_hawala_review(id,3,'approved','',''); RAISE EXCEPTION 'terminal status changed';
 EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
 IF (SELECT count(*) FROM public.hawala_history WHERE request_id=id)<>4 THEN RAISE EXCEPTION 'history replay duplicated'; END IF;
 IF (SELECT count(*) FROM public.notifications WHERE type='hawala_status')<>3 THEN RAISE EXCEPTION 'notifications duplicated or missing'; END IF;
END $$;
RESET ROLE;
DO $$ BEGIN
 IF EXISTS(SELECT 1 FROM public.wallets WHERE balance_minor<>0) OR EXISTS(SELECT 1 FROM public.ledger_transactions) THEN RAISE EXCEPTION 'hawala moved money'; END IF;
 IF (SELECT count(*) FROM public.audit_logs WHERE action LIKE 'HAWALA_%')<7 THEN RAISE EXCEPTION 'missing audit records'; END IF;
END $$;
ROLLBACK;
SELECT 'hawala_real_postgresql_synthetic_rollback_pass';
