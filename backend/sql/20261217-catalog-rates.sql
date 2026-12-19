-- Run only after the reviewed secondary-password migration. No rates are seeded.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.financial_migration',true) IS DISTINCT FROM 'reviewed'
    OR current_user <> 'jahannet_owner' THEN RAISE EXCEPTION 'reviewed financial migration required'; END IF;
END $$;
CREATE TABLE jahannet_native.sale_rates(
 src text NOT NULL, dst text NOT NULL, base bigint NOT NULL CHECK(base>0), quote bigint NOT NULL CHECK(quote>0),
 actor uuid NOT NULL REFERENCES public.profiles(id), changed_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY(src,dst)
);
CREATE TABLE jahannet_native.sale_price_sources(
 product text NOT NULL, dst text NOT NULL, src text NOT NULL, generated bigint NOT NULL,
 PRIMARY KEY(product,dst), FOREIGN KEY(product) REFERENCES public.products(id) ON DELETE CASCADE DEFERRABLE INITIALLY DEFERRED
);
REVOKE ALL ON jahannet_native.sale_rates,jahannet_native.sale_price_sources FROM PUBLIC,anon,authenticated,service_role,jahannet_api;

-- No chained conversions. A manual edit takes precedence over a derived price.
CREATE FUNCTION jahannet_native.product_sale_rate() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE r record; amounts jsonb; n numeric; source text; derived text[]; newly_published boolean;
BEGIN
 amounts:=jsonb_build_object('AFN',NEW.price_afn,'USD',NEW.price_usd_minor,'TOMAN',NEW.price_toman);
 newly_published:=TG_OP='INSERT' OR (TG_OP='UPDATE' AND (NOT OLD.is_active OR NOT OLD.catalog_visible));
 IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM public.products WHERE id=NEW.id) THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' THEN

   DELETE FROM jahannet_native.sale_price_sources s WHERE s.product=NEW.id AND
    (amounts->>s.dst)::bigint IS DISTINCT FROM s.generated;
 END IF;
 SELECT array_agg(dst) INTO derived FROM jahannet_native.sale_price_sources WHERE product=NEW.id;
 FOR r IN SELECT * FROM jahannet_native.sale_rates ORDER BY src,dst LOOP
   IF r.src=ANY(coalesce(derived,'{}')) THEN CONTINUE; END IF;
   SELECT src INTO source FROM jahannet_native.sale_price_sources WHERE product=NEW.id AND dst=r.dst;
   IF source IS DISTINCT FROM r.src THEN
     -- Only automatically price newly created single-source products. Existing ones require preview.
     IF NOT newly_published OR source IS NOT NULL OR (amounts->>r.dst)::bigint<>0
        OR (SELECT count(*) FROM jsonb_each_text(jsonb_build_object('AFN',NEW.price_afn,'USD',NEW.price_usd_minor,'TOMAN',NEW.price_toman))
            WHERE value::bigint>0)<>1 THEN CONTINUE; END IF;
   END IF;
   IF NOT NEW.is_active OR NOT NEW.catalog_visible THEN CONTINUE; END IF;
   IF newly_published AND source IS NULL AND (jsonb_build_object('AFN',NEW.price_afn,'USD',NEW.price_usd_minor,'TOMAN',NEW.price_toman)->>r.src)::bigint<=0 THEN CONTINUE; END IF;
   n:=pg_catalog.div((amounts->>r.src)::numeric*r.quote*2+r.base,r.base::numeric*2);
   IF n<0 OR n>9007199254740991 THEN RAISE EXCEPTION 'PRICE_RANGE' USING ERRCODE='22003'; END IF;
   amounts:=jsonb_set(amounts,ARRAY[r.dst],to_jsonb(n::bigint));
   INSERT INTO jahannet_native.sale_price_sources VALUES(NEW.id,r.dst,r.src,n::bigint)
    ON CONFLICT(product,dst) DO UPDATE SET generated=excluded.generated;
 END LOOP;
 NEW.price_afn:=(amounts->>'AFN')::bigint; NEW.price_usd_minor:=(amounts->>'USD')::bigint;
 NEW.price_toman:=(amounts->>'TOMAN')::bigint;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION jahannet_native.product_sale_rate() FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
CREATE TRIGGER z_sale_rate BEFORE INSERT OR UPDATE ON public.products FOR EACH ROW EXECUTE FUNCTION jahannet_native.product_sale_rate();

CREATE FUNCTION public.admin_catalog_sale_rate(p_source text,p_target text,p_base bigint,p_quote bigint,p_preview text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE items jsonb; sig text; entry jsonb; previous jsonb;
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR public.arianagame_has_live_session() IS DISTINCT FROM true
    OR arianagame_private.has_manager_auth_methods(auth.jwt()) IS DISTINCT FROM true THEN
   RAISE EXCEPTION 'verified manager required' USING ERRCODE='42501'; END IF;
 IF p_source IS NULL OR p_target IS NULL OR p_source=p_target OR p_source NOT IN ('AFN','USD','TOMAN')
    OR p_target NOT IN ('AFN','USD','TOMAN') OR coalesce(p_base,0)<=0 OR coalesce(p_quote,0)<=0 OR p_preview IS NULL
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
      OR ((a->>p_target)::bigint=0 AND NOT EXISTS(SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND dst=p_target)
       AND (SELECT count(*) FROM jsonb_each_text(a) e WHERE e.value::bigint>0 AND NOT EXISTS(
         SELECT 1 FROM jahannet_native.sale_price_sources WHERE product=id AND dst=e.key))=1))
 )
 SELECT coalesce(jsonb_agg(jsonb_build_object('id',id,'title',title,'from',original::text,'old',existing::text,
       'to',converted::text) ORDER BY id),'[]'::jsonb) INTO items FROM eligible;
 IF EXISTS(SELECT 1 FROM jsonb_array_elements(items) j WHERE (j->>'to')::numeric>9007199254740991) THEN
    RAISE EXCEPTION 'PRICE_RANGE' USING ERRCODE='22003'; END IF;
 sig:=pg_catalog.md5(jsonb_build_array(p_source,p_target,p_base,p_quote,previous,items)::text);
 IF p_preview='' THEN RETURN jsonb_build_object('preview',sig,'items',items,'previous',previous); END IF;
 IF p_preview<>sig THEN RAISE EXCEPTION 'REVIEW_PRICES_AGAIN' USING ERRCODE='PT409'; END IF;
 INSERT INTO jahannet_native.sale_rates VALUES(p_source,p_target,p_base,p_quote,auth.uid(),now())
 ON CONFLICT(src,dst) DO UPDATE SET base=p_base,quote=p_quote,actor=auth.uid(),changed_at=now();
 FOR entry IN SELECT value FROM jsonb_array_elements(items) LOOP
   INSERT INTO jahannet_native.sale_price_sources VALUES(entry->>'id',p_target,p_source,(entry->>'old')::bigint)
     ON CONFLICT(product,dst) DO NOTHING;
   UPDATE public.products SET price_afn=price_afn WHERE id=entry->>'id';
 END LOOP;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'CATALOG_SALE_RATE','sale_rate',p_source||'/'||p_target,
    jsonb_build_object('base',p_base,'quote',p_quote,'previous',previous,'count',jsonb_array_length(items),'preview',sig)::text);
 RETURN jsonb_build_object('applied',sig,'count',jsonb_array_length(items));
END $$;
REVOKE ALL ON FUNCTION public.admin_catalog_sale_rate(text,text,bigint,bigint,text) FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT EXECUTE ON FUNCTION public.admin_catalog_sale_rate(text,text,bigint,bigint,text) TO authenticated;
COMMIT;
