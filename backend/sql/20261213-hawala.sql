-- Additive, manual-review-only remittances. Apply to an isolated schema first.
-- Operator must explicitly SET jahannet.hawala_migration = 'reviewed' before applying.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.hawala_migration',true) IS DISTINCT FROM 'reviewed' THEN
  RAISE EXCEPTION 'reviewed migration target required';
 END IF;
END $$;
CREATE TABLE public.hawala_settings(
 id boolean PRIMARY KEY DEFAULT true CHECK(id),
 enabled boolean NOT NULL DEFAULT false,
 whatsapp text NOT NULL DEFAULT '' CHECK(whatsapp='' OR whatsapp ~ '^\+[1-9][0-9]{6,14}$'),
 imo text NOT NULL DEFAULT '' CHECK(imo='' OR imo ~ '^\+[1-9][0-9]{6,14}$'),
 revision integer NOT NULL DEFAULT 0 CHECK(revision>=0)
);
INSERT INTO public.hawala_settings(id) VALUES(true);
CREATE TABLE public.hawala_receipts(
 id uuid PRIMARY KEY,
 user_id uuid NOT NULL REFERENCES public.profiles(id),
 mime text NOT NULL CHECK(mime IN ('image/jpeg','image/png','image/webp','application/pdf')),
 size integer NOT NULL CHECK(size BETWEEN 1 AND 2097152),
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX hawala_receipts_owner ON public.hawala_receipts(user_id,created_at);
CREATE TABLE public.hawala_requests(
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
 user_id uuid NOT NULL REFERENCES public.profiles(id),
 request_key uuid NOT NULL,
 sender_name text NOT NULL CHECK(length(btrim(sender_name)) BETWEEN 2 AND 100),
 sender_phone text NOT NULL CHECK(sender_phone ~ '^\+[1-9][0-9]{6,14}$'),
 recipient_name text NOT NULL CHECK(length(btrim(recipient_name)) BETWEEN 2 AND 100),
 recipient_phone text NOT NULL CHECK(recipient_phone ~ '^\+[1-9][0-9]{6,14}$'),
 destination_country text NOT NULL CHECK(length(btrim(destination_country)) BETWEEN 2 AND 80),
 destination_city text NOT NULL CHECK(length(btrim(destination_city)) BETWEEN 2 AND 80),
 amount numeric(18,2) NOT NULL CHECK(amount>0 AND amount<1000000000000),
 currency text NOT NULL CHECK(currency IN ('AFN','USD','TOMAN','EUR','PKR','AED','TRY','IRR')),
 description text NOT NULL DEFAULT '' CHECK(length(description)<=2000),
 receipt_id uuid NOT NULL UNIQUE REFERENCES public.hawala_receipts(id),
 payload jsonb NOT NULL,
 status text NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','approved','processing','completed','rejected')),
 admin_note text NOT NULL DEFAULT '' CHECK(length(admin_note)<=2000),
 rejection_reason text NOT NULL DEFAULT '' CHECK(length(rejection_reason)<=500),
 revision integer NOT NULL DEFAULT 0 CHECK(revision>=0),
 created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(user_id,request_key)
);
CREATE INDEX hawala_owner_history ON public.hawala_requests(user_id,created_at DESC,id DESC);
CREATE INDEX hawala_review_queue ON public.hawala_requests(status,currency,created_at DESC,id DESC);
CREATE TABLE public.hawala_history(
 request_id uuid NOT NULL REFERENCES public.hawala_requests(id),
 revision integer NOT NULL,
 status text NOT NULL,
 note text NOT NULL DEFAULT '',
 reason text NOT NULL DEFAULT '',
 actor uuid NOT NULL REFERENCES public.profiles(id),
 created_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(request_id,revision)
);
-- Do not inherit a weaker legacy manager predicate from an older deployment.
CREATE FUNCTION public.jahan_hawala_is_manager() RETURNS boolean
LANGUAGE sql STABLE SECURITY DEFINER SET search_path='' AS $$
 SELECT coalesce(public.is_admin() AND public.arianagame_has_live_session()
  AND auth.jwt()->>'aal'='aal2'
  AND jsonb_typeof(auth.jwt()->'amr')='array'
  AND (auth.jwt()->'amr') @> '[{"method":"password"}]'::jsonb
  AND NOT (auth.jwt()->'amr') @> '[{"method":"oauth"}]'::jsonb
  AND ((auth.jwt()->'amr') @> '[{"method":"totp"}]'::jsonb OR
   ((auth.jwt()->'amr') @> '[{"method":"webauthn"}]'::jsonb AND EXISTS(
    SELECT 1 FROM jahannet_native.passkey_sessions s
    WHERE s.session_id::text=auth.jwt()->>'session_id' AND s.user_id=auth.uid()))),false);
$$;
ALTER FUNCTION public.jahan_hawala_is_manager() OWNER TO jahannet_owner;
REVOKE ALL ON FUNCTION public.jahan_hawala_is_manager() FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_hawala_is_manager() TO authenticated;

ALTER TABLE public.hawala_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.hawala_receipts ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.hawala_requests ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.hawala_history ENABLE ROW LEVEL SECURITY;
CREATE POLICY hawala_settings_read ON public.hawala_settings FOR SELECT TO authenticated
 USING(public.arianagame_has_live_session());
CREATE POLICY hawala_receipt_read ON public.hawala_receipts FOR SELECT TO authenticated
 USING(public.arianagame_has_live_session() AND (user_id=auth.uid() OR public.jahan_hawala_is_manager()));
CREATE POLICY hawala_request_read ON public.hawala_requests FOR SELECT TO authenticated
 USING(public.arianagame_has_live_session() AND (user_id=auth.uid() OR public.jahan_hawala_is_manager()));
CREATE POLICY hawala_history_read ON public.hawala_history FOR SELECT TO authenticated
 USING(EXISTS(SELECT 1 FROM public.hawala_requests r WHERE r.id=request_id));

CREATE FUNCTION public.jahan_hawala_register_receipt(p_id uuid,p_mime text,p_size integer)
RETURNS uuid LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF public.arianagame_has_live_session() IS NOT TRUE OR NOT EXISTS(
  SELECT 1 FROM public.profiles WHERE id=auth.uid() AND role='customer' AND is_active
 ) THEN RAISE EXCEPTION 'customer required' USING ERRCODE='42501'; END IF;
 IF (SELECT enabled FROM public.hawala_settings WHERE id) IS NOT TRUE THEN
  RAISE EXCEPTION 'hawala disabled' USING ERRCODE='PT409'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(auth.uid()::text||':hawala-upload',0));
 IF (SELECT count(*) FROM public.hawala_receipts f WHERE user_id=auth.uid()
  AND NOT EXISTS(SELECT 1 FROM public.hawala_requests r WHERE r.receipt_id=f.id))>=10 THEN
  RAISE EXCEPTION 'remove unused receipts' USING ERRCODE='PT409'; END IF;
 INSERT INTO public.hawala_receipts(id,user_id,mime,size) VALUES(p_id,auth.uid(),p_mime,p_size);
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_RECEIPT_UPLOAD','hawala_receipt',p_id::text,'private receipt; payment not verified');
 RETURN p_id;
