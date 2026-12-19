-- Run only after the reviewed secondary-password migration. No rates are seeded.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
    OR current_user <> 'jahannet_owner' THEN RAISE EXCEPTION 'reviewed financial migration required'; END IF;
END $$;
CREATE FUNCTION public.admin_toman_sale_rate(p_source text,p_target text,p_base bigint,p_quote bigint,p_preview text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE items jsonb; sig text; entry jsonb; previous jsonb;
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR public.arianagame_has_live_session() IS DISTINCT FROM true
    OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
   RAISE EXCEPTION 'verified manager required' USING ERRCODE='42501'; END IF;
 IF p_source IS DISTINCT FROM 'TOMAN' OR p_target IS DISTINCT FROM 'AFN' OR coalesce(p_base,0)<=0 OR coalesce(p_quote,0)<=0 OR p_preview IS NULL
 THEN RAISE EXCEPTION 'INVALID_RATE' USING ERRCODE='22023'; END IF;
 IF p_preview<>'' THEN LOCK TABLE public.products IN SHARE ROW EXCLUSIVE MODE NOWAIT; END IF;
 SELECT jsonb_build_array(base::text,quote::text) INTO previous FROM jahannet_native.sale_rates WHERE src=p_source AND dst=p_target;
 WITH prices AS (
   SELECT p.id,p.title, jsonb_build_object('AFN',p.price_afn,'USD',p.price_usd_minor,'TOMAN',p.price_toman) a
   FROM public.products p WHERE p.is_active AND p.catalog_visible
 ), eligible AS (
   SELECT id,title,(a->>p_source)::bigint original,(a->>p_target)::bigint existing,
     pg_catalog.div((a->>p_source)::numeric*p_quote*2+p_base,p_base::numeric*2) converted
   FROM prices WHERE (a->>p_source)::bigint>0
    AND NOT EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND dst=p_source)
    AND (EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND dst=p_target AND src=p_source)
      OR (NOT EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND dst=p_target)
          AND NOT EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND src=p_target)))
 )
 SELECT coalesce(jsonb_agg(jsonb_build_object('id',id,'title',title,'from',original::text,'old',existing::text,
       'to',converted::text) ORDER BY id),'[]'::jsonb) INTO items FROM eligible;
 IF EXISTS(SELECT 1 FROM jsonb_array_elements(items) j WHERE (j->>'to')::numeric>9007199254740991) THEN
    RAISE EXCEPTION 'PRICE_RANGE' USING ERRCODE='22003'; END IF;
 sig:=pg_catalog.md5(jsonb_build_array('adopt-toman',p_source,p_target,p_base,p_quote,previous,items)::text);
 IF p_preview='' THEN RETURN jsonb_build_object('preview',sig,'items',items,'previous',previous); END IF;
 IF p_preview<>sig THEN RAISE EXCEPTION 'REVIEW_PRICES_AGAIN' USING ERRCODE='PT409'; END IF;
 INSERT INTO jahannet_native.sale_rates VALUES(p_source,p_target,p_base,p_quote,auth.uid(),now())
 ON CONFLICT(src,dst) DO UPDATE SET base=p_base,quote=p_quote,actor=auth.uid(),changed_at=now();
 FOR entry IN SELECT value FROM jsonb_array_elements(items) LOOP
   INSERT INTO jahannet_native.sale_price_sources VALUES(entry->>'id',p_target,p_source,(entry->>'old')::bigint)
     ON CONFLICT(product,dst) DO NOTHING;
   UPDATE public.products SET price_afn=price_afn WHERE id=entry->>'id';
   IF NOT EXISTS (SELECT 1 FROM public.products WHERE id=entry->>'id' AND price_afn=(entry->>'to')::bigint)
   THEN RAISE EXCEPTION 'REVIEW_PRICES_AGAIN' USING ERRCODE='PT409'; END IF;
 END LOOP;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'CATALOG_TOMAN_ADOPTION','sale_rate',p_source||'/'||p_target,
    jsonb_build_object('base',p_base,'quote',p_quote,'previous',previous,'count',jsonb_array_length(items),'preview',sig)::text);
 RETURN jsonb_build_object('applied',sig,'count',jsonb_array_length(items));
