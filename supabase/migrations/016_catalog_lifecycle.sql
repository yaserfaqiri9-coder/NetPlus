-- Safe catalog retirement and bounded commercial artwork. No sale or price backfill.
BEGIN;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '25s';

-- Do not let authenticated clients (including managers) cascade-delete history.
-- Daily work uses normal protected UPDATE; preserve all identities and order snapshots.
REVOKE DELETE, TRUNCATE ON public.categories, public.games, public.telecom_providers,
    public.products, public.banners FROM PUBLIC, anon, authenticated;

-- Revoke before reactivation; a retired category must not silently reopen sales.
CREATE FUNCTION public.netplus_retire_category_children() RETURNS trigger
LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
    UPDATE public.games AS g SET is_active = false
      WHERE g.category_id = NEW.id AND g.is_active;
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.netplus_retire_category_children() FROM PUBLIC, anon, authenticated, service_role;
CREATE TRIGGER netplus_retire_category_children AFTER UPDATE OF is_active ON public.categories
    FOR EACH ROW WHEN (OLD.is_active AND NOT NEW.is_active)
    EXECUTE FUNCTION public.netplus_retire_category_children();

CREATE FUNCTION public.netplus_retire_service_children() RETURNS trigger
LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
    UPDATE public.products AS p SET is_active = false, catalog_visible = false
      WHERE p.game_id = NEW.id AND (p.is_active OR p.catalog_visible);
    UPDATE public.banners AS b SET is_active = false
      WHERE b.target_game_id = NEW.id AND b.is_active;
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.netplus_retire_service_children() FROM PUBLIC, anon, authenticated, service_role;
CREATE TRIGGER netplus_retire_service_children AFTER UPDATE OF is_active ON public.games
    FOR EACH ROW WHEN (OLD.is_active AND NOT NEW.is_active)
    EXECUTE FUNCTION public.netplus_retire_service_children();

CREATE FUNCTION public.netplus_retire_provider_children() RETURNS trigger
LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
    UPDATE public.products AS p SET is_active = false, catalog_visible = false
      WHERE p.provider_id = NEW.id AND (p.is_active OR p.catalog_visible);
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.netplus_retire_provider_children() FROM PUBLIC, anon, authenticated, service_role;
CREATE TRIGGER netplus_retire_provider_children AFTER UPDATE OF is_active ON public.telecom_providers
    FOR EACH ROW WHEN (OLD.is_active AND NOT NEW.is_active)
    EXECUTE FUNCTION public.netplus_retire_provider_children();

CREATE FUNCTION public.netplus_validate_catalog_change() RETURNS trigger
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
        IF parent_active IS DISTINCT FROM TRUE OR LEAST(NEW.price_afn, NEW.price_usd_minor, NEW.price_toman) <= 0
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
CREATE TRIGGER netplus_validate_game BEFORE INSERT OR UPDATE ON public.games
    FOR EACH ROW EXECUTE FUNCTION public.netplus_validate_catalog_change();
CREATE TRIGGER netplus_validate_product BEFORE INSERT OR UPDATE ON public.products
    FOR EACH ROW EXECUTE FUNCTION public.netplus_validate_catalog_change();
CREATE TRIGGER netplus_validate_banner BEFORE INSERT OR UPDATE ON public.banners
    FOR EACH ROW EXECUTE FUNCTION public.netplus_validate_catalog_change();

-- Append to the finance/audit history already visible to the verified manager.
-- Source the actor from the live authenticated claim, never from the request row.
CREATE FUNCTION public.netplus_audit_catalog_change() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE
    actor uuid := auth.uid();
    before_row jsonb;
    after_row jsonb := pg_catalog.to_jsonb(NEW);
    audit_action text;
    audit_details jsonb;
BEGIN
    IF actor IS NULL THEN RETURN NEW; END IF;
    IF NOT public.is_admin() THEN RAISE EXCEPTION 'Administrator verification required' USING ERRCODE='42501'; END IF;
    IF TG_OP = 'UPDATE' THEN
        before_row := pg_catalog.to_jsonb(OLD);
        IF before_row = after_row THEN RETURN NEW; END IF;
    END IF;
    audit_action := CASE WHEN TG_OP = 'INSERT' THEN 'CATALOG_ADD'
        WHEN (before_row->>'is_active' = 'true' OR before_row->>'catalog_visible' = 'true')
          AND after_row->>'is_active' = 'false'
          AND COALESCE(after_row->>'catalog_visible', 'false') = 'false' THEN 'CATALOG_RETIRE'
        ELSE 'CATALOG_EDIT' END;
    audit_details := pg_catalog.jsonb_build_object(
        'نام', COALESCE(after_row->>'title', after_row->>'persian_name', after_row->>'name'),
        'نمایش قبلی', before_row->'catalog_visible', 'نمایش تازه', after_row->'catalog_visible',
        'فعال قبلی', before_row->'is_active', 'فعال تازه', after_row->'is_active'
    );
    IF TG_TABLE_NAME = 'products' THEN
        audit_details := audit_details || pg_catalog.jsonb_build_object(
            'AFN', pg_catalog.jsonb_build_array(before_row->'price_afn', after_row->'price_afn'),
            'USD cents', pg_catalog.jsonb_build_array(before_row->'price_usd_minor', after_row->'price_usd_minor'),
            'TOMAN', pg_catalog.jsonb_build_array(before_row->'price_toman', after_row->'price_toman')
        );
    END IF;
    INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
        VALUES (actor,audit_action,TG_TABLE_NAME,NEW.id,pg_catalog.jsonb_strip_nulls(audit_details)::text);
    RETURN NEW;
END;
$$;
REVOKE ALL ON FUNCTION public.netplus_audit_catalog_change() FROM PUBLIC, anon, authenticated, service_role;

DO $$
DECLARE table_name text;
BEGIN
    FOREACH table_name IN ARRAY ARRAY['categories','games','telecom_providers','products','banners'] LOOP
        EXECUTE pg_catalog.format(
            'CREATE TRIGGER netplus_audit_catalog AFTER INSERT OR UPDATE ON public.%I
                FOR EACH ROW EXECUTE FUNCTION public.netplus_audit_catalog_change()', table_name);
    END LOOP;
END;
$$;

-- Public by design: store artwork only, NEVER payment documents or receipts.
-- Do not reuse a pre-existing bucket that doesn't match the fixed limits.
INSERT INTO storage.buckets (id,name,public,file_size_limit,allowed_mime_types)
    VALUES ('catalog-media','catalog-media',true,768000,ARRAY['image/jpeg']);
CREATE POLICY netplus_catalog_media_upload ON storage.objects FOR INSERT TO authenticated
    WITH CHECK (bucket_id = 'catalog-media' AND name ~ '^np_media_[a-f0-9]{32}\.jpg$' AND public.is_admin());

NOTIFY pgrst, 'reload schema';
COMMIT;
