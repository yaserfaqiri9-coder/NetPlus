BEGIN;
DO $migration$
BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid='public.deposit_requests'::regclass AND conname='jahan_review_reason') THEN
  ALTER TABLE public.deposit_requests ADD CONSTRAINT jahan_review_reason CHECK
    (status <> 'rejected' OR length(btrim(coalesce(admin_note,''))) > 0) NOT VALID;
 END IF;
END $migration$;

CREATE TABLE IF NOT EXISTS jahannet_native.fulfillment (
    order_id uuid PRIMARY KEY REFERENCES public.orders(id),
    manager_id uuid NOT NULL REFERENCES public.profiles(id),
    uncertain boolean NOT NULL DEFAULT false,
    reference text,
    updated_at timestamptz NOT NULL DEFAULT now()
);
REVOKE ALL ON jahannet_native.fulfillment FROM PUBLIC, authenticated, anon, service_role,jahannet_api;

CREATE OR REPLACE FUNCTION public.jahan_order_execution(p_order_id uuid,p_action text,p_note text DEFAULT '')
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE job jahannet_native.fulfillment; current_status text; changed boolean := false;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager_mfa_required' USING ERRCODE='42501'; END IF;
 SELECT status INTO STRICT current_status FROM public.orders WHERE id=p_order_id FOR UPDATE;
 SELECT * INTO job FROM jahannet_native.fulfillment WHERE order_id=p_order_id;
 IF p_action='claim' AND current_status IN ('processing','pending') AND job.order_id IS NULL THEN
   INSERT INTO jahannet_native.fulfillment(order_id,manager_id) VALUES(p_order_id,auth.uid()) RETURNING * INTO job;
   changed := true;
 ELSIF p_action IN ('uncertain','resolved') AND current_status IN ('processing','pending') AND job.manager_id=auth.uid() AND length(btrim(p_note)) BETWEEN 1 AND 500 THEN
   IF job.uncertain IS DISTINCT FROM (p_action='uncertain') OR job.reference IS DISTINCT FROM btrim(p_note) THEN
     UPDATE jahannet_native.fulfillment SET uncertain=p_action='uncertain',reference=btrim(p_note),updated_at=now() WHERE order_id=p_order_id RETURNING * INTO job;
     changed := true;
   END IF;
 ELSIF p_action<>'read' AND NOT(p_action='claim' AND job.manager_id IS NOT DISTINCT FROM auth.uid()) THEN
   RAISE EXCEPTION 'execution_conflict' USING ERRCODE='PT409';
 END IF;
 IF changed THEN
   INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details) VALUES(auth.uid(),'FULFILLMENT_'||upper(p_action),'order',p_order_id::text,left(p_note,500));
 END IF;
 RETURN jsonb_build_object('manager',job.manager_id,'mine',coalesce(job.manager_id=auth.uid(),false),'uncertain',coalesce(job.uncertain,false),'reference',job.reference);
END $$;

DO $migration$
BEGIN
 IF to_regprocedure('public.jahan_finalize_order_core(uuid,text,text)') IS NULL THEN
  ALTER FUNCTION public.admin_update_order_status(uuid,text,text) RENAME TO jahan_finalize_order_core;
 END IF;
END $migration$;
REVOKE ALL ON FUNCTION public.jahan_finalize_order_core(uuid,text,text) FROM PUBLIC,authenticated,anon,jahannet_api,service_role;
CREATE OR REPLACE FUNCTION public.admin_update_order_status(p_order_id uuid,p_new_status text,p_note text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE job jahannet_native.fulfillment; current_status text;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'manager_mfa_required' USING ERRCODE='42501'; END IF;
 SELECT status INTO STRICT current_status FROM public.orders WHERE id=p_order_id FOR UPDATE;
 SELECT * INTO job FROM jahannet_native.fulfillment WHERE order_id=p_order_id;
 IF job.manager_id IS DISTINCT FROM auth.uid() OR job.uncertain OR p_new_status NOT IN ('completed','cancelled') OR coalesce(length(btrim(p_note)),0) NOT BETWEEN 1 AND 500 THEN
   RAISE EXCEPTION 'claim_and_document_result' USING ERRCODE='PT409';
 END IF;
 IF current_status=p_new_status THEN
   IF job.reference IS DISTINCT FROM btrim(p_note) THEN RAISE EXCEPTION 'final_reference_conflict' USING ERRCODE='PT409'; END IF;
   RETURN;
 END IF;
 PERFORM public.jahan_finalize_order_core(p_order_id,p_new_status,p_note);
 UPDATE jahannet_native.fulfillment SET reference=btrim(p_note),updated_at=now() WHERE order_id=p_order_id;
END $$;
CREATE OR REPLACE FUNCTION jahannet_native.validate_order_recipient() RETURNS trigger LANGUAGE plpgsql SET search_path='' AS $$
BEGIN
 IF (NEW.service_type IN ('internet_package','mobile_recharge') AND NEW.recipient_id !~ '^\+937[0-9]{8}$')
 OR (NEW.service_type='game_topup' AND (length(btrim(NEW.recipient_id)) NOT BETWEEN 5 AND 128 OR NEW.recipient_id ~ '[[:cntrl:]]')) THEN
   RAISE EXCEPTION 'invalid_recipient' USING ERRCODE='22023';
 END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER jahan_validate_destination BEFORE INSERT ON public.orders FOR EACH ROW EXECUTE FUNCTION jahannet_native.validate_order_recipient();
REVOKE ALL ON FUNCTION public.jahan_order_execution(uuid,text,text),public.admin_update_order_status(uuid,text,text) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_order_execution(uuid,text,text),public.admin_update_order_status(uuid,text,text) TO authenticated;
COMMIT;
