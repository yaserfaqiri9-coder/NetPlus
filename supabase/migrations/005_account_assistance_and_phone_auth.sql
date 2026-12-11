-- ArianaGame admin-assisted phone accounts. Review and test on staging before applying.
BEGIN;
CREATE TABLE public.account_assistance_requests (
    id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
    request_type text NOT NULL CHECK (request_type IN ('account_provisioning','password_recovery')),
    phone_e164 text NOT NULL CHECK (phone_e164 ~ '^\+937[0-9]{8}$'),
    full_name text NOT NULL CHECK (length(full_name) <= 100),
    requested_currency text NOT NULL CHECK (requested_currency IN ('AFN','USD','TOMAN')),
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','verified','rejected','consumed')),
    reviewed_by uuid REFERENCES public.profiles(id),
    target_user_id uuid REFERENCES auth.users(id),
    token_digest text UNIQUE CHECK (token_digest ~ '^[a-f0-9]{64}$'),
    provisioning_digest text UNIQUE CHECK (provisioning_digest ~ '^[a-f0-9]{64}$'),
    expires_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    reviewed_at timestamptz,
    consumed_at timestamptz
);
CREATE INDEX idx_assistance_status_created ON public.account_assistance_requests(status,created_at DESC);
CREATE INDEX idx_assistance_phone_created ON public.account_assistance_requests(phone_e164,created_at DESC);
ALTER TABLE public.account_assistance_requests ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.account_assistance_requests FROM PUBLIC, anon, authenticated;
GRANT SELECT ON public.account_assistance_requests TO service_role;

-- Send only stable client parameters to this RPC via the Edge gateway.
-- The per-project and per-source budgets are in addition to the gateway challenge.
CREATE TABLE public.account_assistance_budget (
    scope text NOT NULL CHECK (scope ~ '^(global|src:[a-f0-9]{64})$'),
    bucket timestamptz NOT NULL,
    hits integer NOT NULL,
    PRIMARY KEY (scope,bucket)
);
ALTER TABLE public.account_assistance_budget ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON public.account_assistance_budget FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.submit_account_assistance_request(
    p_phone_e164 text,p_full_name text,p_requested_currency text,p_request_type text,p_source_digest text
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    b timestamptz := pg_catalog.date_trunc('hour',pg_catalog.now());
    n integer;
BEGIN
    IF p_phone_e164 IS NULL OR p_phone_e164 !~ '^\+937[0-9]{8}$'
       OR p_request_type IS NULL OR p_request_type NOT IN ('account_provisioning','password_recovery')
       OR p_requested_currency IS NULL OR p_requested_currency NOT IN ('AFN','USD','TOMAN')
       OR p_full_name IS NULL OR length(p_full_name)>100
       OR (p_request_type='account_provisioning' AND length(btrim(p_full_name))<2)
       OR p_source_digest IS NULL OR p_source_digest !~ '^[a-f0-9]{64}$' THEN
        RAISE EXCEPTION USING ERRCODE='22023', MESSAGE='Invalid request';
    END IF;
    INSERT INTO public.account_assistance_budget AS q VALUES ('src:'||p_source_digest,b,1)
    ON CONFLICT (scope,bucket) DO UPDATE SET hits=q.hits+1
    RETURNING hits INTO n;
    IF n > 5 THEN RAISE EXCEPTION USING ERRCODE='P0001', MESSAGE='Request limit'; END IF;
    INSERT INTO public.account_assistance_budget AS q VALUES ('global',b,1)
    ON CONFLICT (scope,bucket) DO UPDATE SET hits=q.hits+1
    RETURNING hits INTO n;
    IF n > 100 THEN RAISE EXCEPTION USING ERRCODE='P0001', MESSAGE='Request limit'; END IF;
    INSERT INTO public.account_assistance_requests (request_type,phone_e164,full_name,requested_currency)
    VALUES(p_request_type,p_phone_e164,CASE WHEN p_request_type='account_provisioning' THEN btrim(p_full_name) ELSE '' END,
        CASE WHEN p_request_type='account_provisioning' THEN p_requested_currency ELSE 'AFN' END);
END;
$$;

CREATE FUNCTION public.list_pending_assistance(p_actor uuid)
RETURNS TABLE(id uuid,request_type text,phone_e164 text,full_name text,requested_currency text,created_at timestamptz)
LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM public.profiles a WHERE a.id=p_actor AND a.role='admin' AND a.is_active)
      THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    RETURN QUERY SELECT q.id,q.request_type,q.phone_e164,q.full_name,q.requested_currency,q.created_at
      FROM public.account_assistance_requests q
      WHERE q.status='pending' AND q.created_at>now()-interval '7 days'
      ORDER BY q.created_at LIMIT 100;
