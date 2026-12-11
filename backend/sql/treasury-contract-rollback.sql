CREATE TEMP TABLE validation_actors AS
SELECT (SELECT id FROM public.profiles WHERE role='admin' AND is_active LIMIT 1) admin_id,
 coalesce((SELECT user_id FROM public.orders ORDER BY created_at LIMIT 1),(SELECT id FROM public.profiles WHERE role='customer' AND is_active AND NOT currency_selection_pending LIMIT 1)) customer_id,
 gen_random_uuid() admin_session,gen_random_uuid() customer_session,
 'native-validation-'||gen_random_uuid()::text operation;
DO $$ BEGIN IF EXISTS(SELECT 1 FROM validation_actors WHERE admin_id IS NULL OR customer_id IS NULL) THEN RAISE EXCEPTION 'No existing reviewed actors'; END IF; END $$;
INSERT INTO auth.sessions(id,user_id,created_at,updated_at,aal,not_after)
 SELECT admin_session,admin_id,now(),now(),'aal1'::auth.aal_level,now()+interval '1 minute' FROM validation_actors
 UNION ALL SELECT customer_session,customer_id,now(),now(),'aal1'::auth.aal_level,now()+interval '1 minute' FROM validation_actors;
INSERT INTO jahannet_native.sessions(id,user_id,access_hash,refresh_hash,access_expires,refresh_expires,aal,amr,manager_access)
 SELECT admin_session,admin_id,gen_random_uuid()::text,gen_random_uuid()::text,now()+interval '1 minute',now()+interval '1 minute','aal1','[{"method":"password"}]',true FROM validation_actors;
GRANT SELECT ON validation_actors TO authenticated; SET LOCAL ROLE authenticated;
SELECT set_config('request.jwt.claims',json_build_object('sub',admin_id,'session_id',admin_session,'aal','aal1','amr','[{"method":"password"}]'::json)::text,true) IS NOT NULL FROM validation_actors;

DO $$
DECLARE a record;c text;oldbal bigint;key uuid:=gen_random_uuid();alloc uuid;rev uuid:=gen_random_uuid();rep jsonb;
BEGIN
SELECT * INTO a FROM validation_actors;
SELECT currency,balance_minor INTO STRICT c,oldbal FROM public.wallets WHERE user_id=a.customer_id;
BEGIN PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,1,true,'probe','probe',a.operation,c);RAISE EXCEPTION 'missing opening accepted';EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL; END;
PERFORM public.jahan_treasury_fund(c,'opening',10,'probe-doc','rollback',key);
PERFORM public.jahan_treasury_fund(c,'opening',10,'probe-doc','rollback',key);
BEGIN PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,11,true,'probe','probe',a.operation,c);RAISE EXCEPTION 'overdraft accepted';EXCEPTION WHEN SQLSTATE 'PT409' THEN NULL;END;
PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,6,true,'probe','probe',a.operation,c);
PERFORM public.admin_adjust_wallet_balance_v2(a.customer_id,6,true,'probe','probe',a.operation,c);
rep:=public.jahan_treasury_report(c,NULL,NULL,NULL,NULL,NULL,NULL,0);alloc:=(rep->'entries'->0->>'id')::uuid;
IF (rep->>'balance')::bigint<>4 OR (SELECT balance_minor FROM public.wallets WHERE user_id=a.customer_id)<>oldbal+6 THEN RAISE EXCEPTION 'unbalanced';END IF;
PERFORM public.jahan_treasury_reverse(alloc,'rollback correction',rev);
PERFORM public.jahan_treasury_reverse(alloc,'rollback correction',rev);
rep:=public.jahan_treasury_report(c,NULL,NULL,NULL,NULL,NULL,NULL,0);
IF (rep->>'balance')::bigint<>10 OR (SELECT balance_minor FROM public.wallets WHERE user_id=a.customer_id)<>oldbal THEN RAISE EXCEPTION 'reversal unbalanced';END IF;
END $$;
ROLLBACK;
SELECT 'treasury_contract_pass';
