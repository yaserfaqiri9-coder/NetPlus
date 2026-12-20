BEGIN;
DO $$ BEGIN IF current_setting('jahannet.synthetic_fx',true) IS DISTINCT FROM 'isolated' THEN RAISE EXCEPTION 'synthetic only'; END IF; END $$;
SET LOCAL ROLE jahannet_owner;
INSERT INTO public.games(id,category_id,name,subtitle,service_type)
 SELECT id,'fx-fixture',id,'lab','other_service' FROM unnest(ARRAY['svc_jn_sms','svc_jn_voice','unrelated']) id;
INSERT INTO public.telecom_providers(id,code,name,persian_name,is_active) VALUES('network-off','LABOFF','disabled','disabled',false);
DO $$
DECLARE service text; network text;
BEGIN
 FOREACH service IN ARRAY ARRAY['svc_jn_voice','svc_jn_sms','unrelated'] LOOP
  INSERT INTO public.products(id,game_id,title,amount_label,validity_label,price_afn,price_usd_minor,price_toman,is_active,catalog_visible)
    VALUES(service,service,'sample','10','daily',10,0,0,false,false);
  FOREACH network IN ARRAY ARRAY[NULL,'network-off','fx-awcc'] LOOP
   BEGIN
    UPDATE public.products SET provider_id=network,is_active=true WHERE id=service;
    IF network IS DISTINCT FROM 'fx-awcc' AND service<>'unrelated' OR network IS NOT NULL AND service='unrelated'
       THEN RAISE EXCEPTION 'unexpected acceptance'; END IF;
   EXCEPTION WHEN raise_exception THEN
    IF SQLERRM NOT IN ('Approved prices and complete package terms required','Active operator required') OR
      (network='fx-awcc' AND service<>'unrelated') OR (service='unrelated' AND network IS NULL) THEN RAISE; END IF;
   END;
  END LOOP;
  IF service<>'unrelated' AND NOT EXISTS(SELECT 1 FROM public.products WHERE id=service AND provider_id='fx-awcc' AND is_active AND NOT catalog_visible)
    THEN RAISE EXCEPTION 'provider missing'; END IF;
 END LOOP;
END $$;
ROLLBACK;
SELECT 'PASS legacy SMS, voice, inactive operators, independent visibility and unrelated digital products';
