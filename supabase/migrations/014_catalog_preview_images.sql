-- Preview visibility is independent of approval to sell. Never change is_active or price here.
BEGIN;
SET LOCAL lock_timeout='3s';
SET LOCAL statement_timeout='25s';

DO $$
BEGIN
  -- Do not expose previews on a schema that lacks the restrictive session gate
  -- or the existing administrator-only write policy.
  IF NOT EXISTS (
    SELECT FROM pg_catalog.pg_class c
    WHERE c.oid='public.products'::regclass AND c.relrowsecurity
  ) OR NOT EXISTS (
    SELECT FROM pg_catalog.pg_policy p
    WHERE p.polrelid='public.products'::regclass AND p.polname='arianagame_live_session'
      AND NOT p.polpermissive AND p.polcmd='*'
      AND (SELECT oid FROM pg_catalog.pg_roles WHERE rolname='authenticated')=ANY(p.polroles)
  ) OR NOT EXISTS (
    SELECT FROM pg_catalog.pg_policy p
    WHERE p.polrelid='public.products'::regclass AND p.polname='products_admin_all'
      AND p.polpermissive AND p.polcmd='*'
  ) THEN RAISE EXCEPTION 'Expected NetPlus catalog security baseline is missing'; END IF;
END $$;

ALTER TABLE public.products
  ADD COLUMN catalog_visible boolean NOT NULL DEFAULT false,
  ADD COLUMN image_key text NOT NULL DEFAULT '',
  ADD CONSTRAINT products_image_key_safe
    CHECK (image_key = '' OR image_key ~ '^[a-z0-9][a-z0-9_]{0,95}$');

ALTER POLICY products_select_auth ON public.products
  USING (auth.role()='authenticated' AND (is_active OR catalog_visible OR public.is_admin()));

-- Only known existing rows can change. Missing rows are not recreated.
-- Confirm exactly 29 matches before the Production apply; no other rows qualify.
WITH known(id) AS (VALUES
  ('draft_pubg_uc'), ('pkg_pubg_300'), ('pkg_pubg_600'), ('pkg_pubg_1500'),
  ('draft_freefire_gems'), ('pkg_ff_310'), ('pkg_ff_1000'), ('pkg_ff_weekly'),
  ('draft_cod_cp'), ('pkg_cod_420'), ('pkg_cod_880'), ('pkg_cod_2400'),
  ('draft_internet_package'), ('pkg_net_awcc_5gb'), ('pkg_net_roshan_2gb'),
  ('pkg_net_roshan_10gb'), ('pkg_net_etisalat_3gb'), ('pkg_net_etisalat_8gb'),
  ('pkg_net_atoma_2gb'), ('pkg_net_atoma_15gb'), ('pkg_net_salaam_2gb'),
  ('pkg_net_salaam_8gb'), ('draft_mobile_recharge'), ('pkg_rec_100'),
  ('pkg_rec_250'), ('pkg_rec_500'), ('pkg_gc_google_10'),
  ('pkg_gc_playstation_10'), ('pkg_gc_xbox_10')
)
UPDATE public.products p
SET catalog_visible=true,image_key='np_'||p.id
FROM known WHERE p.id=known.id;

NOTIFY pgrst,'reload schema';
COMMIT;