END $$;

CREATE FUNCTION public.jahan_hawala_remove_receipt(p_id uuid) RETURNS boolean
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE f public.hawala_receipts;
BEGIN
 IF public.arianagame_has_live_session() IS NOT TRUE THEN RAISE EXCEPTION 'session required' USING ERRCODE='42501'; END IF;
 SELECT * INTO f FROM public.hawala_receipts WHERE id=p_id AND user_id=auth.uid() FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'receipt not found' USING ERRCODE='PT404'; END IF;
 IF EXISTS(SELECT 1 FROM public.hawala_requests WHERE receipt_id=p_id) THEN
  RAISE EXCEPTION 'submitted receipt is immutable' USING ERRCODE='PT409'; END IF;
 DELETE FROM public.hawala_receipts WHERE id=p_id;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_RECEIPT_REMOVE','hawala_receipt',p_id::text,'unattached receipt removed');
 RETURN true;
END $$;

CREATE FUNCTION public.jahan_hawala_access_receipt(p_id uuid) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE f public.hawala_receipts;
BEGIN
 IF public.arianagame_has_live_session() IS NOT TRUE THEN RAISE EXCEPTION 'session required' USING ERRCODE='42501'; END IF;
 SELECT * INTO f FROM public.hawala_receipts WHERE id=p_id AND (user_id=auth.uid() OR public.jahan_hawala_is_manager());
 IF NOT FOUND THEN RAISE EXCEPTION 'receipt not found' USING ERRCODE='PT404'; END IF;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_RECEIPT_ACCESS','hawala_receipt',p_id::text,'private download');
 RETURN to_jsonb(f);