END $$;
REVOKE ALL ON FUNCTION public.admin_toman_sale_rate(text,text,bigint,bigint,text) FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.admin_toman_sale_rate(text,text,bigint,bigint,text) TO authenticated;
CREATE FUNCTION public.admin_product_price_basis(p_product text,p_source text,p_target text,p_preview text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE item public.products%ROWTYPE; pair jahannet_native.sale_rates%ROWTYPE; prices jsonb;
 basis jsonb; proposal jsonb; sig text; next_price numeric;
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR public.arianagame_has_live_session() IS DISTINCT FROM true
 OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
  RAISE EXCEPTION 'verified manager required' USING ERRCODE='42501'; END IF;
 IF p_preview IS NULL THEN RAISE EXCEPTION 'INVALID_RATE' USING ERRCODE='22023'; END IF;
 IF p_preview<>'' THEN LOCK TABLE public.products IN SHARE ROW EXCLUSIVE MODE NOWAIT; END IF;
 SELECT * INTO STRICT item FROM public.products WHERE id=p_product;
 SELECT coalesce(jsonb_object_agg(dst,src),'{}'::jsonb) INTO basis FROM jahannet_native.sale_price_sources WHERE product=p_product;
 prices:=jsonb_build_object('AFN',item.price_afn::text,'TOMAN',item.price_toman::text,'USD',item.price_usd_minor::text);
 IF p_source='' AND p_target='' AND p_preview='' THEN RETURN jsonb_build_object('prices',prices,'basis',basis); END IF;
 SELECT * INTO pair FROM jahannet_native.sale_rates WHERE src=p_source AND dst=p_target;
 IF NOT FOUND OR p_source=p_target OR NOT item.is_active OR NOT item.catalog_visible
 OR (prices->>p_source)::bigint<=0 OR basis ? p_source OR basis ? p_target
 OR EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=p_product AND src=p_target)
 THEN RAISE EXCEPTION 'INVALID_RATE' USING ERRCODE='22023'; END IF;
 next_price:=pg_catalog.div((prices->>p_source)::numeric*pair.quote*2+pair.base,pair.base::numeric*2);
 IF next_price NOT BETWEEN 1 AND 9007199254740991 THEN RAISE EXCEPTION 'PRICE_RANGE' USING ERRCODE='22003'; END IF;
 proposal:=jsonb_build_object('id',item.id,'title',item.title,'source',p_source,'target',p_target,'prices',prices,
 'basis',basis,'base',pair.base::text,'quote',pair.quote::text,'version',pair.changed_at,'amount',next_price::text);
 sig:=encode(sha256(convert_to(proposal::text,'UTF8')),'hex');
 IF p_preview='' THEN RETURN proposal||jsonb_build_object('preview',sig); END IF;
 IF p_preview<>sig THEN RAISE EXCEPTION 'REVIEW_PRICES_AGAIN' USING ERRCODE='PT409'; END IF;
 INSERT INTO jahannet_native.sale_price_sources(product,dst,src,generated) VALUES(p_product,p_target,p_source,(prices->>p_target)::bigint);
 UPDATE public.products SET price_afn=price_afn WHERE id=p_product RETURNING * INTO item;
 IF jsonb_build_object('AFN',item.price_afn::text,'TOMAN',item.price_toman::text,'USD',item.price_usd_minor::text)
 IS DISTINCT FROM jsonb_set(prices,ARRAY[p_target],to_jsonb(next_price::text)) THEN
 RAISE EXCEPTION 'REVIEW_PRICES_AGAIN' USING ERRCODE='PT409'; END IF;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(auth.uid(),'CATALOG_PRICE_BASIS','product',p_product,proposal::text);
 RETURN jsonb_build_object('applied',sig);
END $$;
REVOKE ALL ON FUNCTION public.admin_product_price_basis(text,text,text,text) FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.admin_product_price_basis(text,text,text,text) TO authenticated;
COMMIT;
