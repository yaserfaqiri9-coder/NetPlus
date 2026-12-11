\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='10s';
CREATE TEMP TABLE rec_test AS SELECT id aid,gen_random_uuid() sid FROM public.profiles WHERE role='admin' AND is_active LIMIT 1;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after) SELECT sid,aid,now(),now(),'aal1',now()+interval '1 minute' FROM rec_test;
INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr,manager_access)
 SELECT sid,aid,gen_random_uuid()::text,gen_random_uuid()::text,now()+interval '1 minute',now()+interval '1 minute','aal1','[{"method":"password"}]',true FROM rec_test;
GRANT SELECT ON rec_test TO jahannet_api;
SET LOCAL ROLE jahannet_api;
DO $$ DECLARE c record; a record; req record; uid uuid; token text; proof text; ph text; idx int:=0; BEGIN
 SELECT * INTO STRICT a FROM rec_test;
 FOR c IN SELECT u.id FROM auth.users u JOIN public.profiles p ON p.id=u.id WHERE p.role='customer' AND p.is_active AND u.phone_confirmed_at IS NULL LOOP
 idx:=idx+1; ph:='+9370000000'||idx;token:=replace(gen_random_uuid()::text,'-','')||replace(gen_random_uuid()::text,'-','');proof:=replace(gen_random_uuid()::text,'-','')||replace(gen_random_uuid()::text,'-','');
 UPDATE auth.users SET phone=ph,phone_confirmed_at=now(),updated_at=now() WHERE id=c.id;
 PERFORM public.issue_verified_account_invitation(a.aid,a.sid,ph,NULL,NULL,encode(sha256(convert_to(token,'UTF8')),'hex'),'password_recovery',true);
 SELECT * INTO STRICT req FROM public.consume_account_assistance_token(encode(sha256(convert_to(token,'UTF8')),'hex'),encode(sha256(convert_to(proof,'UTF8')),'hex'),true);
 IF req.target_user_id<>c.id THEN RAISE EXCEPTION 'identity mismatch'; END IF;
 PERFORM public.begin_assisted_recovery(req.id,c.id);
 UPDATE auth.users SET encrypted_password='rollback-test-only',updated_at=now() WHERE id=c.id;
 DELETE FROM auth.sessions WHERE user_id=c.id;
 PERFORM public.finish_assisted_recovery(req.id,c.id);
 END LOOP;
 RAISE NOTICE 'recovery contracts verified: %',idx;
END $$;
ROLLBACK;
