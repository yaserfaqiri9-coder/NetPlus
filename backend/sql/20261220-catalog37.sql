-- Additive, no rewrites of existing catalog choices or financial records.
BEGIN;
SET LOCAL lock_timeout='4s';
SET LOCAL statement_timeout='20s';
SET LOCAL ROLE jahannet_owner;
ALTER TABLE public.games ADD COLUMN is_archived boolean NOT NULL DEFAULT false,
 ADD CONSTRAINT archived_game_hidden CHECK (NOT is_archived OR NOT is_active);
ALTER TABLE public.products ADD COLUMN requires_player_id boolean,
 ADD COLUMN is_archived boolean NOT NULL DEFAULT false,
 ADD CONSTRAINT archived_product_hidden CHECK (NOT is_archived OR (NOT is_active AND NOT catalog_visible));
CREATE OR REPLACE VIEW public.catalog_products WITH (security_invoker=true, security_barrier=true) AS
 SELECT id,game_id,provider_id,title,subtitle,tab_group,amount_label,validity_label,
 description,price_afn,price_usd_minor,price_toman,is_active,sort_order,catalog_visible,image_key,
 requires_player_id,is_archived FROM public.products
 UNION ALL SELECT p.*,NULL::boolean,false FROM arianagame_private.catalog_previews() p;
-- Non-purchasable previews retain redacted prices. Validate real orders only on insertion.
CREATE FUNCTION public.jn_check_order_identifier() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
DECLARE needs_id boolean; telecom boolean; identifier text;
BEGIN
 SELECT coalesce(p.requires_player_id,g.requires_player_id),
 (g.service_type IN ('internet_package','mobile_recharge') OR g.id IN ('svc_jn_sms','svc_jn_voice'))
 INTO STRICT needs_id,telecom FROM public.products p JOIN public.games g ON g.id=p.game_id
 WHERE p.id=NEW.product_id AND NOT p.is_archived AND NOT g.is_archived FOR SHARE OF p,g;
 IF telecom AND NEW.recipient_id IS DISTINCT FROM NULL AND NEW.recipient_id !~ '^[+][1-9][0-9]{5,14}$' THEN
  RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023';
 END IF;
 IF needs_id THEN
  IF telecom THEN
   identifier:=substring(NEW.notes from 'شناسه مشتری: ([^[:cntrl:]]{1,128})$');
   IF NOT (coalesce(NEW.notes,'') ~ '(^|\n)شناسه مشتری: [^[:cntrl:]]{1,128}$') THEN identifier:=NULL; END IF;
  ELSE identifier:=NEW.recipient_id;
  END IF;
  IF length(btrim(coalesce(identifier,''))) NOT BETWEEN (CASE WHEN telecom THEN 1 ELSE 5 END) AND 128 OR identifier ~ '[[:cntrl:]]'
  THEN RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023'; END IF;
 END IF;
 RETURN NEW;
END $$;
REVOKE ALL ON FUNCTION public.jn_check_order_identifier() FROM PUBLIC,anon,authenticated,service_role;
CREATE TRIGGER jn_check_order_identifier BEFORE INSERT ON public.orders FOR EACH ROW EXECUTE FUNCTION public.jn_check_order_identifier();
COMMIT;
