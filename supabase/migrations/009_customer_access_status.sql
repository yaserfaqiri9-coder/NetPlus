-- Vendor-managed Auth identities and the financial history are not deleted.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

CREATE TABLE arianagame_private.customer_status_session_floors (
    user_id uuid PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    session_after timestamptz NOT NULL
);
ALTER TABLE arianagame_private.customer_status_session_floors ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON arianagame_private.customer_status_session_floors FROM PUBLIC, anon, authenticated, service_role;

CREATE TABLE arianagame_private.customer_status_operations (
    actor_id uuid NOT NULL REFERENCES public.profiles(id),
    request_id uuid NOT NULL,
    customer_id uuid NOT NULL REFERENCES public.profiles(id),
    desired_status boolean NOT NULL,
    recorded_at timestamptz NOT NULL DEFAULT pg_catalog.statement_timestamp(),
    PRIMARY KEY (actor_id,request_id)
);
ALTER TABLE arianagame_private.customer_status_operations ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON arianagame_private.customer_status_operations FROM PUBLIC, anon, authenticated, service_role;

CREATE OR REPLACE FUNCTION arianagame_private.live_session(p_user uuid,p_session uuid)
RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=''
AS $$
    SELECT EXISTS (
      SELECT 1 FROM auth.sessions s
      JOIN public.profiles p ON p.id=s.user_id AND p.is_active
      LEFT JOIN arianagame_private.recovery_fences f ON f.user_id=s.user_id
      LEFT JOIN arianagame_private.customer_status_session_floors sf ON sf.user_id=s.user_id
      WHERE s.id=p_session AND s.user_id=p_user
      AND (s.not_after IS NULL OR s.not_after>pg_catalog.statement_timestamp())
      AND (f.user_id IS NULL OR (f.session_after IS NOT NULL AND s.created_at>f.session_after))
      AND (sf.user_id IS NULL OR s.created_at>sf.session_after)
    );
$$;
REVOKE ALL ON FUNCTION arianagame_private.live_session(uuid,uuid) FROM PUBLIC, anon, authenticated, service_role;

CREATE FUNCTION public.admin_set_customer_active(p_customer_id uuid,p_is_active boolean,p_request_id uuid)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE
    v_actor uuid := auth.uid();
    v_previous boolean;
    v_recorded arianagame_private.customer_status_operations%ROWTYPE;
    v_replay boolean;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501';
    END IF;
    IF p_customer_id IS NULL OR p_request_id IS NULL OR p_is_active IS NULL OR p_customer_id=v_actor THEN
        RAISE EXCEPTION 'CUSTOMER_STATUS_INVALID_REQUEST' USING ERRCODE='22023';
    END IF;

    -- Serialize only identical admin-action request IDs, then take the target profile lock.
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_actor::text||':'||p_request_id::text,46001));
    SELECT q.* INTO v_recorded FROM arianagame_private.customer_status_operations q
       WHERE q.actor_id=v_actor AND q.request_id=p_request_id;
    v_replay:=FOUND;
    IF v_replay AND (v_recorded.customer_id IS DISTINCT FROM p_customer_id OR v_recorded.desired_status IS DISTINCT FROM p_is_active) THEN
        RAISE EXCEPTION 'CUSTOMER_STATUS_RETRY_MISMATCH' USING ERRCODE='PT409';
    END IF;

    SELECT p.is_active INTO v_previous FROM public.profiles p WHERE p.id=p_customer_id AND p.role='customer' FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'CUSTOMER_STATUS_TARGET_UNAVAILABLE' USING ERRCODE='22023'; END IF;
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Administrator second factor required' USING ERRCODE='42501';
    END IF;
    -- The prior action may have succeeded before another manager changed the current
    -- state. Return the authoritative current state without replaying the old mutation.
    IF v_replay THEN RETURN v_previous; END IF;
    INSERT INTO arianagame_private.customer_status_operations(actor_id,request_id,customer_id,desired_status)
      VALUES(v_actor,p_request_id,p_customer_id,p_is_active);
    IF v_previous IS NOT DISTINCT FROM p_is_active THEN RETURN v_previous; END IF;

    UPDATE public.profiles SET is_active=p_is_active WHERE id=p_customer_id;
    INSERT INTO arianagame_private.customer_status_session_floors AS sf(user_id,session_after)
      VALUES(p_customer_id,pg_catalog.clock_timestamp())
      ON CONFLICT (user_id) DO UPDATE SET session_after=GREATEST(sf.session_after,EXCLUDED.session_after);
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
      VALUES(v_actor,CASE WHEN p_is_active THEN 'CUSTOMER_REACTIVATED' ELSE 'CUSTOMER_SUSPENDED' END,
         'profile',p_customer_id::text,'');
    RETURN p_is_active;
END $$;

REVOKE ALL ON FUNCTION public.admin_set_customer_active(uuid,boolean,uuid) FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.admin_set_customer_active(uuid,boolean,uuid) TO authenticated;
NOTIFY pgrst,'reload schema';
COMMIT;