END $$;

CREATE FUNCTION public.jahan_hawala_submit(p_key uuid,p_payload jsonb) RETURNS jsonb
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE r public.hawala_requests; f public.hawala_receipts; a text;
BEGIN
 IF public.arianagame_has_live_session() IS NOT TRUE OR NOT EXISTS(
  SELECT 1 FROM public.profiles WHERE id=auth.uid() AND role='customer' AND is_active
 ) THEN RAISE EXCEPTION 'customer required' USING ERRCODE='42501'; END IF;
 IF p_key IS NULL OR p_payload IS NULL OR jsonb_typeof(p_payload)<>'object' THEN
  RAISE EXCEPTION 'invalid request' USING ERRCODE='22023'; END IF;
 PERFORM pg_advisory_xact_lock(hashtextextended(auth.uid()::text||p_key::text,0));
 SELECT * INTO r FROM public.hawala_requests WHERE user_id=auth.uid() AND request_key=p_key;
 IF FOUND THEN
  IF r.payload IS DISTINCT FROM p_payload THEN RAISE EXCEPTION 'idempotency conflict' USING ERRCODE='PT409'; END IF;
  RETURN (to_jsonb(r)-'payload') || jsonb_build_object('amount',r.amount::text);
 END IF;
 IF (SELECT enabled FROM public.hawala_settings WHERE id) IS NOT TRUE THEN
  RAISE EXCEPTION 'hawala disabled' USING ERRCODE='PT409'; END IF;
 a:=p_payload->>'amount';
 IF a IS NULL OR a !~ '^(0|[1-9][0-9]{0,11})(\.[0-9]{1,2})?$' THEN
  RAISE EXCEPTION 'invalid amount' USING ERRCODE='22023'; END IF;
 SELECT * INTO f FROM public.hawala_receipts WHERE id=(p_payload->>'receipt_id')::uuid AND user_id=auth.uid() FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'receipt required' USING ERRCODE='PT404'; END IF;
 INSERT INTO public.hawala_requests(user_id,request_key,sender_name,sender_phone,recipient_name,recipient_phone,
  destination_country,destination_city,amount,currency,description,receipt_id,payload)
 VALUES(auth.uid(),p_key,p_payload->>'sender_name',p_payload->>'sender_phone',p_payload->>'recipient_name',
  p_payload->>'recipient_phone',p_payload->>'destination_country',p_payload->>'destination_city',a::numeric,
  p_payload->>'currency',coalesce(p_payload->>'description',''),f.id,p_payload)
 RETURNING * INTO r;
 INSERT INTO public.hawala_history(request_id,revision,status,actor) VALUES(r.id,0,'pending',auth.uid());
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_SUBMIT','hawala',r.id::text,'manual review; no wallet movement');
 RETURN (to_jsonb(r)-'payload') || jsonb_build_object('amount',r.amount::text);
END $$;

