-- Private-pilot alternative to signed public signup intake; no new public write API.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

CREATE FUNCTION public.issue_verified_account_invitation(
    p_actor uuid,p_session uuid,p_phone_e164 text,p_full_name text,p_currency text,p_token_digest text,
    p_request_type text,p_allow_recovery boolean
) RETURNS uuid
LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE
    v_now timestamptz:=pg_catalog.statement_timestamp();
    v_bucket timestamptz:=pg_catalog.date_trunc('hour',v_now);
    v_hits integer;
    v_id uuid;
    v_target uuid;
BEGIN
    -- The only caller is the service-role Edge handler, which checks the Auth-validated
    -- signed bearer token and AAL2 claim before supplying this actor/session.
    IF NOT public.assistance_operator_session_valid(p_actor,p_session) THEN
        RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501';
    END IF;
    IF p_phone_e164 IS NULL OR p_phone_e164 !~ '^\+937[0-9]{8}$'
       OR p_request_type IS NULL OR p_request_type NOT IN ('account_provisioning','password_recovery')
       OR (p_request_type='account_provisioning' AND (p_full_name IS NULL
           OR pg_catalog.length(pg_catalog.btrim(p_full_name)) NOT BETWEEN 2 AND 100
           OR p_currency IS NULL OR p_currency NOT IN ('AFN','USD','TOMAN')))
       OR (p_request_type='password_recovery' AND (p_allow_recovery IS NOT TRUE OR p_full_name IS NOT NULL OR p_currency IS NOT NULL))
       OR p_token_digest IS NULL OR p_token_digest !~ '^[a-f0-9]{64}$' THEN
        RAISE EXCEPTION 'Invalid invitation' USING ERRCODE='22023';
    END IF;

    -- Reuse the same phone lock as existing assisted approval, so competing managers
    -- cannot issue multiple live codes for the same phone through different paths.
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(p_phone_e164,63705));
    IF NOT public.assistance_operator_session_valid(p_actor,p_session) THEN
        RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501';
    END IF;
    IF EXISTS (
          SELECT 1 FROM public.account_assistance_requests q WHERE q.phone_e164=p_phone_e164
          AND ((q.status='verified' AND q.expires_at>v_now)
               OR (q.status='consumed' AND q.provisioning_digest IS NOT NULL AND q.consumed_at>v_now-interval '2 minutes'))
       ) THEN
        RAISE EXCEPTION 'Invitation unavailable' USING ERRCODE='P0001';
    END IF;

    IF p_request_type='account_provisioning' THEN
        IF EXISTS (SELECT 1 FROM auth.users u WHERE u.phone IN (p_phone_e164,pg_catalog.substr(p_phone_e164,2))) THEN
            RAISE EXCEPTION 'Invitation unavailable' USING ERRCODE='P0001';
        END IF;
    ELSE
        BEGIN
            SELECT u.id INTO STRICT v_target FROM auth.users u
            JOIN public.profiles p ON p.id=u.id AND p.role='customer' AND p.is_active
            WHERE u.phone IN (p_phone_e164,pg_catalog.substr(p_phone_e164,2)) AND u.phone_confirmed_at IS NOT NULL;
        EXCEPTION WHEN no_data_found OR too_many_rows THEN
            RAISE EXCEPTION 'Invitation unavailable' USING ERRCODE='P0001';
        END;
    END IF;

    -- Distinct, hashed per-manager and project budget scopes; no endpoint exposes counts.
    INSERT INTO public.account_assistance_budget AS qb(scope,bucket,hits)
      VALUES ('src:'||pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to('verified-manager:v1:'||p_actor::text,'UTF8')),'hex'),v_bucket,1)
      ON CONFLICT(scope,bucket) DO UPDATE SET hits=qb.hits+1
      RETURNING hits INTO v_hits;
    IF v_hits>20 THEN RAISE EXCEPTION 'Invitation limit' USING ERRCODE='P0001'; END IF;
    INSERT INTO public.account_assistance_budget AS qb(scope,bucket,hits)
      VALUES ('src:'||pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to('verified-manager:v1:project','UTF8')),'hex'),v_bucket,1)
      ON CONFLICT(scope,bucket) DO UPDATE SET hits=qb.hits+1
      RETURNING hits INTO v_hits;
    IF v_hits>100 THEN RAISE EXCEPTION 'Invitation limit' USING ERRCODE='P0001'; END IF;

    INSERT INTO public.account_assistance_requests(
      request_type,phone_e164,full_name,requested_currency,status,reviewed_by,token_digest,expires_at,reviewed_at,target_user_id
    ) VALUES (
      p_request_type,p_phone_e164,COALESCE(pg_catalog.btrim(p_full_name),''),COALESCE(p_currency,'AFN'),
      'verified',p_actor,p_token_digest,v_now+interval '15 minutes',v_now,v_target
    ) RETURNING id INTO v_id;

    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
      VALUES(p_actor,CASE WHEN p_request_type='account_provisioning' THEN 'ISSUE_VERIFIED_INVITATION' ELSE 'ISSUE_VERIFIED_RECOVERY' END,
      'account_assistance_request',v_id::text,p_request_type);
    RETURN v_id;
END $$;

REVOKE ALL ON FUNCTION public.issue_verified_account_invitation(uuid,uuid,text,text,text,text,text,boolean)
  FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.issue_verified_account_invitation(uuid,uuid,text,text,text,text,text,boolean) TO service_role;
CREATE FUNCTION public.assistance_manager_pilot_ready()
RETURNS boolean LANGUAGE sql STABLE SECURITY INVOKER SET search_path=''
AS $$ SELECT pg_catalog.to_regprocedure('public.issue_verified_account_invitation(uuid,uuid,text,text,text,text,text,boolean)') IS NOT NULL $$;
REVOKE ALL ON FUNCTION public.assistance_manager_pilot_ready() FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.assistance_manager_pilot_ready() TO service_role;
NOTIFY pgrst,'reload schema';
COMMIT;
