-- Additive native runtime metadata. Existing financial/auth tables and RLS stay intact.
CREATE SCHEMA IF NOT EXISTS jahannet_native AUTHORIZATION jahannet_owner;
REVOKE ALL ON SCHEMA jahannet_native FROM PUBLIC;
CREATE TABLE jahannet_native.sessions (
  id uuid PRIMARY KEY REFERENCES auth.sessions(id) ON DELETE CASCADE,
  user_id uuid NOT NULL REFERENCES auth.users(id) ON DELETE CASCADE,
  access_hash text NOT NULL UNIQUE,
  refresh_hash text NOT NULL UNIQUE,
  access_expires timestamptz NOT NULL,
  refresh_expires timestamptz NOT NULL,
  aal text NOT NULL CHECK (aal IN ('aal1','aal2')),
  amr jsonb NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX ON jahannet_native.sessions(user_id);
CREATE TABLE jahannet_native.oauth_states (
  state_hash text PRIMARY KEY,
  challenge text NOT NULL,
  expires_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.oauth_codes (
  code_hash text PRIMARY KEY,
  user_id uuid NOT NULL REFERENCES auth.users(id),
  challenge text NOT NULL,
  expires_at timestamptz NOT NULL
);
CREATE TABLE jahannet_native.totp_counters (
  factor_id uuid PRIMARY KEY REFERENCES auth.mfa_factors(id) ON DELETE CASCADE,
  last_step bigint NOT NULL
);
ALTER TABLE jahannet_native.sessions OWNER TO jahannet_owner;
ALTER TABLE jahannet_native.oauth_states OWNER TO jahannet_owner;
ALTER TABLE jahannet_native.oauth_codes OWNER TO jahannet_owner;
ALTER TABLE jahannet_native.totp_counters OWNER TO jahannet_owner;
REVOKE ALL ON ALL TABLES IN SCHEMA jahannet_native FROM PUBLIC;
GRANT USAGE ON SCHEMA jahannet_native, auth TO jahannet_api;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA jahannet_native TO jahannet_api;
GRANT SELECT ON auth.users, auth.identities, auth.mfa_factors TO jahannet_api;
GRANT INSERT, UPDATE ON auth.users, auth.identities, auth.mfa_factors TO jahannet_api;
GRANT DELETE ON auth.mfa_factors TO jahannet_api;
GRANT SELECT, INSERT, UPDATE, DELETE ON auth.sessions TO jahannet_api;
GRANT SELECT ON public.profiles TO jahannet_api;
CREATE POLICY native_gateway ON auth.users TO jahannet_api USING (true) WITH CHECK (true);
CREATE POLICY native_gateway ON auth.identities TO jahannet_api USING (true) WITH CHECK (true);
CREATE POLICY native_gateway ON auth.sessions TO jahannet_api USING (true) WITH CHECK (true);
CREATE POLICY native_gateway ON auth.mfa_factors TO jahannet_api USING (true) WITH CHECK (true);
CREATE POLICY native_gateway_profiles ON public.profiles FOR SELECT TO jahannet_api USING (true);
GRANT USAGE ON SCHEMA storage TO jahannet_api;
GRANT SELECT ON storage.objects, storage.buckets TO jahannet_api;
CREATE POLICY native_gateway_public_media ON storage.objects FOR SELECT TO jahannet_api
  USING (bucket_id='catalog-media');
CREATE POLICY native_gateway_public_media ON storage.buckets FOR SELECT TO jahannet_api
  USING (id='catalog-media' AND public);
-- The gateway may assume ONLY the existing non-owner RLS role for application queries.
GRANT authenticated TO jahannet_api;
