-- Additive identity-photo intake; no existing identity data or accounts are removed.
BEGIN;
SET LOCAL lock_timeout='3s';
CREATE TABLE jahannet_native.registration_intakes(
 id uuid PRIMARY KEY, token_hash text NOT NULL UNIQUE,
 phone_digest text NOT NULL, expires_at timestamptz NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), submitted_at timestamptz, submit_digest text
);
CREATE INDEX registration_intakes_expiry ON jahannet_native.registration_intakes(expires_at) WHERE submitted_at IS NULL;
CREATE INDEX registration_intakes_phone ON jahannet_native.registration_intakes(phone_digest,created_at DESC);
CREATE TABLE jahannet_native.registration_assets(
 id uuid PRIMARY KEY, intake_id uuid NOT NULL REFERENCES jahannet_native.registration_intakes(id),
 kind text NOT NULL CHECK(kind IN ('document','selfie')),
 mime text NOT NULL CHECK(mime IN ('image/jpeg','image/png','image/webp')),
 size integer NOT NULL CHECK(size BETWEEN 1 AND 1572864),
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(intake_id,kind)
);
ALTER TABLE jahannet_native.registrations ADD COLUMN identity_intake_id uuid UNIQUE
 REFERENCES jahannet_native.registration_intakes(id);
ALTER TABLE jahannet_native.registrations ALTER COLUMN document DROP NOT NULL;
ALTER TABLE jahannet_native.registrations ADD CONSTRAINT registration_evidence_required
 CHECK(document IS NOT NULL OR identity_intake_id IS NOT NULL);
CREATE TABLE jahannet_native.registration_evidence_access(
 registration_id uuid NOT NULL REFERENCES jahannet_native.registrations(id),
 reviewer uuid NOT NULL REFERENCES public.profiles(id),
 session_id uuid NOT NULL REFERENCES auth.sessions(id) ON DELETE CASCADE,
 kind text NOT NULL CHECK(kind IN ('document','selfie')),
 accessed_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(registration_id,reviewer,session_id,kind)
);
ALTER TABLE jahannet_native.registration_intakes OWNER TO jahannet_owner;
ALTER TABLE jahannet_native.registration_assets OWNER TO jahannet_owner;
ALTER TABLE jahannet_native.registration_evidence_access OWNER TO jahannet_owner;
REVOKE ALL ON jahannet_native.registration_intakes,jahannet_native.registration_assets,
 jahannet_native.registration_evidence_access FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE,DELETE ON jahannet_native.registration_intakes,jahannet_native.registration_assets,
 jahannet_native.registration_evidence_access TO jahannet_api;
-- Record only successfully decrypted accesses. The API role gets no generic audit-table write grant.
CREATE FUNCTION public.jahan_registration_evidence_access(p_registration uuid,p_kind text)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF public.is_admin() IS DISTINCT FROM true OR auth.jwt()->>'aal' IS DISTINCT FROM 'aal2' THEN
  RAISE EXCEPTION 'manager MFA required' USING ERRCODE='42501';
 END IF;
 IF p_kind NOT IN ('document','selfie') OR NOT EXISTS(
  SELECT 1 FROM jahannet_native.registrations r JOIN jahannet_native.registration_assets a
   ON a.intake_id=r.identity_intake_id WHERE r.id=p_registration AND a.kind=p_kind
 ) THEN RAISE EXCEPTION 'evidence not found' USING ERRCODE='PT404'; END IF;
 INSERT INTO jahannet_native.registration_evidence_access(registration_id,reviewer,session_id,kind)
 VALUES(p_registration,auth.uid(),(auth.jwt()->>'session_id')::uuid,p_kind)
 ON CONFLICT(registration_id,reviewer,session_id,kind) DO UPDATE SET accessed_at=now();
 INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
 VALUES(auth.uid(),'REGISTRATION_EVIDENCE_VIEW','registration',p_registration::text,p_kind);
END $$;
ALTER FUNCTION public.jahan_registration_evidence_access(uuid,text) OWNER TO jahannet_owner;
REVOKE ALL ON FUNCTION public.jahan_registration_evidence_access(uuid,text) FROM PUBLIC,anon,service_role;
GRANT EXECUTE ON FUNCTION public.jahan_registration_evidence_access(uuid,text) TO authenticated;
GRANT SELECT ON jahannet_native.registrations TO jahannet_owner;
CREATE FUNCTION jahannet_native.audit_registration_review() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
BEGIN
 IF NEW.status IS DISTINCT FROM OLD.status THEN
  INSERT INTO public.audit_logs(actor_id,action,target_type,target_id,details)
  VALUES(NEW.reviewer,'REGISTRATION_'||upper(NEW.status),'registration',NEW.id::text,
   CASE WHEN NEW.status='rejected' THEN NEW.rejection_reason ELSE 'manual_review' END);
 END IF;
 RETURN NEW;
END $$;
ALTER FUNCTION jahannet_native.audit_registration_review() OWNER TO jahannet_owner;
REVOKE ALL ON FUNCTION jahannet_native.audit_registration_review() FROM PUBLIC,anon,authenticated,service_role;
CREATE TRIGGER registration_review_audit AFTER UPDATE OF status ON jahannet_native.registrations
 FOR EACH ROW EXECUTE FUNCTION jahannet_native.audit_registration_review();
COMMIT;
-- Rollback of the service must retain these additive tables/columns and the private files.
-- Do not restore document NOT NULL or drop photo records once a real submission exists.