END;
$$;

CREATE FUNCTION public.admin_review_assistance_request(
    p_request_id uuid,p_actor uuid,p_approve boolean,p_token_digest text,p_allow_recovery boolean
) RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    v_req public.account_assistance_requests%ROWTYPE;
    v_target uuid;
BEGIN
    -- p_actor is obtained from the Supabase Auth server by the trusted gateway, never from its client.
    PERFORM 1 FROM public.profiles WHERE id=p_actor AND role='admin' AND is_active FOR SHARE;
    IF NOT FOUND OR p_approve IS NULL THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    SELECT * INTO v_req FROM public.account_assistance_requests WHERE id=p_request_id FOR UPDATE;
    IF NOT FOUND OR v_req.status <> 'pending' OR v_req.created_at < now()-interval '7 days'
       THEN RAISE EXCEPTION 'Request unavailable'; END IF;
    IF p_approve THEN
        IF v_req.request_type='password_recovery' AND p_allow_recovery IS NOT TRUE THEN RAISE EXCEPTION 'Recovery unavailable'; END IF;
        IF p_token_digest IS NULL OR p_token_digest !~ '^[a-f0-9]{64}$' THEN RAISE EXCEPTION 'Invalid code'; END IF;
        PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_req.phone_e164,63705));
        IF EXISTS (SELECT 1 FROM public.account_assistance_requests q
          WHERE q.phone_e164=v_req.phone_e164 AND q.status='verified' AND q.expires_at>now()) THEN
            RAISE EXCEPTION 'A review already has a live code';
        END IF;
        SELECT u.id INTO v_target FROM auth.users u JOIN public.profiles p ON p.id=u.id
            WHERE u.phone IN (v_req.phone_e164,substring(v_req.phone_e164 from 2))
              AND u.phone_confirmed_at IS NOT NULL AND p.role='customer' AND p.is_active;
        IF v_req.request_type='password_recovery' AND v_target IS NULL THEN RAISE EXCEPTION 'Request unavailable'; END IF;
        IF v_req.request_type='account_provisioning' AND EXISTS (
            SELECT 1 FROM auth.users u WHERE u.phone IN (v_req.phone_e164,substring(v_req.phone_e164 from 2))
        ) THEN RAISE EXCEPTION 'Request unavailable'; END IF;
    END IF;
    UPDATE public.account_assistance_requests SET status=CASE WHEN p_approve THEN 'verified' ELSE 'rejected' END,
        reviewed_by=p_actor, reviewed_at=now(), target_user_id=v_target,
        token_digest=CASE WHEN p_approve THEN p_token_digest END,
        expires_at=CASE WHEN p_approve THEN now()+interval '15 minutes' END WHERE id=p_request_id;
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
    VALUES(p_actor,CASE WHEN p_approve THEN 'VERIFY_ASSISTANCE_REQUEST' ELSE 'REJECT_ASSISTANCE_REQUEST' END,
        'account_assistance_request',p_request_id::text,v_req.request_type);
END;
$$;

