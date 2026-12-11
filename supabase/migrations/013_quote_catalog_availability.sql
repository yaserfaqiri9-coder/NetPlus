-- Enforce product/currency and linked-provider availability on new checkouts.
-- Replays of exact previously accepted orders are returned before current catalog checks.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

CREATE OR REPLACE FUNCTION public.place_order_quoted_v2(
    p_product_id text, p_recipient_id text, p_notes text, p_idempotency_key text,
    p_expected_currency text, p_expected_price_minor bigint, p_custom_amount_minor bigint DEFAULT NULL
) RETURNS public.orders
LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE
    v_uid uuid := auth.uid();
    v_recipient text := pg_catalog.btrim(p_recipient_id);
    v_notes text := pg_catalog.btrim(COALESCE(p_notes,''));
    v_key text := p_idempotency_key;
    v_accepted_custom bigint;
    v_existing public.orders%ROWTYPE;
    v_created public.orders%ROWTYPE;
    v_wallet public.wallets%ROWTYPE;
    v_product public.products%ROWTYPE;
    v_game public.games%ROWTYPE;
    v_price bigint;
    v_listed_price bigint;
    v_provider_active boolean;
BEGIN
    IF NOT public.arianagame_has_live_session() THEN
        RAISE EXCEPTION 'Session expired' USING ERRCODE='42501';
    END IF;
    IF p_product_id IS NULL OR pg_catalog.length(p_product_id) NOT BETWEEN 1 AND 128
        OR v_recipient IS NULL OR pg_catalog.length(v_recipient) NOT BETWEEN 4 AND 128
        OR pg_catalog.length(v_notes)>2000 OR v_key IS NULL OR v_key !~ '^[A-Za-z0-9._:-]{1,128}$'
        OR p_expected_currency IS NULL OR p_expected_currency NOT IN ('AFN','USD','TOMAN')
        OR p_expected_price_minor IS NULL OR p_expected_price_minor<=0
        OR (p_custom_amount_minor IS NOT NULL AND p_custom_amount_minor<=0) THEN
        RAISE EXCEPTION 'ORDER_INVALID_REQUEST' USING ERRCODE='22023';
    END IF;

    -- Serialize concurrent retries with the same idempotency key before inspecting the receipt.
    PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(v_key,27161));
    IF NOT public.arianagame_has_live_session() THEN
        RAISE EXCEPTION 'Session expired' USING ERRCODE='42501';
    END IF;
    SELECT o.* INTO v_existing FROM public.orders o WHERE o.idempotency_key=v_key;
    IF FOUND THEN
        SELECT q.custom_amount_minor INTO v_accepted_custom
          FROM arianagame_private.order_quote_bindings q WHERE q.order_id=v_existing.id;
        IF NOT FOUND OR v_existing.user_id IS DISTINCT FROM v_uid
            OR v_existing.product_id IS DISTINCT FROM p_product_id
            OR v_existing.recipient_id IS DISTINCT FROM v_recipient
            OR v_existing.notes IS DISTINCT FROM v_notes
            OR v_existing.currency IS DISTINCT FROM p_expected_currency
            OR v_existing.price_minor IS DISTINCT FROM p_expected_price_minor
            OR v_accepted_custom IS DISTINCT FROM p_custom_amount_minor THEN
            RAISE EXCEPTION 'ORDER_RETRY_MISMATCH' USING ERRCODE='PT409';
        END IF;
        RETURN v_existing;
    END IF;

    -- Keep wallet/currency and the catalog records stable through the private
    -- order implementation and ledger write; catalog updates must wait to commit.
    SELECT w.* INTO v_wallet FROM public.wallets w WHERE w.user_id=v_uid FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'ORDER_WALLET_MISSING' USING ERRCODE='22023'; END IF;
    SELECT p.* INTO v_product FROM public.products p WHERE p.id=p_product_id FOR SHARE;
    IF NOT FOUND OR v_product.is_active IS NOT TRUE THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;
    SELECT g.* INTO v_game FROM public.games g WHERE g.id=v_product.game_id FOR SHARE;
    IF NOT FOUND OR v_game.is_active IS NOT TRUE OR v_wallet.currency IS DISTINCT FROM p_expected_currency THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;
    -- Zero means unavailable in the wallet currency, including mobile custom
    -- orders. A custom amount determines the debit, not product availability.
    v_listed_price:=CASE v_wallet.currency WHEN 'AFN' THEN v_product.price_afn
         WHEN 'USD' THEN v_product.price_usd_minor WHEN 'TOMAN' THEN v_product.price_toman END;
    IF v_listed_price IS NULL OR v_listed_price<=0 THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;
    -- Linked providers must still be sellable. NULL remains valid for genuine
    -- all-network recharge products; it is not equivalent to an inactive provider.
    IF v_game.service_type='internet_package' AND v_product.provider_id IS NULL THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;
    IF v_product.provider_id IS NOT NULL THEN
        SELECT t.is_active INTO v_provider_active FROM public.telecom_providers t
            WHERE t.id=v_product.provider_id FOR SHARE;
        IF NOT FOUND OR v_provider_active IS NOT TRUE THEN
            RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
        END IF;
    END IF;
    IF p_custom_amount_minor IS NOT NULL THEN
        IF v_game.service_type IS DISTINCT FROM 'mobile_recharge' THEN
            RAISE EXCEPTION 'ORDER_INVALID_REQUEST' USING ERRCODE='22023';
        END IF;
        v_price:=p_custom_amount_minor;
    ELSE
        v_price:=v_listed_price;
    END IF;
    IF v_price IS DISTINCT FROM p_expected_price_minor THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;

    IF NOT public.arianagame_has_live_session() THEN
        RAISE EXCEPTION 'Session expired' USING ERRCODE='42501';
    END IF;
    v_created:=arianagame_private.place_order_atomic(p_product_id,v_recipient,v_notes,v_key,p_custom_amount_minor);
    -- Defense in depth: rollback ledger/order/notification if a future private implementation
    -- returns an order different from the one requested and approved.
    IF v_created.id IS NULL OR v_created.user_id IS DISTINCT FROM v_uid
      OR v_created.product_id IS DISTINCT FROM p_product_id OR v_created.idempotency_key IS DISTINCT FROM v_key
      OR v_created.price_minor IS DISTINCT FROM p_expected_price_minor
      OR v_created.currency IS DISTINCT FROM p_expected_currency THEN
        RAISE EXCEPTION 'ORDER_PRICE_CHANGED' USING ERRCODE='PT409';
    END IF;
    INSERT INTO arianagame_private.order_quote_bindings(order_id,custom_amount_minor)
      VALUES(v_created.id,p_custom_amount_minor);
    RETURN v_created;
END $$;

REVOKE ALL ON FUNCTION public.place_order_quoted_v2(text,text,text,text,text,bigint,bigint)
    FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION public.place_order_quoted_v2(text,text,text,text,text,bigint,bigint) TO authenticated;
NOTIFY pgrst,'reload schema';
COMMIT;
