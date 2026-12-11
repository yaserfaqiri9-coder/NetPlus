-- Net Plus: versioned payment directions, immutable requests, and atomic reconciliation.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';

CREATE TABLE public.payment_methods (
 id uuid PRIMARY KEY DEFAULT pg_catalog.gen_random_uuid(),
 name text NOT NULL CHECK (pg_catalog.char_length(name) BETWEEN 1 AND 100),
 account_number text NOT NULL CHECK (pg_catalog.char_length(account_number) BETWEEN 1 AND 120),
 account_holder text NOT NULL CHECK (pg_catalog.char_length(account_holder) BETWEEN 1 AND 120),
 instructions text NOT NULL DEFAULT '' CHECK (pg_catalog.char_length(instructions) <= 1500),
 image_path text CHECK (image_path ~ '^payment/[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}\.(jpg|png|webp)$'),
 currency text NOT NULL CHECK (currency IN ('AFN','USD','TOMAN')),
 is_active boolean NOT NULL DEFAULT false,
 sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order BETWEEN 0 AND 10000),
 revision integer NOT NULL DEFAULT 1 CHECK (revision > 0),
 archived_at timestamptz,
 created_at timestamptz NOT NULL DEFAULT pg_catalog.now(),
 updated_at timestamptz NOT NULL DEFAULT pg_catalog.now(),
 CHECK (archived_at IS NULL OR NOT is_active)
);
ALTER TABLE public.payment_methods ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON TABLE public.payment_methods FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT ON TABLE public.payment_methods TO authenticated;
CREATE INDEX payment_methods_customer_list ON public.payment_methods(currency,sort_order,id)
 WHERE is_active AND archived_at IS NULL;
CREATE POLICY payment_methods_read ON public.payment_methods FOR SELECT TO authenticated
 USING ((SELECT public.arianagame_has_live_session()) AND
   ((SELECT public.is_admin()) OR (is_active AND archived_at IS NULL AND EXISTS (
      SELECT 1 FROM public.wallets w JOIN public.profiles p ON p.id=w.user_id
      WHERE w.user_id=(SELECT auth.uid()) AND NOT p.currency_selection_pending AND w.currency=payment_methods.currency
   ))));

ALTER TABLE public.deposit_requests
 ADD COLUMN payment_method_id uuid REFERENCES public.payment_methods(id) ON DELETE RESTRICT,
 ADD COLUMN payment_method_snapshot jsonb,
 ADD COLUMN payment_destination_key text,
 ADD COLUMN payment_reference_key text,
 ADD CONSTRAINT deposit_payment_snapshot_present CHECK (
   (payment_method_id IS NULL AND payment_method_snapshot IS NULL AND payment_destination_key IS NULL AND payment_reference_key IS NULL)
   OR (payment_method_id IS NOT NULL AND payment_method_snapshot IS NOT NULL AND payment_destination_key IS NOT NULL AND payment_reference_key IS NOT NULL)
 );
-- Prevent a double submission by the same account. Do not let an unverified
-- request reserve a payment reference globally: only a reconciled approval does.
CREATE UNIQUE INDEX deposit_v2_user_active_reference ON public.deposit_requests(user_id,payment_destination_key,payment_reference_key)
 WHERE payment_method_id IS NOT NULL AND status IN ('pending','approved');
CREATE UNIQUE INDEX deposit_v2_approved_reference ON public.deposit_requests(payment_destination_key,payment_reference_key)
 WHERE payment_method_id IS NOT NULL AND status='approved';
CREATE UNIQUE INDEX deposit_v2_active_receipt ON public.deposit_requests(receipt_url)
 WHERE payment_method_id IS NOT NULL AND receipt_url IS NOT NULL AND status IN ('pending','approved');
CREATE INDEX deposit_v2_snapshot_media ON public.deposit_requests(user_id,(payment_method_snapshot->>'image_path'))
 WHERE payment_method_id IS NOT NULL;

-- The older app may read its requests and a manager may still review them,
-- but writes now require validated input and a server-generated snapshot.
DROP POLICY deposits_insert_own_pending ON public.deposit_requests;
REVOKE INSERT,UPDATE,DELETE,TRUNCATE ON TABLE public.deposit_requests FROM PUBLIC,anon,authenticated;

