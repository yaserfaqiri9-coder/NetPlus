-- Real admin-only reporting and explicit fulfillment costs. Requires the 006 live-session/AAL2 gate.
BEGIN;
DO $$ BEGIN IF to_regprocedure('public.arianagame_has_live_session()') IS NULL THEN RAISE EXCEPTION 'Apply the live-session migration before financial reporting'; END IF; END $$;

CREATE TABLE public.order_fulfillment_costs (
    order_id uuid PRIMARY KEY REFERENCES public.orders(id) ON DELETE RESTRICT,
    cost_minor bigint NOT NULL CHECK (cost_minor >= 0),
    recorded_by uuid NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    recorded_at timestamptz NOT NULL DEFAULT pg_catalog.statement_timestamp()
);
ALTER TABLE public.order_fulfillment_costs ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.order_fulfillment_costs FROM PUBLIC, anon, authenticated, service_role;

CREATE INDEX idx_admin_ledger_page ON public.ledger_transactions(created_at DESC,id DESC);
CREATE INDEX idx_admin_audit_page ON public.audit_logs(created_at DESC,id DESC);

CREATE FUNCTION public.admin_financial_summary()
RETURNS TABLE(currency text, completed_count bigint, cancelled_count bigint, costed_count bigint,
    completed_sales_minor text, wallet_credits_minor text, refunds_minor text, recorded_costs_minor text,
    gross_profit_minor text, as_of timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=''
AS $$
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    RETURN QUERY
    WITH order_totals AS (
        SELECT o.currency AS code, count(*) FILTER (WHERE o.status='completed') AS done,
            count(*) FILTER (WHERE o.status='cancelled') AS cancelled,
            count(c.order_id) FILTER (WHERE o.status='completed') AS costed,
            sum(o.price_minor) FILTER (WHERE o.status='completed') AS revenue,
            sum(c.cost_minor) FILTER (WHERE o.status='completed') AS spend
        FROM public.orders o LEFT JOIN public.order_fulfillment_costs c ON c.order_id=o.id
        GROUP BY o.currency
    ), ledger_totals AS (
        SELECT l.currency AS code,
            sum(l.amount_minor) FILTER (WHERE l.type='manual_deposit' AND l.direction='credit') AS credits,
            sum(l.amount_minor) FILTER (WHERE l.type='order_refund' AND l.direction='credit') AS refunds
        FROM public.ledger_transactions l GROUP BY l.currency
    )
    SELECT curr.code, coalesce(o.done,0), coalesce(o.cancelled,0), coalesce(o.costed,0),
        coalesce(o.revenue,0)::text, coalesce(l.credits,0)::text, coalesce(l.refunds,0)::text, coalesce(o.spend,0)::text,
        CASE WHEN o.done > 0 AND o.done=o.costed THEN (o.revenue-o.spend)::text ELSE NULL END,
        pg_catalog.statement_timestamp()
    FROM (VALUES ('AFN'::text), ('USD'::text), ('TOMAN'::text)) AS curr(code)
    LEFT JOIN order_totals o ON o.code=curr.code LEFT JOIN ledger_totals l ON l.code=curr.code;
END;
$$;

CREATE FUNCTION public.admin_dashboard_counts()
RETURNS TABLE(open_orders bigint,completed_orders bigint,total_orders bigint,pending_deposits bigint,customers bigint)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=''
AS $$
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    RETURN QUERY SELECT count(*) FILTER (WHERE o.status IN ('pending','processing')),
        count(*) FILTER (WHERE o.status='completed'),count(*),
        (SELECT count(*) FROM public.deposit_requests d WHERE d.status='pending'),
        (SELECT count(*) FROM public.profiles p WHERE p.role='customer')
    FROM public.orders o;
END;
$$;

CREATE FUNCTION public.admin_fulfillment_cost(p_order_id uuid)
RETURNS TABLE(cost_minor text)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=''
AS $$
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    RETURN QUERY SELECT c.cost_minor::text FROM public.order_fulfillment_costs c WHERE c.order_id=p_order_id;
END;
$$;

CREATE FUNCTION public.admin_set_fulfillment_cost(p_order_id uuid,p_cost_minor bigint,p_previous_minor bigint)
RETURNS TABLE(cost_minor text)
LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_order public.orders%ROWTYPE; v_prior bigint; v_actor uuid := auth.uid();
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    IF p_cost_minor IS NULL OR p_cost_minor<0 THEN RAISE EXCEPTION 'Invalid cost' USING ERRCODE='22023'; END IF;
    SELECT o.* INTO v_order FROM public.orders o WHERE o.id=p_order_id FOR UPDATE;
    IF NOT FOUND OR v_order.status<>'completed' THEN RAISE EXCEPTION 'Only completed orders have recorded fulfillment costs' USING ERRCODE='22023'; END IF;
    SELECT c.cost_minor INTO v_prior FROM public.order_fulfillment_costs c WHERE c.order_id=p_order_id;
    IF v_prior=p_cost_minor THEN RETURN QUERY SELECT v_prior::text; RETURN; END IF;
    IF v_prior IS DISTINCT FROM p_previous_minor THEN RAISE EXCEPTION 'Cost was updated; reload the order' USING ERRCODE='40001'; END IF;
    INSERT INTO public.order_fulfillment_costs(order_id,cost_minor,recorded_by)
    VALUES(p_order_id,p_cost_minor,v_actor)
    ON CONFLICT (order_id) DO UPDATE SET cost_minor=excluded.cost_minor,recorded_by=excluded.recorded_by,
        recorded_at=pg_catalog.statement_timestamp();
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
    VALUES(v_actor,'FULFILLMENT_COST_RECORDED','order',p_order_id::text,
        pg_catalog.jsonb_build_object('currency',v_order.currency,'previous_minor',v_prior,'cost_minor',p_cost_minor)::text);
    RETURN QUERY SELECT p_cost_minor::text;
END;
$$;

CREATE FUNCTION public.admin_report_ledger(p_before_at timestamptz DEFAULT NULL,p_before_id uuid DEFAULT NULL)
RETURNS TABLE(id uuid, type text, direction text, currency text, amount_minor bigint, balance_before_minor bigint,
    balance_after_minor bigint, reference_id text, description text, created_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=''
AS $$
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    IF (p_before_at IS NULL)<>(p_before_id IS NULL) THEN RAISE EXCEPTION 'Invalid cursor' USING ERRCODE='22023'; END IF;
    RETURN QUERY SELECT l.id,l.type,l.direction,l.currency,l.amount_minor,l.balance_before_minor,l.balance_after_minor,
        l.reference_id,l.description,l.created_at
    FROM public.ledger_transactions l WHERE p_before_at IS NULL OR (l.created_at,l.id)<(p_before_at,p_before_id)
    ORDER BY l.created_at DESC,l.id DESC LIMIT 51;
END;
$$;

CREATE FUNCTION public.admin_report_audit(p_before_at timestamptz DEFAULT NULL,p_before_id uuid DEFAULT NULL)
RETURNS TABLE(id uuid, action text, actor_name text, details text, created_at timestamptz)
LANGUAGE plpgsql STABLE SECURITY DEFINER SET search_path=''
AS $$
BEGIN
    IF public.is_admin() IS DISTINCT FROM true THEN RAISE EXCEPTION 'Not permitted' USING ERRCODE='42501'; END IF;
    IF (p_before_at IS NULL)<>(p_before_id IS NULL) THEN RAISE EXCEPTION 'Invalid cursor' USING ERRCODE='22023'; END IF;
    RETURN QUERY SELECT l.id,l.action,p.full_name,l.details,l.created_at
    FROM public.audit_logs l JOIN public.profiles p ON p.id=l.actor_id
    WHERE p_before_at IS NULL OR (l.created_at,l.id)<(p_before_at,p_before_id)
    ORDER BY l.created_at DESC,l.id DESC LIMIT 51;
END;
$$;

REVOKE ALL ON FUNCTION public.admin_financial_summary(),public.admin_dashboard_counts(),public.admin_fulfillment_cost(uuid),
    public.admin_set_fulfillment_cost(uuid,bigint,bigint),public.admin_report_ledger(timestamptz,uuid),
    public.admin_report_audit(timestamptz,uuid) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.admin_financial_summary(),public.admin_dashboard_counts(),public.admin_fulfillment_cost(uuid),
    public.admin_set_fulfillment_cost(uuid,bigint,bigint),public.admin_report_ledger(timestamptz,uuid),
    public.admin_report_audit(timestamptz,uuid) TO authenticated;
COMMIT;
