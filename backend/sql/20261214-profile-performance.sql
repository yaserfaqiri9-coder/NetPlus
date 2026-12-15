-- Equivalent SELECT policy, evaluated once per statement instead of once per row.
-- Apply first in an isolated lab with before/after plans and RLS denial checks.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='30s';
DO $$ BEGIN
 IF current_setting('jahannet.performance_migration',true) IS DISTINCT FROM 'reviewed' THEN
  RAISE EXCEPTION 'reviewed performance migration target required';
 END IF;
END $$;
ALTER POLICY profiles_select_own_or_admin ON public.profiles
 USING (id=(SELECT auth.uid()) OR (SELECT public.is_admin()));
CREATE INDEX profiles_recent_page ON public.profiles(created_at DESC,id ASC);
COMMIT;