INSERT INTO storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
VALUES ('netplus-payment-media','netplus-payment-media',false,2097152,ARRAY['image/jpeg','image/png','image/webp']);
CREATE POLICY netplus_payment_media_upload ON storage.objects FOR INSERT TO authenticated
 WITH CHECK (bucket_id='netplus-payment-media' AND (SELECT public.is_admin())
   AND name ~ '^payment/[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}\.(jpg|png|webp)$');
CREATE POLICY netplus_payment_media_read ON storage.objects FOR SELECT TO authenticated
 USING (bucket_id='netplus-payment-media' AND (SELECT public.arianagame_has_live_session()) AND
  ((SELECT public.is_admin())
   OR EXISTS (SELECT 1 FROM public.payment_methods m WHERE m.image_path=objects.name AND m.is_active AND m.archived_at IS NULL)
   OR EXISTS (SELECT 1 FROM public.deposit_requests d WHERE d.user_id=(SELECT auth.uid())
     AND d.payment_method_id IS NOT NULL AND d.payment_method_snapshot->>'image_path'=objects.name)));
-- No client overwrite or delete: old instructions remain readable and verifiable.
CREATE POLICY netplus_payment_media_fence ON storage.objects AS RESTRICTIVE FOR ALL TO authenticated
 USING (bucket_id IS DISTINCT FROM 'netplus-payment-media' OR (SELECT public.arianagame_has_live_session()))
 WITH CHECK (bucket_id IS DISTINCT FROM 'netplus-payment-media' OR (SELECT public.is_admin()));
CREATE POLICY netplus_payment_media_no_update ON storage.objects AS RESTRICTIVE FOR UPDATE TO authenticated
 USING (bucket_id IS DISTINCT FROM 'netplus-payment-media') WITH CHECK (bucket_id IS DISTINCT FROM 'netplus-payment-media');
CREATE POLICY netplus_payment_media_no_delete ON storage.objects AS RESTRICTIVE FOR DELETE TO authenticated
 USING (bucket_id IS DISTINCT FROM 'netplus-payment-media');

CREATE FUNCTION arianagame_private.netplus_payment_key(p_text text)
RETURNS text LANGUAGE sql IMMUTABLE STRICT SET search_path=''
AS $$
 SELECT pg_catalog.regexp_replace(
   pg_catalog.lower(pg_catalog.translate(p_text,'۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩','01234567890123456789')),
   '[[:space:]‌‍-]+','','g');
$$;
REVOKE ALL ON FUNCTION arianagame_private.netplus_payment_key(text) FROM PUBLIC,anon,authenticated,service_role;

CREATE FUNCTION public.admin_save_payment_method(
 p_id uuid,p_name text,p_account_number text,p_account_holder text,p_instructions text,p_image_path text,
 p_currency text,p_is_active boolean,p_sort_order integer,p_expected_revision integer
) RETURNS public.payment_methods LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_row public.payment_methods;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'ADMIN_AAL2_REQUIRED' USING ERRCODE='42501'; END IF;
 IF pg_catalog.length(arianagame_private.netplus_payment_key(p_account_number)) < 1 THEN
    RAISE EXCEPTION 'PAYMENT_ACCOUNT_REQUIRED' USING ERRCODE='22023';
 END IF;
 IF p_image_path IS NOT NULL AND NOT EXISTS (
    SELECT 1 FROM storage.objects o WHERE o.bucket_id='netplus-payment-media' AND o.name=p_image_path
 ) THEN RAISE EXCEPTION 'PAYMENT_IMAGE_NOT_FOUND' USING ERRCODE='22023'; END IF;

 IF p_id IS NULL AND p_expected_revision IS NULL THEN
  INSERT INTO public.payment_methods(name,account_number,account_holder,instructions,image_path,currency,is_active,sort_order)
  VALUES (pg_catalog.btrim(p_name),pg_catalog.btrim(p_account_number),pg_catalog.btrim(p_account_holder),
    pg_catalog.btrim(coalesce(p_instructions,'')),p_image_path,p_currency,p_is_active,p_sort_order)
  RETURNING * INTO v_row;
 ELSE
  UPDATE public.payment_methods m SET name=pg_catalog.btrim(p_name),account_number=pg_catalog.btrim(p_account_number),
      account_holder=pg_catalog.btrim(p_account_holder),instructions=pg_catalog.btrim(coalesce(p_instructions,'')),
      image_path=p_image_path,currency=p_currency,is_active=p_is_active,sort_order=p_sort_order,
      revision=m.revision+1,updated_at=pg_catalog.now()
  WHERE m.id=p_id AND m.revision=p_expected_revision AND m.archived_at IS NULL
  RETURNING * INTO v_row;
  IF NOT FOUND THEN RAISE EXCEPTION 'PAYMENT_METHOD_CHANGED' USING ERRCODE='PT409'; END IF;
 END IF;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES (auth.uid(),CASE WHEN p_id IS NULL THEN 'PAYMENT_METHOD_CREATE' ELSE 'PAYMENT_METHOD_EDIT' END,
    'payment_method',v_row.id::text,pg_catalog.jsonb_build_object('revision',v_row.revision,'currency',v_row.currency,'active',v_row.is_active)::text);
 RETURN v_row;