CREATE FUNCTION public.jahan_hawala_review(p_id uuid,p_revision integer,p_status text,p_note text,p_reason text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE r public.hawala_requests; old_status text;
BEGIN
 IF public.jahan_hawala_is_manager() IS NOT TRUE THEN RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501'; END IF;
 IF p_revision IS NULL OR p_revision<0 OR p_status IS NULL OR p_note IS NULL OR p_reason IS NULL OR length(p_note)>2000 OR length(p_reason)>500 THEN
  RAISE EXCEPTION 'invalid note' USING ERRCODE='22023'; END IF;
 SELECT * INTO r FROM public.hawala_requests WHERE id=p_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'request not found' USING ERRCODE='PT404'; END IF;
 -- An exact replay is safe even if the response to the first review was lost.
 IF r.revision=p_revision+1 AND r.status=p_status AND r.admin_note=p_note AND r.rejection_reason=p_reason
  AND EXISTS(SELECT 1 FROM public.hawala_history WHERE request_id=p_id AND revision=r.revision AND actor=auth.uid()) THEN
  RETURN (to_jsonb(r)-'payload') || jsonb_build_object('amount',r.amount::text);
 END IF;
 IF r.revision<>p_revision THEN RAISE EXCEPTION 'revision conflict' USING ERRCODE='PT409'; END IF;
 old_status:=r.status;
 IF NOT ((r.status='pending' AND p_status IN ('approved','rejected')) OR
  (r.status='approved' AND p_status IN ('processing','rejected')) OR
  (r.status='processing' AND p_status IN ('completed','rejected')) OR
  (r.status IN ('pending','approved','processing') AND p_status=r.status)) THEN
  RAISE EXCEPTION 'invalid status transition' USING ERRCODE='PT409'; END IF;
 IF (p_status='rejected' AND length(btrim(p_reason))<1) OR (p_status<>'rejected' AND p_reason<>'') THEN
  RAISE EXCEPTION 'invalid rejection reason' USING ERRCODE='22023'; END IF;
 UPDATE public.hawala_requests SET status=p_status,admin_note=p_note,rejection_reason=p_reason,
  revision=revision+1,updated_at=now() WHERE id=p_id RETURNING * INTO r;
 INSERT INTO public.hawala_history(request_id,revision,status,note,reason,actor)
 VALUES(r.id,r.revision,r.status,p_note,p_reason,auth.uid());
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_REVIEW','hawala',r.id::text,old_status||' -> '||r.status||'; revision '||r.revision);
 IF old_status<>r.status THEN
  INSERT INTO public.notifications(user_id,title,body,type)
  VALUES(r.user_id,'وضعیت حواله',CASE r.status
   WHEN 'approved' THEN 'درخواست حواله شما تأیید شد.'
   WHEN 'processing' THEN 'حواله شما در حال انجام است.'
   WHEN 'completed' THEN 'حواله شما تکمیل شد.'
   ELSE 'درخواست حواله شما رد شد: '||p_reason END,'hawala_status');
 END IF;
 RETURN (to_jsonb(r)-'payload') || jsonb_build_object('amount',r.amount::text);
END $$;

CREATE FUNCTION public.jahan_hawala_save_settings(p_revision integer,p_enabled boolean,p_whatsapp text,p_imo text)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE r public.hawala_settings;
BEGIN
 IF public.jahan_hawala_is_manager() IS NOT TRUE THEN RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501'; END IF;
 IF p_revision IS NULL OR p_revision<0 OR p_enabled IS NULL OR p_whatsapp IS NULL OR p_imo IS NULL THEN
  RAISE EXCEPTION 'invalid settings' USING ERRCODE='22023'; END IF;
 SELECT * INTO r FROM public.hawala_settings WHERE id FOR UPDATE;
 IF r.revision<>p_revision THEN RAISE EXCEPTION 'revision conflict' USING ERRCODE='PT409'; END IF;
 UPDATE public.hawala_settings SET enabled=p_enabled,whatsapp=p_whatsapp,imo=p_imo,revision=revision+1 WHERE id RETURNING * INTO r;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'HAWALA_SETTINGS','hawala_settings','true','revision '||r.revision||'; enabled='||r.enabled);
 RETURN to_jsonb(r);
END $$;

-- The gateway is not a table owner and gets no direct mutation grants.
ALTER TABLE public.hawala_settings OWNER TO jahannet_owner;
ALTER TABLE public.hawala_receipts OWNER TO jahannet_owner;
ALTER TABLE public.hawala_requests OWNER TO jahannet_owner;
ALTER TABLE public.hawala_history OWNER TO jahannet_owner;
REVOKE ALL ON public.hawala_settings,public.hawala_receipts,public.hawala_requests,public.hawala_history FROM PUBLIC,anon,authenticated,service_role,jahannet_api;
GRANT SELECT ON public.hawala_settings,public.hawala_receipts,public.hawala_requests,public.hawala_history TO authenticated;
DO $$
DECLARE r record;
BEGIN
 FOR r IN SELECT p.oid::regprocedure signature FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
 WHERE n.nspname='public' AND p.proname IN ('jahan_hawala_register_receipt','jahan_hawala_remove_receipt',
 'jahan_hawala_access_receipt','jahan_hawala_submit','jahan_hawala_review','jahan_hawala_save_settings')
 LOOP
  EXECUTE format('ALTER FUNCTION %s OWNER TO jahannet_owner',r.signature);
  EXECUTE format('REVOKE ALL ON FUNCTION %s FROM PUBLIC,anon,service_role',r.signature);
  EXECUTE format('GRANT EXECUTE ON FUNCTION %s TO authenticated',r.signature);
 END LOOP;
END $$;
COMMIT;
