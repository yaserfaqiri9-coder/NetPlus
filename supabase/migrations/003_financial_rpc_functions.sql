-- 003_financial_rpc_functions.sql
-- Atomic SECURITY DEFINER PostgreSQL RPC functions with SELECT ... FOR UPDATE row locking,
-- idempotency keys, exact integer arithmetic, and immutable ledger/audit entries.

-- 1. Automatic Profile & Wallet provisioning on Supabase Auth user signup
CREATE OR REPLACE FUNCTION public.handle_new_user()
RETURNS TRIGGER
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_currency TEXT;
    v_full_name TEXT;
    v_phone TEXT;
BEGIN
    v_currency := UPPER(COALESCE(NEW.raw_user_meta_data->>'currency', 'AFN'));
    IF v_currency NOT IN ('AFN', 'USD', 'TOMAN') THEN
        v_currency := 'AFN';
    END IF;
    v_full_name := COALESCE(NULLIF(TRIM(NEW.raw_user_meta_data->>'full_name'), ''), 'کاربر جدید');
    v_phone := COALESCE(NEW.raw_user_meta_data->>'phone', '');

    INSERT INTO public.profiles (id, full_name, phone, email, role, currency, is_active)
    VALUES (NEW.id, v_full_name, v_phone, COALESCE(NEW.email, ''), 'customer', v_currency, TRUE)
    ON CONFLICT (id) DO NOTHING;

    INSERT INTO public.wallets (user_id, currency, balance_minor)
    VALUES (NEW.id, v_currency, 0)
    ON CONFLICT (user_id) DO NOTHING;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS on_auth_user_created ON auth.users;
CREATE TRIGGER on_auth_user_created
    AFTER INSERT ON auth.users
    FOR EACH ROW EXECUTE FUNCTION public.handle_new_user();

-- 2. Initial Currency Lock (Allowed only when wallet balance is 0 and no ledger/order history exists)
CREATE OR REPLACE FUNCTION public.select_initial_currency(p_currency TEXT)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_curr TEXT := UPPER(TRIM(p_currency));
    v_wallet public.wallets%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;
    IF v_curr NOT IN ('AFN', 'USD', 'TOMAN') THEN
        RAISE EXCEPTION 'Unsupported currency: %', p_currency;
    END IF;

    SELECT * INTO v_wallet FROM public.wallets WHERE user_id = v_uid FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'Wallet not found';
    END IF;

    IF v_wallet.balance_minor <> 0
       OR EXISTS (SELECT 1 FROM public.ledger_transactions WHERE user_id = v_uid)
       OR EXISTS (SELECT 1 FROM public.orders WHERE user_id = v_uid) THEN
        RAISE EXCEPTION 'Currency cannot be changed after financial activity';
    END IF;

    UPDATE public.profiles SET currency = v_curr, updated_at = NOW() WHERE id = v_uid;
    UPDATE public.wallets SET currency = v_curr, updated_at = NOW() WHERE id = v_wallet.id;
END;
$$;

-- 3. Atomic Customer Order Placement
CREATE OR REPLACE FUNCTION public.place_order_atomic(
    p_product_id TEXT,
    p_recipient_id TEXT,
    p_notes TEXT,
    p_idempotency_key TEXT,
    p_custom_amount_minor BIGINT DEFAULT NULL
)
RETURNS public.orders
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_uid UUID := auth.uid();
    v_existing public.orders%ROWTYPE;
    v_profile public.profiles%ROWTYPE;
    v_wallet public.wallets%ROWTYPE;
    v_product public.products%ROWTYPE;
    v_game public.games%ROWTYPE;
    v_price_minor BIGINT;
    v_new_balance BIGINT;
    v_order_number TEXT;
    v_package_label TEXT;
    v_created public.orders%ROWTYPE;