END $$;

CREATE FUNCTION public.admin_archive_payment_method(p_id uuid,p_expected_revision integer)
RETURNS public.payment_methods LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_row public.payment_methods;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'ADMIN_AAL2_REQUIRED' USING ERRCODE='42501'; END IF;
 UPDATE public.payment_methods m SET is_active=false,archived_at=pg_catalog.now(),updated_at=pg_catalog.now(),revision=m.revision+1
 WHERE m.id=p_id AND m.revision=p_expected_revision AND m.archived_at IS NULL
 RETURNING * INTO v_row;
 IF NOT FOUND THEN RAISE EXCEPTION 'PAYMENT_METHOD_CHANGED' USING ERRCODE='PT409'; END IF;
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES (auth.uid(),'PAYMENT_METHOD_ARCHIVE','payment_method',v_row.id::text,
    pg_catalog.jsonb_build_object('revision',v_row.revision,'currency',v_row.currency)::text);
 RETURN v_row;
END $$;

CREATE FUNCTION public.submit_deposit_request_v2(
 p_id uuid,p_payment_method_id uuid,p_expected_method_revision integer,p_amount_minor bigint,
 p_payment_reference text,p_notes text,p_receipt_path text
) RETURNS public.deposit_requests LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_uid uuid:=auth.uid(); v_method public.payment_methods; v_row public.deposit_requests;
 v_currency text; v_name text; v_pending boolean; v_reference text; v_notes text:=pg_catalog.btrim(coalesce(p_notes,''));
