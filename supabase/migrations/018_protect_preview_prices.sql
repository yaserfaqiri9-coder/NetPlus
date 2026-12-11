BEGIN;
SET LOCAL lock_timeout = '3s';
SET LOCAL statement_timeout = '25s';

-- Direct REST and Realtime reads must never return draft amounts to customers.
-- The existing manager policy and restrictive live-session policy remain in force.
ALTER POLICY products_select_auth ON public.products
    USING (auth.role() = 'authenticated' AND (is_active OR public.is_admin()));

-- Only the preview projection needs elevated access. Never expose the raw row
-- or automatically include future columns in this function.
CREATE FUNCTION arianagame_private.catalog_previews()
RETURNS TABLE (id text, game_id text, provider_id text, title text, subtitle text,
    tab_group text, amount_label text, validity_label text, description text,
    price_afn bigint, price_usd_minor bigint, price_toman bigint, is_active boolean,
    sort_order integer, catalog_visible boolean, image_key text)
LANGUAGE sql STABLE SECURITY DEFINER SET search_path = ''
AS $$
    SELECT p.id,p.game_id,p.provider_id,p.title,p.subtitle,p.tab_group,p.amount_label,
           p.validity_label,p.description,0::bigint,0::bigint,0::bigint,false,
           p.sort_order,true,p.image_key
    FROM public.products p
    WHERE NOT p.is_active AND p.catalog_visible
      AND public.arianagame_has_live_session() AND NOT public.is_admin()
$$;
REVOKE ALL ON FUNCTION arianagame_private.catalog_previews() FROM PUBLIC, anon, authenticated, service_role;
GRANT EXECUTE ON FUNCTION arianagame_private.catalog_previews() TO authenticated;

CREATE VIEW public.catalog_products WITH (security_invoker=true, security_barrier=true) AS
    SELECT id,game_id,provider_id,title,subtitle,tab_group,amount_label,validity_label,
           description,price_afn,price_usd_minor,price_toman,is_active,sort_order,
           catalog_visible,image_key
    FROM public.products
    UNION ALL SELECT * FROM arianagame_private.catalog_previews();
REVOKE ALL ON public.catalog_products FROM PUBLIC, anon, authenticated, service_role;
GRANT SELECT ON public.catalog_products TO authenticated;
NOTIFY pgrst, 'reload schema';
COMMIT;