BEGIN
    IF v_uid IS NULL THEN
        RAISE EXCEPTION 'Authentication required';
    END IF;

    IF TRIM(COALESCE(p_idempotency_key, '')) = '' THEN
        RAISE EXCEPTION 'Idempotency key is required';
    END IF;

    IF LENGTH(TRIM(COALESCE(p_recipient_id, ''))) < 4 THEN
        RAISE EXCEPTION 'شناسه بازیکن یا شماره موبایل معتبر وارد کنید';
    END IF;

    -- Idempotency short-circuit
    SELECT * INTO v_existing FROM public.orders WHERE idempotency_key = p_idempotency_key;
    IF FOUND THEN
        IF v_existing.user_id <> v_uid THEN
            RAISE EXCEPTION 'Idempotency key conflict';
        END IF;
        RETURN v_existing;
    END IF;

    SELECT * INTO v_profile FROM public.profiles WHERE id = v_uid;
    IF NOT FOUND OR NOT v_profile.is_active THEN
        RAISE EXCEPTION 'حساب کاربری غیرفعال است';
    END IF;

    SELECT * INTO v_product FROM public.products WHERE id = p_product_id AND is_active = TRUE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'محصول مورد نظر فعال نیست یا یافت نشد';
    END IF;

    SELECT * INTO v_game FROM public.games WHERE id = v_product.game_id;
    IF NOT FOUND OR NOT v_game.is_active THEN
        RAISE EXCEPTION 'سرویس مورد نظر غیرفعال است';
    END IF;

    -- Lock wallet row before checking balance
    SELECT * INTO v_wallet FROM public.wallets WHERE user_id = v_uid FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'کیف پول یافت نشد';
    END IF;

    -- Determine authoritative server-side price in user wallet currency
    IF p_custom_amount_minor IS NOT NULL AND v_game.service_type = 'mobile_recharge' THEN
        IF p_custom_amount_minor <= 0 THEN
            RAISE EXCEPTION 'مبلغ شارژ باید بزرگتر از صفر باشد';
        END IF;
        v_price_minor := p_custom_amount_minor;
    ELSE
        v_price_minor := CASE v_wallet.currency
            WHEN 'AFN' THEN v_product.price_afn
            WHEN 'USD' THEN v_product.price_usd_minor
            WHEN 'TOMAN' THEN v_product.price_toman
        END;
    END IF;

    IF v_price_minor <= 0 THEN
        RAISE EXCEPTION 'قیمت معتبر برای ارز حساب تعریف نشده است';
    END IF;

    IF v_wallet.balance_minor < v_price_minor THEN
        RAISE EXCEPTION 'موجودی حساب برای ثبت این سفارش کافی نیست';
    END IF;

    v_new_balance := v_wallet.balance_minor - v_price_minor;
    v_order_number := 'AG' || (100000 + FLOOR(RANDOM() * 899999)::INT)::TEXT;
    v_package_label := CASE
        WHEN v_game.service_type = 'game_topup' THEN v_product.amount_label || ' - ' || v_game.name
        ELSE v_product.title
    END;

    UPDATE public.wallets
    SET balance_minor = v_new_balance, updated_at = NOW()
    WHERE id = v_wallet.id;

    INSERT INTO public.orders (
        order_number, user_id, product_id, product_title, package_label,
        service_type, recipient_id, notes, currency, price_minor,
        status, rejection_reason, idempotency_key, image_key
    ) VALUES (
        v_order_number, v_uid, v_product.id, v_game.name, v_package_label,
        v_game.service_type, TRIM(p_recipient_id), TRIM(COALESCE(p_notes, '')),
        v_wallet.currency, v_price_minor,
        'processing', NULL, p_idempotency_key, v_game.image_key
    ) RETURNING * INTO v_created;

    INSERT INTO public.order_status_history (order_id, from_status, to_status, note, changed_by)
    VALUES (v_created.id, NULL, 'processing', 'سفارش ثبت شد و مبلغ از کیف پول کسر گردید.', v_profile.full_name);

    INSERT INTO public.ledger_transactions (
        user_id, wallet_id, type, direction, currency, amount_minor,
        balance_before_minor, balance_after_minor, reference_id, description,
        created_by, idempotency_key
    ) VALUES (
        v_uid, v_wallet.id, 'order_debit', 'debit', v_wallet.currency, v_price_minor,
        v_wallet.balance_minor, v_new_balance, v_created.order_number,
        'خرید ' || v_package_label, v_uid::TEXT, 'debit:' || p_idempotency_key
    );

    INSERT INTO public.notifications (user_id, title, body, type, related_order_id)
    VALUES (
        v_uid,
        'سفارش #' || v_created.order_number || ' ثبت شد',
        'سفارش ' || v_package_label || ' در حال پردازش است.',
        'order',
        v_created.id
    );

    RETURN v_created;
END;
$$;