BEGIN
 IF NOT public.arianagame_has_live_session() THEN RAISE EXCEPTION 'LIVE_SESSION_REQUIRED' USING ERRCODE='42501'; END IF;
 v_reference:=arianagame_private.netplus_payment_key(pg_catalog.btrim(p_payment_reference));
 IF p_id IS NULL OR p_payment_method_id IS NULL OR p_expected_method_revision IS NULL OR p_amount_minor IS NULL OR p_amount_minor NOT BETWEEN 1 AND 9007199254740991
    OR v_reference IS NULL OR pg_catalog.char_length(v_reference)<3 OR pg_catalog.char_length(p_payment_reference)>120
    OR pg_catalog.char_length(v_notes)>1000
 THEN RAISE EXCEPTION 'DEPOSIT_INPUT_INVALID' USING ERRCODE='22023'; END IF;
 PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended('np.deposit.submit:'||p_id::text,0));
 SELECT * INTO v_row FROM public.deposit_requests d WHERE d.id=p_id AND d.user_id=v_uid;
 IF FOUND THEN
   IF v_row.payment_method_id IS DISTINCT FROM p_payment_method_id
     OR (v_row.payment_method_snapshot->>'revision')::integer IS DISTINCT FROM p_expected_method_revision
     OR v_row.amount_minor IS DISTINCT FROM p_amount_minor OR v_row.payment_reference_key IS DISTINCT FROM v_reference
     OR v_row.notes IS DISTINCT FROM v_notes OR v_row.receipt_url IS DISTINCT FROM p_receipt_path
   THEN RAISE EXCEPTION 'DEPOSIT_RETRY_MISMATCH' USING ERRCODE='PT409'; END IF;
   RETURN v_row;
 END IF;
 SELECT p.full_name,w.currency,p.currency_selection_pending INTO v_name,v_currency,v_pending
 FROM public.wallets w JOIN public.profiles p ON p.id=w.user_id WHERE w.user_id=v_uid AND p.is_active FOR UPDATE OF w;
 IF NOT FOUND OR v_pending THEN RAISE EXCEPTION 'CURRENCY_SELECTION_REQUIRED' USING ERRCODE='PT409'; END IF;

 SELECT * INTO v_method FROM public.payment_methods m
 WHERE m.id=p_payment_method_id AND m.is_active AND m.archived_at IS NULL
 AND m.currency=v_currency AND m.revision=p_expected_method_revision FOR SHARE;
 IF NOT FOUND THEN RAISE EXCEPTION 'PAYMENT_METHOD_CHANGED' USING ERRCODE='PT409'; END IF;
 IF p_receipt_path IS NOT NULL THEN
  IF NOT EXISTS (SELECT 1 FROM public.app_settings WHERE id='global' AND receipt_upload_enabled)
    OR p_receipt_path !~ ('^'||v_uid::text||'/[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}\.(jpg|png|webp)$')
    OR NOT EXISTS (SELECT 1 FROM storage.objects o WHERE o.bucket_id='receipts' AND o.name=p_receipt_path)
  THEN RAISE EXCEPTION 'DEPOSIT_RECEIPT_INVALID' USING ERRCODE='22023'; END IF;
 END IF;

 INSERT INTO public.deposit_requests(id,user_id,user_name,currency,amount_minor,payment_reference,notes,receipt_url,
   payment_method_id,payment_method_snapshot,payment_destination_key,payment_reference_key)
 VALUES (p_id,v_uid,coalesce(v_name,''),v_currency,p_amount_minor,pg_catalog.btrim(p_payment_reference),v_notes,p_receipt_path,
   v_method.id,pg_catalog.jsonb_build_object('name',v_method.name,'account_number',v_method.account_number,
     'account_holder',v_method.account_holder,'instructions',v_method.instructions,'image_path',v_method.image_path,
     'currency',v_method.currency,'revision',v_method.revision),
   v_method.currency||':'||arianagame_private.netplus_payment_key(v_method.account_number),v_reference)
 RETURNING * INTO v_row;
 RETURN v_row;
EXCEPTION WHEN unique_violation THEN
 RAISE EXCEPTION 'DEPOSIT_DUPLICATE' USING ERRCODE='PT409';
END $$;

CREATE FUNCTION arianagame_private.netplus_guard_deposit_record()
RETURNS trigger LANGUAGE plpgsql SET search_path=''
AS $$
BEGIN
 IF ROW(NEW.id,NEW.user_id,NEW.user_name,NEW.currency,NEW.amount_minor,NEW.payment_reference,NEW.notes,NEW.receipt_url,
       NEW.payment_method_id,NEW.payment_method_snapshot,NEW.payment_destination_key,NEW.payment_reference_key,NEW.created_at)
    IS DISTINCT FROM
    ROW(OLD.id,OLD.user_id,OLD.user_name,OLD.currency,OLD.amount_minor,OLD.payment_reference,OLD.notes,OLD.receipt_url,
       OLD.payment_method_id,OLD.payment_method_snapshot,OLD.payment_destination_key,OLD.payment_reference_key,OLD.created_at)
 OR OLD.status<>'pending' OR NEW.status NOT IN ('approved','rejected')
 OR NEW.reviewed_by IS NULL OR NEW.reviewed_at IS NULL
 THEN RAISE EXCEPTION 'DEPOSIT_RECORD_IMMUTABLE' USING ERRCODE='42501'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER netplus_guard_deposit_record BEFORE UPDATE ON public.deposit_requests FOR EACH ROW
 EXECUTE FUNCTION arianagame_private.netplus_guard_deposit_record();
