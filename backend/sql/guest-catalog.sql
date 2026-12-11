CREATE OR REPLACE VIEW jahannet_native.guest_catalog WITH(security_barrier=true) AS

 SELECT 'product'::text kind,p.id,g.name||' / '||p.title title,concat_ws(' · ',nullif(p.subtitle,''),t.persian_name,nullif(p.amount_label,''),nullif(p.validity_label,''),nullif(p.description,'')) description,CASE WHEN p.is_active THEN p.price_afn END AS price_afn,CASE WHEN p.is_active THEN p.price_usd_minor END AS price_usd_minor,CASE WHEN p.is_active THEN p.price_toman END AS price_toman,p.sort_order,g.id service_id,p.image_key,t.persian_name AS provider_name

 FROM public.products p JOIN public.games g ON g.id=p.game_id JOIN public.categories c ON c.id=g.category_id LEFT JOIN public.telecom_providers t ON t.id=p.provider_id

 WHERE p.catalog_visible AND g.is_active AND c.is_active AND (p.provider_id IS NULL OR t.is_active)

 UNION ALL SELECT 'service',g.id,g.name,g.description,NULL,NULL,NULL,0,g.id,g.image_key,NULL::text FROM public.games g JOIN public.categories c ON c.id=g.category_id WHERE g.is_active AND c.is_active

 UNION ALL SELECT 'banner',b.id,b.title,b.subtitle,NULL,NULL,NULL,b.sort_order,g.id,b.image_key,NULL::text FROM public.banners b JOIN public.games g ON g.id=b.target_game_id JOIN public.categories c ON c.id=g.category_id WHERE b.is_active AND g.is_active AND c.is_active;

REVOKE ALL ON jahannet_native.guest_catalog FROM PUBLIC;

GRANT SELECT ON jahannet_native.guest_catalog TO jahannet_api;

