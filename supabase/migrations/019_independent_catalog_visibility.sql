BEGIN;
SET LOCAL lock_timeout='3s';
LOCK TABLE public.products IN SHARE ROW EXCLUSIVE MODE;
CREATE OR REPLACE FUNCTION public.netplus_validate_catalog_change() RETURNS trigger
LANGUAGE plpgsql SET search_path='' AS $$
DECLARE parent_active boolean; parent_type text; operator_active boolean;
BEGIN
    IF TG_TABLE_NAME = 'games' AND NEW.is_active THEN
        SELECT c.is_active INTO parent_active FROM public.categories c
            WHERE c.id = NEW.category_id FOR SHARE;
        IF parent_active IS DISTINCT FROM TRUE THEN RAISE EXCEPTION 'Active category required'; END IF;
    ELSIF TG_TABLE_NAME = 'products' AND NEW.is_active THEN
        SELECT g.is_active AND c.is_active, g.service_type INTO parent_active, parent_type
            FROM public.games g JOIN public.categories c ON c.id = g.category_id
            WHERE g.id = NEW.game_id FOR SHARE OF g,c;
        IF parent_active IS DISTINCT FROM TRUE OR GREATEST(NEW.price_afn, NEW.price_usd_minor, NEW.price_toman) <= 0
            OR (parent_type <> 'mobile_recharge' AND btrim(NEW.amount_label) = '')
            OR (parent_type = 'internet_package' AND
                (NEW.provider_id IS NULL OR COALESCE(btrim(NEW.validity_label), '') = ''))
            OR (parent_type NOT IN ('internet_package', 'mobile_recharge') AND NEW.provider_id IS NOT NULL)
        THEN RAISE EXCEPTION 'Approved prices and complete package terms required'; END IF;
        IF NEW.provider_id IS NOT NULL THEN
            SELECT p.is_active INTO operator_active FROM public.telecom_providers p
                WHERE p.id = NEW.provider_id FOR SHARE;
            IF operator_active IS DISTINCT FROM TRUE THEN RAISE EXCEPTION 'Active operator required'; END IF;
        END IF;
    ELSIF TG_TABLE_NAME = 'banners' AND NEW.is_active THEN
        SELECT g.is_active INTO parent_active FROM public.games g
            WHERE g.id = NEW.target_game_id FOR SHARE;
        IF parent_active IS DISTINCT FROM TRUE OR btrim(NEW.image_key) = ''
        THEN RAISE EXCEPTION 'Active destination and banner artwork required'; END IF;
    END IF;
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.netplus_validate_catalog_change() FROM PUBLIC, anon, authenticated, service_role;

-- Existing active packages were visible under the old rule. Preserve their audience once.
DO $$ BEGIN
 IF to_regprocedure('arianagame_private.require_visible_order_product()') IS NULL THEN
  UPDATE public.products SET catalog_visible=true WHERE is_active AND NOT catalog_visible;
 END IF;
END $$;
ALTER POLICY products_select_auth ON public.products USING
 (auth.role()='authenticated' AND ((is_active AND catalog_visible) OR public.is_admin()));
CREATE OR REPLACE FUNCTION arianagame_private.require_visible_order_product()
RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
DECLARE bound_operator text; expected_operator text; note_operator text;
BEGIN
 PERFORM 1 FROM public.products WHERE id=NEW.product_id AND catalog_visible AND is_active FOR SHARE;
 IF NOT FOUND THEN
  RAISE EXCEPTION 'ORDER_PRODUCT_UNAVAILABLE' USING ERRCODE='PT409';
 END IF;
 IF NEW.service_type IN ('internet_package','mobile_recharge') THEN
  SELECT upper(t.code) INTO bound_operator FROM public.products p
   JOIN public.telecom_providers t ON t.id=p.provider_id AND t.is_active WHERE p.id=NEW.product_id;
  expected_operator := CASE
    WHEN NEW.recipient_id ~ '^\+93(70|711)' THEN 'AWCC'
    WHEN NEW.recipient_id ~ '^\+93(79|72[89])' THEN 'ROSHAN'
    WHEN NEW.recipient_id ~ '^\+93(78|730)' THEN 'ETISALAT'
    WHEN NEW.recipient_id ~ '^\+93(77|76[4567])' THEN 'ATOMA'
    WHEN NEW.recipient_id ~ '^\+9375' THEN 'AFGHAN_TELECOM'
    WHEN NEW.recipient_id ~ '^\+9374[4789]' THEN 'SALAAM'
  END;
  IF bound_operator IS NULL AND NEW.service_type='mobile_recharge' THEN
   note_operator := upper(substring(NEW.notes from '^شبکه: ([A-Za-z0-9_-]+)'));
   SELECT upper(code) INTO bound_operator FROM public.telecom_providers
    WHERE is_active AND upper(code)=coalesce(note_operator,expected_operator);
  END IF;
  IF bound_operator IS NULL OR (expected_operator IS NOT NULL AND
       (CASE bound_operator WHEN 'MTN' THEN 'ATOMA' ELSE bound_operator END) <> expected_operator) THEN
   RAISE EXCEPTION 'ORDER_NETWORK_MISMATCH' USING ERRCODE='PT409';
  END IF;
 END IF;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION arianagame_private.require_visible_order_product() FROM PUBLIC;
CREATE OR REPLACE TRIGGER require_visible_order_product BEFORE INSERT ON public.orders
 FOR EACH ROW EXECUTE FUNCTION arianagame_private.require_visible_order_product();
COMMIT;