CREATE TRIGGER netplus_guard_deposit_removal BEFORE DELETE ON public.deposit_requests FOR EACH ROW
 EXECUTE FUNCTION public.prevent_mutation();
REVOKE ALL ON FUNCTION arianagame_private.netplus_guard_deposit_record() FROM PUBLIC,anon,authenticated,service_role;

REVOKE ALL ON FUNCTION public.admin_save_payment_method(uuid,text,text,text,text,text,text,boolean,integer,integer),
 public.admin_archive_payment_method(uuid,integer),public.submit_deposit_request_v2(uuid,uuid,integer,bigint,text,text,text)
 FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.admin_save_payment_method(uuid,text,text,text,text,text,text,boolean,integer,integer),
 public.admin_archive_payment_method(uuid,integer),public.submit_deposit_request_v2(uuid,uuid,integer,bigint,text,text,text)
 TO authenticated;

-- Do not credit a reference again under a different request ID or through the
-- manual credit screen. Structured payments from different destinations may
-- use independent overlapping numbering; unstructured credits have no such
-- proof and are fenced within the same wallet.
CREATE INDEX netplus_ledger_credit_reference ON public.ledger_transactions
 (wallet_id,arianagame_private.netplus_payment_key(reference_id)) WHERE type='manual_deposit' AND direction='credit';

CREATE FUNCTION arianagame_private.netplus_guard_duplicate_credit()
RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_reference text:=arianagame_private.netplus_payment_key(NEW.reference_id);
 v_destination text;
BEGIN
 IF NEW.type<>'manual_deposit' OR NEW.direction<>'credit' THEN RETURN NEW; END IF;
 IF v_reference IS NULL OR pg_catalog.char_length(v_reference)<3 OR v_reference='admin' THEN
   RAISE EXCEPTION 'PAYMENT_REFERENCE_REQUIRED' USING ERRCODE='22023';
 END IF;
 SELECT d.payment_destination_key INTO v_destination FROM public.deposit_requests d
 WHERE 'deposit_approve:'||d.id::text=NEW.idempotency_key AND d.user_id=NEW.user_id
 AND d.currency=NEW.currency AND d.amount_minor=NEW.amount_minor;
 -- All credit paths lock the wallet before this trigger. The matching insert
 -- and any prior wallet update roll back together on duplicate.
 IF EXISTS (
   SELECT 1 FROM public.ledger_transactions l
   LEFT JOIN public.deposit_requests d ON
     d.id=CASE WHEN l.idempotency_key ~ '^deposit_approve:[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$'
               THEN pg_catalog.substring(l.idempotency_key,17)::uuid END
   WHERE l.wallet_id=NEW.wallet_id AND l.type='manual_deposit' AND l.direction='credit'
   AND arianagame_private.netplus_payment_key(l.reference_id)=v_reference
   AND (v_destination IS NULL OR d.payment_destination_key IS NULL OR d.payment_destination_key=v_destination)
 ) THEN RAISE EXCEPTION 'DEPOSIT_DUPLICATE_CREDIT' USING ERRCODE='PT409'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER netplus_no_duplicate_payment_credit BEFORE INSERT ON public.ledger_transactions FOR EACH ROW
 EXECUTE FUNCTION arianagame_private.netplus_guard_duplicate_credit();
REVOKE ALL ON FUNCTION arianagame_private.netplus_guard_duplicate_credit() FROM PUBLIC,anon,authenticated,service_role;