-- 4. Atomic Admin Manual Wallet Balance Adjustment
CREATE OR REPLACE FUNCTION public.admin_adjust_wallet_balance(
    p_target_user_id UUID,
    p_amount_minor BIGINT,
    p_is_credit BOOLEAN,
    p_payment_reference TEXT,
    p_notes TEXT,
    p_idempotency_key TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_admin_id UUID := auth.uid();
    v_wallet public.wallets%ROWTYPE;
    v_new_balance BIGINT;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Admin privileges required';
    END IF;
    IF p_amount_minor <= 0 THEN
        RAISE EXCEPTION 'مبلغ باید بزرگتر از صفر باشد';
    END IF;
    IF EXISTS (SELECT 1 FROM public.ledger_transactions WHERE idempotency_key = p_idempotency_key) THEN
        RETURN;
    END IF;

    SELECT * INTO v_wallet FROM public.wallets WHERE user_id = p_target_user_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'کیف پول مشتری یافت نشد';
    END IF;

    IF p_is_credit THEN
        v_new_balance := v_wallet.balance_minor + p_amount_minor;
    ELSE
        IF v_wallet.balance_minor < p_amount_minor THEN
            RAISE EXCEPTION 'موجودی مشتری برای کسر کافی نیست';
        END IF;
        v_new_balance := v_wallet.balance_minor - p_amount_minor;
    END IF;

    UPDATE public.wallets SET balance_minor = v_new_balance, updated_at = NOW() WHERE id = v_wallet.id;

    INSERT INTO public.ledger_transactions (
        user_id, wallet_id, type, direction, currency, amount_minor,
        balance_before_minor, balance_after_minor, reference_id, description,
        created_by, idempotency_key
    ) VALUES (
        p_target_user_id, v_wallet.id,
        CASE WHEN p_is_credit THEN 'manual_deposit' ELSE 'admin_adjustment' END,
        CASE WHEN p_is_credit THEN 'credit' ELSE 'debit' END,
        v_wallet.currency, p_amount_minor,
        v_wallet.balance_minor, v_new_balance,
        COALESCE(NULLIF(TRIM(p_payment_reference), ''), 'ADMIN'),
        COALESCE(NULLIF(TRIM(p_notes), ''), 'تعدیل دستی توسط مدیر'),
        v_admin_id::TEXT, p_idempotency_key
    );

    INSERT INTO public.audit_logs (actor_id, action, target_type, target_id, details)
    VALUES (
        v_admin_id,
        CASE WHEN p_is_credit THEN 'MANUAL_CREDIT' ELSE 'MANUAL_DEBIT' END,
        'wallet',
        v_wallet.id::TEXT,
        'amount=' || p_amount_minor || ' ' || v_wallet.currency || ' ref=' || COALESCE(p_payment_reference, '')
    );

    INSERT INTO public.notifications (user_id, title, body, type)
    VALUES (
        p_target_user_id,
        CASE WHEN p_is_credit THEN 'حساب شما شارژ شد' ELSE 'تعدیل موجودی حساب' END,
        COALESCE(NULLIF(TRIM(p_notes), ''), 'موجودی کیف پول شما توسط مدیریت به‌روزرسانی شد.'),
        'wallet'
    );
END;
$$;

-- 5. Atomic Admin Deposit Request Review (Approve or Reject)
CREATE OR REPLACE FUNCTION public.admin_review_deposit_request(
    p_deposit_id UUID,
    p_approve BOOLEAN,
    p_admin_note TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_admin_id UUID := auth.uid();
    v_dep public.deposit_requests%ROWTYPE;
    v_wallet public.wallets%ROWTYPE;
    v_new_balance BIGINT;
    v_idem TEXT;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Admin privileges required';
    END IF;

    SELECT * INTO v_dep FROM public.deposit_requests WHERE id = p_deposit_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'درخواست شارژ یافت نشد';
    END IF;
    IF v_dep.status <> 'pending' THEN
        RAISE EXCEPTION 'این درخواست قبلاً بررسی شده است';
    END IF;

    IF p_approve THEN
        v_idem := 'deposit_approve:' || p_deposit_id::TEXT;
        IF NOT EXISTS (SELECT 1 FROM public.ledger_transactions WHERE idempotency_key = v_idem) THEN
            SELECT * INTO v_wallet FROM public.wallets WHERE user_id = v_dep.user_id FOR UPDATE;
            IF NOT FOUND THEN
                RAISE EXCEPTION 'کیف پول مشتری یافت نشد';
            END IF;
            v_new_balance := v_wallet.balance_minor + v_dep.amount_minor;
            UPDATE public.wallets SET balance_minor = v_new_balance, updated_at = NOW() WHERE id = v_wallet.id;

            INSERT INTO public.ledger_transactions (
                user_id, wallet_id, type, direction, currency, amount_minor,
                balance_before_minor, balance_after_minor, reference_id, description,
                created_by, idempotency_key
            ) VALUES (
                v_dep.user_id, v_wallet.id, 'manual_deposit', 'credit', v_wallet.currency, v_dep.amount_minor,
                v_wallet.balance_minor, v_new_balance, v_dep.payment_reference,
                'تایید درخواست شارژ (' || v_dep.payment_reference || ')',
                v_admin_id::TEXT, v_idem
            );
        END IF;

        UPDATE public.deposit_requests
        SET status = 'approved', reviewed_by = v_admin_id, admin_note = p_admin_note, reviewed_at = NOW()
        WHERE id = p_deposit_id;

        INSERT INTO public.notifications (user_id, title, body, type)
        VALUES (v_dep.user_id, 'درخواست شارژ تایید شد', 'درخواست شارژ با مرجع ' || v_dep.payment_reference || ' به حساب شما اضافه شد.', 'wallet');
    ELSE
        UPDATE public.deposit_requests
        SET status = 'rejected', reviewed_by = v_admin_id, admin_note = p_admin_note, reviewed_at = NOW()
        WHERE id = p_deposit_id;

        INSERT INTO public.notifications (user_id, title, body, type)
        VALUES (v_dep.user_id, 'درخواست شارژ رد شد', COALESCE(NULLIF(TRIM(p_admin_note), ''), 'درخواست شارژ تایید نشد.'), 'wallet');
    END IF;

    INSERT INTO public.audit_logs (actor_id, action, target_type, target_id, details)
    VALUES (
        v_admin_id,
        CASE WHEN p_approve THEN 'APPROVE_DEPOSIT' ELSE 'REJECT_DEPOSIT' END,
        'deposit_request',
        p_deposit_id::TEXT,
        COALESCE(p_admin_note, '')
    );
END;
$$;

-- 6. Atomic Admin Order Fulfillment / Cancellation with Single-Refund Protection
CREATE OR REPLACE FUNCTION public.admin_update_order_status(
    p_order_id UUID,
    p_new_status TEXT,
    p_note TEXT
)
RETURNS VOID
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public
AS $$
DECLARE
    v_admin_id UUID := auth.uid();
    v_admin_name TEXT;
    v_order public.orders%ROWTYPE;
    v_wallet public.wallets%ROWTYPE;
    v_new_balance BIGINT;
    v_refund_idem TEXT;
BEGIN
    IF NOT public.is_admin() THEN
        RAISE EXCEPTION 'Admin privileges required';
    END IF;
    IF p_new_status NOT IN ('pending', 'processing', 'completed', 'cancelled') THEN
        RAISE EXCEPTION 'وضعیت نامعتبر است';
    END IF;

    SELECT full_name INTO v_admin_name FROM public.profiles WHERE id = v_admin_id;
    SELECT * INTO v_order FROM public.orders WHERE id = p_order_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'سفارش یافت نشد';
    END IF;

    IF v_order.status IN ('completed', 'cancelled') THEN
        RAISE EXCEPTION 'سفارش نهایی شده قابل تغییر نیست';
    END IF;
    IF v_order.status = p_new_status THEN
        RETURN;
    END IF;

    UPDATE public.orders
    SET status = p_new_status,
        rejection_reason = CASE WHEN p_new_status = 'cancelled' THEN p_note ELSE rejection_reason END,
        updated_at = NOW()
    WHERE id = p_order_id;

    INSERT INTO public.order_status_history (order_id, from_status, to_status, note, changed_by)
    VALUES (p_order_id, v_order.status, p_new_status, p_note, COALESCE(v_admin_name, 'مدیر سیستم'));

    -- Single atomic refund on cancellation
    IF p_new_status = 'cancelled' THEN
        v_refund_idem := 'refund:' || p_order_id::TEXT;
        IF NOT EXISTS (SELECT 1 FROM public.ledger_transactions WHERE idempotency_key = v_refund_idem) THEN
            SELECT * INTO v_wallet FROM public.wallets WHERE user_id = v_order.user_id FOR UPDATE;
            IF FOUND THEN
                v_new_balance := v_wallet.balance_minor + v_order.price_minor;
                UPDATE public.wallets SET balance_minor = v_new_balance, updated_at = NOW() WHERE id = v_wallet.id;

                INSERT INTO public.ledger_transactions (
                    user_id, wallet_id, type, direction, currency, amount_minor,
                    balance_before_minor, balance_after_minor, reference_id, description,
                    created_by, idempotency_key
                ) VALUES (
                    v_order.user_id, v_wallet.id, 'order_refund', 'credit', v_order.currency, v_order.price_minor,
                    v_wallet.balance_minor, v_new_balance, v_order.order_number,
                    'برگشت وجه سفارش #' || v_order.order_number,
                    v_admin_id::TEXT, v_refund_idem
                );
            END IF;
        END IF;
    END IF;

    INSERT INTO public.audit_logs (actor_id, action, target_type, target_id, details)
    VALUES (v_admin_id, 'ORDER_STATUS_' || UPPER(p_new_status), 'order', p_order_id::TEXT, COALESCE(p_note, ''));

    INSERT INTO public.notifications (user_id, title, body, type, related_order_id)
    VALUES (
        v_order.user_id,
        CASE
            WHEN p_new_status = 'completed' THEN 'سفارش #' || v_order.order_number || ' تکمیل شد'
            WHEN p_new_status = 'cancelled' THEN 'سفارش #' || v_order.order_number || ' لغو و وجه برگشت داده شد'
            ELSE 'به‌روزرسانی سفارش #' || v_order.order_number
        END,
        COALESCE(NULLIF(TRIM(p_note), ''), v_order.package_label),
        'order',
        p_order_id
    );
END;
$$;
