-- Legacy domestic SMS and voice retain their identifiers and service types.
-- Validate the same operator, validity, parent and pricing rules as internet packages.
-- No catalog rows or sale flags are changed by this migration.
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
        SELECT g.is_active AND c.is_active, CASE WHEN g.service_type='other_service' AND g.id IN ('svc_jn_sms','svc_jn_voice')
                 THEN 'internet_package' ELSE g.service_type END INTO parent_active, parent_type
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
COMMIT;