CREATE FUNCTION public.consume_account_assistance_token(p_digest text,p_provisioning_digest text,p_allow_recovery boolean)
RETURNS TABLE(id uuid,request_type text,phone_e164 text,full_name text,requested_currency text,target_user_id uuid)
LANGUAGE sql SECURITY DEFINER SET search_path = '' AS $$
    UPDATE public.account_assistance_requests q SET status='consumed',consumed_at=now(),token_digest=NULL,
        provisioning_digest=CASE WHEN q.request_type='account_provisioning' THEN p_provisioning_digest END
    WHERE q.token_digest=p_digest AND q.status='verified' AND q.expires_at>now()
      AND (q.request_type<>'password_recovery' OR p_allow_recovery IS TRUE)
      AND (q.request_type<>'account_provisioning' OR p_provisioning_digest ~ '^[a-f0-9]{64}$')
      AND EXISTS (SELECT 1 FROM public.profiles a WHERE a.id=q.reviewed_by AND a.role='admin' AND a.is_active)
      AND (q.request_type='account_provisioning' OR EXISTS (
        SELECT 1 FROM auth.users u JOIN public.profiles p ON p.id=u.id
        WHERE u.id=q.target_user_id AND p.role='customer' AND p.is_active AND u.phone_confirmed_at IS NOT NULL
          AND u.phone IN (q.phone_e164,substring(q.phone_e164 from 2))))
    RETURNING q.id,q.request_type,q.phone_e164,q.full_name,q.requested_currency,q.target_user_id;
$$;

-- Keep the existing AFTER trigger and all financial functions. Protect its inputs
-- on inserts only; existing profiles and wallets are not rewritten.
CREATE FUNCTION public.guard_assisted_auth_insert()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path = '' AS $$
DECLARE
    approved public.account_assistance_requests%ROWTYPE;
    claim text := NEW.raw_user_meta_data->>'arianagame_server_proof';
    e164 text := '+'||ltrim(coalesce(NEW.phone,''),'+');
BEGIN
    NEW.raw_user_meta_data := coalesce(NEW.raw_user_meta_data,'{}'::jsonb)-'phone'-'arianagame_server_proof';
    IF coalesce(NEW.phone,'') = '' THEN RETURN NEW; END IF;
    IF e164 !~ '^\+937[0-9]{8}$' OR claim IS NULL OR claim !~ '^[a-f0-9]{64}$' THEN RAISE EXCEPTION 'Phone enrollment requires approval'; END IF;
    UPDATE public.account_assistance_requests q SET provisioning_digest=NULL
    WHERE q.provisioning_digest=pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(claim,'UTF8')),'hex') AND q.phone_e164=e164 AND q.request_type='account_provisioning'
        AND q.status='consumed' AND q.consumed_at>now()-interval '2 minutes'
        AND EXISTS (SELECT 1 FROM public.profiles a WHERE a.id=q.reviewed_by AND a.role='admin' AND a.is_active)
    RETURNING q.* INTO approved;
    IF NOT FOUND THEN RAISE EXCEPTION 'Phone enrollment requires approval'; END IF;
    NEW.raw_user_meta_data := NEW.raw_user_meta_data || pg_catalog.jsonb_build_object(
        'phone',e164,'currency',approved.requested_currency,'full_name',approved.full_name);
    RETURN NEW;
END;
$$;
CREATE TRIGGER arianagame_guard_assisted_auth_insert BEFORE INSERT ON auth.users
FOR EACH ROW EXECUTE FUNCTION public.guard_assisted_auth_insert();

REVOKE ALL ON FUNCTION public.submit_account_assistance_request(text,text,text,text,text),
    public.admin_review_assistance_request(uuid,uuid,boolean,text,boolean),
    public.list_pending_assistance(uuid),
    public.consume_account_assistance_token(text,text,boolean), public.guard_assisted_auth_insert()
FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.submit_account_assistance_request(text,text,text,text,text),
    public.admin_review_assistance_request(uuid,uuid,boolean,text,boolean),
    public.list_pending_assistance(uuid),
    public.consume_account_assistance_token(text,text,boolean) TO service_role;
COMMIT;
