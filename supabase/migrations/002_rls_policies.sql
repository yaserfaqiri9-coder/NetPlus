-- 002_rls_policies.sql
-- Zero-trust Row Level Security (RLS) policies enforcing customer isolation and backend admin authority.

CREATE OR REPLACE FUNCTION public.is_admin()
RETURNS BOOLEAN
LANGUAGE sql
STABLE
SECURITY DEFINER
SET search_path = public
AS $$
    SELECT EXISTS (
        SELECT 1
        FROM public.profiles
        WHERE id = auth.uid()
          AND role = 'admin'
          AND is_active = TRUE
    );
$$;

-- Prevent customers from modifying protected profile fields (role, currency, is_active) directly
CREATE OR REPLACE FUNCTION public.guard_profile_update()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
BEGIN
    IF NOT public.is_admin() THEN
        IF NEW.role IS DISTINCT FROM OLD.role
           OR NEW.is_active IS DISTINCT FROM OLD.is_active
           OR NEW.currency IS DISTINCT FROM OLD.currency THEN
            RAISE EXCEPTION 'Unauthorized modification of protected profile fields';
        END IF;
    END IF;
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_guard_profile_update ON public.profiles;
CREATE TRIGGER trg_guard_profile_update
    BEFORE UPDATE ON public.profiles
    FOR EACH ROW EXECUTE FUNCTION public.guard_profile_update();

-- Enable RLS across all tables
ALTER TABLE public.profiles ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.wallets ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.banners ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.games ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.telecom_providers ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.products ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.orders ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.order_status_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.ledger_transactions ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.deposit_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.app_settings ENABLE ROW LEVEL SECURITY;

-- PROFILES
CREATE POLICY "profiles_select_own_or_admin" ON public.profiles
    FOR SELECT USING (id = auth.uid() OR public.is_admin());

CREATE POLICY "profiles_update_own_or_admin" ON public.profiles
    FOR UPDATE USING (id = auth.uid() OR public.is_admin())
    WITH CHECK (id = auth.uid() OR public.is_admin());

-- WALLETS (Read-only for clients; all mutations strictly via SECURITY DEFINER RPCs)
CREATE POLICY "wallets_select_own_or_admin" ON public.wallets
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

-- CATALOG TABLES (Authenticated read, admin-only write)
CREATE POLICY "categories_select_auth" ON public.categories
    FOR SELECT USING (auth.role() = 'authenticated' AND (is_active = TRUE OR public.is_admin()));
CREATE POLICY "categories_admin_all" ON public.categories
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE POLICY "banners_select_auth" ON public.banners
    FOR SELECT USING (auth.role() = 'authenticated' AND (is_active = TRUE OR public.is_admin()));
CREATE POLICY "banners_admin_all" ON public.banners
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE POLICY "games_select_auth" ON public.games
    FOR SELECT USING (auth.role() = 'authenticated' AND (is_active = TRUE OR public.is_admin()));
CREATE POLICY "games_admin_all" ON public.games
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE POLICY "providers_select_auth" ON public.telecom_providers
    FOR SELECT USING (auth.role() = 'authenticated' AND (is_active = TRUE OR public.is_admin()));
CREATE POLICY "providers_admin_all" ON public.telecom_providers
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

CREATE POLICY "products_select_auth" ON public.products
    FOR SELECT USING (auth.role() = 'authenticated' AND (is_active = TRUE OR public.is_admin()));
CREATE POLICY "products_admin_all" ON public.products
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());

-- ORDERS (Clients can only read their own; creation/status/refund strictly via RPCs)
CREATE POLICY "orders_select_own_or_admin" ON public.orders
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

CREATE POLICY "order_history_select_own_or_admin" ON public.order_status_history
    FOR SELECT USING (
        public.is_admin() OR EXISTS (
            SELECT 1 FROM public.orders o
            WHERE o.id = order_id AND o.user_id = auth.uid()
        )
    );

-- LEDGER TRANSACTIONS (Read-only for owner or admin; never client-writable)
CREATE POLICY "ledger_select_own_or_admin" ON public.ledger_transactions
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

-- DEPOSIT REQUESTS (Customers can read & insert pending requests for themselves; review strictly via admin RPC)
CREATE POLICY "deposits_select_own_or_admin" ON public.deposit_requests
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

CREATE POLICY "deposits_insert_own_pending" ON public.deposit_requests
    FOR INSERT WITH CHECK (
        user_id = auth.uid()
        AND status = 'pending'
        AND reviewed_by IS NULL
    );

-- NOTIFICATIONS (Customers read & mark their own as read; admin can insert broadcasts)
CREATE POLICY "notifications_select_own_or_admin" ON public.notifications
    FOR SELECT USING (user_id = auth.uid() OR public.is_admin());

CREATE POLICY "notifications_update_own" ON public.notifications
    FOR UPDATE USING (user_id = auth.uid())
    WITH CHECK (user_id = auth.uid());

CREATE POLICY "notifications_admin_insert" ON public.notifications
    FOR INSERT WITH CHECK (public.is_admin());

-- AUDIT LOGS (Admin read-only; written inside SECURITY DEFINER RPCs)
CREATE POLICY "audit_logs_admin_select" ON public.audit_logs
    FOR SELECT USING (public.is_admin());

-- APP SETTINGS (Authenticated read, admin write)
CREATE POLICY "settings_select_auth" ON public.app_settings
    FOR SELECT USING (auth.role() = 'authenticated');
CREATE POLICY "settings_admin_all" ON public.app_settings
    FOR ALL USING (public.is_admin()) WITH CHECK (public.is_admin());
