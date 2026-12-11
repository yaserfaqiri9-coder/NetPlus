-- 001_initial_schema.sql
-- ArianaGame Normalized PostgreSQL Schema (Supabase Free Plan & Self-Hosted Contabo Compatible)
-- All monetary columns store exact integer minor units (BIGINT):
--   AFN   -> whole Afghani (1 AFN = 1)
--   USD   -> hundredths of USD (100 = $1.00, formatted as "1 دالر" or "4.49 دالر")
--   TOMAN -> whole Toman (1 Toman = 1)

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. User Profiles (linked 1:1 with Supabase auth.users)
CREATE TABLE IF NOT EXISTS public.profiles (
    id UUID PRIMARY KEY REFERENCES auth.users(id) ON DELETE CASCADE,
    full_name TEXT NOT NULL,
    phone TEXT NOT NULL DEFAULT '',
    email TEXT NOT NULL DEFAULT '',
    role TEXT NOT NULL DEFAULT 'customer' CHECK (role IN ('customer', 'admin')),
    currency TEXT NOT NULL DEFAULT 'AFN' CHECK (currency IN ('AFN', 'USD', 'TOMAN')),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    avatar_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_profiles_role ON public.profiles(role);
CREATE INDEX IF NOT EXISTS idx_profiles_phone ON public.profiles(phone);

-- 2. Wallets (1:1 per user, single fixed currency, non-negative balance enforced at DB level)
CREATE TABLE IF NOT EXISTS public.wallets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE REFERENCES public.profiles(id) ON DELETE CASCADE,
    currency TEXT NOT NULL CHECK (currency IN ('AFN', 'USD', 'TOMAN')),
    balance_minor BIGINT NOT NULL DEFAULT 0 CHECK (balance_minor >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_wallets_user_id ON public.wallets(user_id);

-- 3. Service Categories
CREATE TABLE IF NOT EXISTS public.categories (
    id TEXT PRIMARY KEY,
    slug TEXT NOT NULL UNIQUE,
    title TEXT NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('games', 'internet', 'recharge', 'other')),
    sort_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 4. Home Promo Banners
CREATE TABLE IF NOT EXISTS public.banners (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    subtitle TEXT NOT NULL,
    badge TEXT NOT NULL DEFAULT '',
    image_key TEXT NOT NULL DEFAULT 'pubg',
    target_game_id TEXT NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 5. Games & Digital Services
CREATE TABLE IF NOT EXISTS public.games (
    id TEXT PRIMARY KEY,
    category_id TEXT NOT NULL REFERENCES public.categories(id) ON DELETE RESTRICT,
    name TEXT NOT NULL,
    subtitle TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    image_key TEXT NOT NULL DEFAULT 'pubg',
    badge_text TEXT NOT NULL DEFAULT '',
    service_type TEXT NOT NULL CHECK (service_type IN ('game_topup', 'mobile_recharge', 'internet_package', 'other_service')),
    requires_player_id BOOLEAN NOT NULL DEFAULT TRUE,
    is_popular BOOLEAN NOT NULL DEFAULT FALSE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE INDEX IF NOT EXISTS idx_games_category_active ON public.games(category_id, is_active);

-- 6. Afghanistan Telecom Providers
CREATE TABLE IF NOT EXISTS public.telecom_providers (
    id TEXT PRIMARY KEY,
    code TEXT NOT NULL UNIQUE,
    name TEXT NOT NULL,
    persian_name TEXT NOT NULL,
    brand_color_hex BIGINT NOT NULL DEFAULT 30175,
    is_active BOOLEAN NOT NULL DEFAULT TRUE
);

-- 7. Product Packages (Independent prices per currency — zero automatic FX conversion)
CREATE TABLE IF NOT EXISTS public.products (
    id TEXT PRIMARY KEY,
    game_id TEXT NOT NULL REFERENCES public.games(id) ON DELETE CASCADE,
    provider_id TEXT REFERENCES public.telecom_providers(id) ON DELETE SET NULL,
    title TEXT NOT NULL,
    subtitle TEXT NOT NULL DEFAULT '',
    tab_group TEXT NOT NULL DEFAULT 'PACKAGES' CHECK (tab_group IN ('PACKAGES', 'VARIETY')),
    amount_label TEXT NOT NULL DEFAULT '',
    validity_label TEXT,
    description TEXT NOT NULL DEFAULT '',
    price_afn BIGINT NOT NULL CHECK (price_afn >= 0),
    price_usd_minor BIGINT NOT NULL CHECK (price_usd_minor >= 0),
    price_toman BIGINT NOT NULL CHECK (price_toman >= 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    sort_order INT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_products_game_active ON public.products(game_id, is_active, sort_order);

-- 8. Orders (Snapshot historical price & currency at order time)
CREATE TABLE IF NOT EXISTS public.orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_number TEXT NOT NULL UNIQUE,
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    product_id TEXT NOT NULL REFERENCES public.products(id) ON DELETE RESTRICT,
    product_title TEXT NOT NULL,
    package_label TEXT NOT NULL,
    service_type TEXT NOT NULL CHECK (service_type IN ('game_topup', 'mobile_recharge', 'internet_package', 'other_service')),
    recipient_id TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    currency TEXT NOT NULL CHECK (currency IN ('AFN', 'USD', 'TOMAN')),
    price_minor BIGINT NOT NULL CHECK (price_minor > 0),
    status TEXT NOT NULL DEFAULT 'processing' CHECK (status IN ('pending', 'processing', 'completed', 'cancelled')),
    rejection_reason TEXT,
    idempotency_key TEXT NOT NULL UNIQUE,
    image_key TEXT NOT NULL DEFAULT 'pubg',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_orders_user_created ON public.orders(user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_status_created ON public.orders(status, created_at DESC);

-- 9. Order Status History Timeline
CREATE TABLE IF NOT EXISTS public.order_status_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES public.orders(id) ON DELETE CASCADE,
    from_status TEXT,
    to_status TEXT NOT NULL CHECK (to_status IN ('pending', 'processing', 'completed', 'cancelled')),
    note TEXT NOT NULL DEFAULT '',
    changed_by TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_order_history_order ON public.order_status_history(order_id, created_at ASC);

-- 10. Immutable Financial Ledger Transactions
CREATE TABLE IF NOT EXISTS public.ledger_transactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    wallet_id UUID NOT NULL REFERENCES public.wallets(id) ON DELETE RESTRICT,
    type TEXT NOT NULL CHECK (type IN ('manual_deposit', 'order_debit', 'order_refund', 'admin_adjustment')),
    direction TEXT NOT NULL CHECK (direction IN ('credit', 'debit')),
    currency TEXT NOT NULL CHECK (currency IN ('AFN', 'USD', 'TOMAN')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    balance_before_minor BIGINT NOT NULL CHECK (balance_before_minor >= 0),
    balance_after_minor BIGINT NOT NULL CHECK (balance_after_minor >= 0),
    reference_id TEXT NOT NULL DEFAULT '',
    description TEXT NOT NULL DEFAULT '',
    created_by TEXT NOT NULL,
    idempotency_key TEXT NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_ledger_user_created ON public.ledger_transactions(user_id, created_at DESC);

-- 11. Manual Wallet Deposit Requests
CREATE TABLE IF NOT EXISTS public.deposit_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    user_name TEXT NOT NULL,
    currency TEXT NOT NULL CHECK (currency IN ('AFN', 'USD', 'TOMAN')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    payment_reference TEXT NOT NULL,
    notes TEXT NOT NULL DEFAULT '',
    receipt_url TEXT,
    status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'approved', 'rejected')),
    reviewed_by UUID REFERENCES public.profiles(id),
    admin_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_deposits_status_created ON public.deposit_requests(status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_deposits_user_created ON public.deposit_requests(user_id, created_at DESC);

-- 12. In-App Notifications
CREATE TABLE IF NOT EXISTS public.notifications (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    type TEXT NOT NULL DEFAULT 'general',
    related_order_id UUID REFERENCES public.orders(id) ON DELETE SET NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_unread ON public.notifications(user_id, is_read, created_at DESC);

-- 13. Immutable Admin Audit Logs
CREATE TABLE IF NOT EXISTS public.audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id UUID NOT NULL REFERENCES public.profiles(id) ON DELETE RESTRICT,
    action TEXT NOT NULL,
    target_type TEXT NOT NULL,
    target_id TEXT NOT NULL,
    details TEXT NOT NULL DEFAULT '',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_logs_created ON public.audit_logs(created_at DESC);

-- 14. Global App Settings
CREATE TABLE IF NOT EXISTS public.app_settings (
    id TEXT PRIMARY KEY DEFAULT 'global',
    support_phone TEXT NOT NULL DEFAULT '+93 700 000 999',
    support_telegram TEXT NOT NULL DEFAULT '@ArianaGameSupport',
    support_email TEXT NOT NULL DEFAULT 'support@arianagame.af',
    payment_instructions TEXT NOT NULL DEFAULT '',
    maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
    receipt_upload_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Guard immutable tables against UPDATE or DELETE
CREATE OR REPLACE FUNCTION public.prevent_mutation()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Records in % are immutable and cannot be updated or deleted', TG_TABLE_NAME;
END;
$$;

DROP TRIGGER IF EXISTS trg_ledger_immutable ON public.ledger_transactions;
CREATE TRIGGER trg_ledger_immutable
    BEFORE UPDATE OR DELETE ON public.ledger_transactions
    FOR EACH ROW EXECUTE FUNCTION public.prevent_mutation();

DROP TRIGGER IF EXISTS trg_audit_immutable ON public.audit_logs;
CREATE TRIGGER trg_audit_immutable
    BEFORE UPDATE OR DELETE ON public.audit_logs
    FOR EACH ROW EXECUTE FUNCTION public.prevent_mutation();