-- Keep the deployed review signature. A same-decision retry is safe; a
-- different second decision, or a currency mismatch, is rejected.
CREATE OR REPLACE FUNCTION public.admin_review_deposit_request(p_deposit_id uuid,p_approve boolean,p_admin_note text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_dep public.deposit_requests; v_currency text;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'ADMIN_AAL2_REQUIRED' USING ERRCODE='42501'; END IF;
 IF p_approve IS NULL OR pg_catalog.length(coalesce(p_admin_note,''))>1000 THEN
    RAISE EXCEPTION 'DEPOSIT_INPUT_INVALID' USING ERRCODE='22023';
 END IF;
 SELECT * INTO v_dep FROM public.deposit_requests d WHERE d.id=p_deposit_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'DEPOSIT_NOT_FOUND' USING ERRCODE='PT404'; END IF;
 IF (v_dep.status='approved' AND p_approve) OR (v_dep.status='rejected' AND NOT p_approve) THEN RETURN; END IF;
 IF v_dep.status<>'pending' THEN RAISE EXCEPTION 'DEPOSIT_ALREADY_REVIEWED' USING ERRCODE='PT409'; END IF;
 IF p_approve THEN
   SELECT w.currency INTO v_currency FROM public.wallets w WHERE w.user_id=v_dep.user_id FOR UPDATE;
   IF v_currency IS DISTINCT FROM v_dep.currency THEN RAISE EXCEPTION 'DEPOSIT_CURRENCY_CHANGED' USING ERRCODE='PT409'; END IF;
   IF v_dep.payment_method_id IS NOT NULL THEN
     PERFORM pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(
       'np.deposit.reconcile:'||v_dep.payment_destination_key||':'||v_dep.payment_reference_key,0));
     IF EXISTS (SELECT 1 FROM public.deposit_requests d WHERE d.status='approved'
       AND d.payment_destination_key=v_dep.payment_destination_key AND d.payment_reference_key=v_dep.payment_reference_key)
     THEN RAISE EXCEPTION 'DEPOSIT_DUPLICATE_CREDIT' USING ERRCODE='PT409'; END IF;
   END IF;
 END IF;
 PERFORM arianagame_private.admin_review_deposit_request(p_deposit_id,p_approve,p_admin_note);
END $$;

-- Validate an original debit before allowing a refund and preserve the
-- original amount and currency, regardless of catalog repricing or archive.
CREATE OR REPLACE FUNCTION public.admin_update_order_status(p_order_id uuid,p_new_status text,p_note text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path=''
AS $$
DECLARE v_order public.orders; v_wallet public.wallets;
BEGIN
 IF NOT public.is_admin() THEN RAISE EXCEPTION 'ADMIN_AAL2_REQUIRED' USING ERRCODE='42501'; END IF;
 IF p_new_status IS NULL OR p_new_status NOT IN ('pending','processing','completed','cancelled')
    OR pg_catalog.length(coalesce(p_note,''))>1000 THEN RAISE EXCEPTION 'ORDER_STATUS_INVALID' USING ERRCODE='22023'; END IF;
 SELECT * INTO v_order FROM public.orders o WHERE o.id=p_order_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'ORDER_NOT_FOUND' USING ERRCODE='PT404'; END IF;
 IF v_order.status=p_new_status THEN RETURN; END IF;
 IF v_order.status IN ('completed','cancelled') THEN RAISE EXCEPTION 'ORDER_ALREADY_FINAL' USING ERRCODE='PT409'; END IF;
 IF p_new_status='cancelled' THEN
   SELECT * INTO v_wallet FROM public.wallets w WHERE w.user_id=v_order.user_id FOR UPDATE;
   IF NOT FOUND OR v_wallet.currency IS DISTINCT FROM v_order.currency OR NOT EXISTS (
     SELECT 1 FROM public.ledger_transactions l WHERE l.idempotency_key='debit:'||v_order.idempotency_key
      AND l.user_id=v_order.user_id AND l.wallet_id=v_wallet.id AND l.type='order_debit'
      AND l.direction='debit' AND l.currency=v_order.currency AND l.amount_minor=v_order.price_minor
      AND l.reference_id=v_order.order_number
   ) THEN RAISE EXCEPTION 'ORDER_ORIGINAL_DEBIT_NOT_PROVEN' USING ERRCODE='PT409'; END IF;
 END IF;
 PERFORM arianagame_private.admin_update_order_status(p_order_id,p_new_status,p_note);
END $$;

NOTIFY pgrst,'reload schema';
COMMIT;
