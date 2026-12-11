\set ON_ERROR_STOP on
BEGIN;
SET LOCAL statement_timeout='10s';
DO $$ BEGIN IF current_database()<>'jahannet' THEN RAISE EXCEPTION 'wrong target'; END IF; END $$;
CREATE TEMP TABLE flow AS SELECT id aid,gen_random_uuid() sid,gen_random_uuid() cid,replace(gen_random_uuid()::text,'-','')||replace(gen_random_uuid()::text,'-','') proof FROM public.profiles WHERE role='admin' AND is_active LIMIT 1;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after) SELECT sid,aid,now(),now(),'aal1',now()+interval '1 minute' FROM flow;
INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr,manager_access)
 SELECT sid,aid,gen_random_uuid()::text,gen_random_uuid()::text,now()+interval '1 minute',now()+interval '1 minute','aal1','[{"method":"password"}]',true FROM flow;
GRANT SELECT ON flow TO jahannet_api;
SET LOCAL ROLE jahannet_api;
DO $$ DECLARE f record;r record;BEGIN
 SELECT * INTO STRICT f FROM flow;
 PERFORM public.issue_verified_account_invitation(f.aid,f.sid,'+93700000000','Rollback Customer','AFN',encode(sha256(convert_to(f.proof||'token','UTF8')),'hex'),'account_provisioning',false);
 SELECT * INTO STRICT r FROM public.consume_account_assistance_token(encode(sha256(convert_to(f.proof||'token','UTF8')),'hex'),encode(sha256(convert_to(f.proof,'UTF8')),'hex'),false);
 INSERT INTO auth.users(id,instance_id,aud,role,phone,phone_confirmed_at,encrypted_password,raw_app_meta_data,raw_user_meta_data,created_at,updated_at) VALUES(f.cid,'00000000-0000-0000-0000-000000000000','authenticated','authenticated',r.phone_e164,now(),'unusable-test-password','{"provider":"phone","providers":["phone"]}',jsonb_build_object('arianagame_server_proof',f.proof),now(),now());
 IF NOT EXISTS(SELECT 1 FROM public.profiles WHERE id=f.cid AND role='customer' AND is_active) THEN RAISE EXCEPTION 'missing approved profile'; END IF;
END $$;
RESET ROLE;
DO $$ BEGIN IF NOT EXISTS(SELECT 1 FROM public.wallets JOIN flow ON user_id=cid WHERE balance_minor=0) THEN RAISE EXCEPTION 'missing empty wallet'; END IF; END $$;
ROLLBACK;
SELECT 'approval_created_customer_wallet_and_rolled_back';
