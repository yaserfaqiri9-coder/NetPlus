-- Additive index for new server-calculated content fingerprints. No existing file is moved/deleted.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN IF current_setting('jahannet.upload_migration',true) IS DISTINCT FROM 'reviewed'
 THEN RAISE EXCEPTION 'reviewed upload migration target required'; END IF; END $$;
CREATE INDEX storage_upload_owner_fingerprint ON storage.objects(bucket_id,owner,(metadata->>'sha256'))
 WHERE metadata ? 'sha256';
COMMIT;
