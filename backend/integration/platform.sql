
create schema auth; create schema storage;
create function auth.role() returns text language sql stable as $$ select current_user::text $$;
create function auth.jwt() returns jsonb language sql stable as $$ select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb $$;
create function auth.uid() returns uuid language sql stable as $$ select (auth.jwt()->>'sub')::uuid $$;
create table auth.users(id uuid primary key,email text, phone text unique,phone_confirmed_at timestamptz,email_confirmed_at timestamptz, raw_user_meta_data jsonb,raw_app_meta_data jsonb);
create table auth.identities(id uuid primary key default gen_random_uuid(),user_id uuid references auth.users(id),provider text not null,identity_data jsonb);
create table auth.sessions(id uuid primary key,user_id uuid references auth.users(id),created_at timestamptz not null,not_after timestamptz);
create table storage.objects(id uuid primary key default gen_random_uuid(),bucket_id text not null,name text not null,unique(bucket_id,name));
alter table storage.objects enable row level security;
create table storage.buckets(id text primary key,name text not null,public boolean,file_size_limit bigint,allowed_mime_types text[]);
create function storage.foldername(name text) returns text[] language sql immutable as $$ select string_to_array(name,'/') $$;

grant usage on schema public,auth,storage to anon,authenticated,service_role;
grant select,insert,update,delete on storage.objects to authenticated;
alter default privileges in schema public grant select,insert,update,delete on tables to authenticated;
CREATE TYPE auth.aal_level AS ENUM ('aal1','aal2');
ALTER TABLE auth.users ADD COLUMN encrypted_password text, ADD COLUMN banned_until timestamptz,
 ADD COLUMN instance_id uuid, ADD COLUMN aud text, ADD COLUMN role text,
 ADD COLUMN created_at timestamptz, ADD COLUMN updated_at timestamptz;
ALTER TABLE auth.sessions ADD COLUMN updated_at timestamptz, ADD COLUMN aal auth.aal_level, ADD COLUMN factor_id uuid;
CREATE TABLE auth.mfa_factors(id uuid PRIMARY KEY,user_id uuid,status text);
ALTER TABLE storage.objects ADD COLUMN owner uuid, ADD COLUMN metadata jsonb;
CREATE FUNCTION auth.email() RETURNS text LANGUAGE SQL AS $$ SELECT auth.jwt()->>'email' $$;
CREATE FUNCTION storage.filename(text) RETURNS text LANGUAGE SQL AS $$ SELECT $1 $$;
CREATE FUNCTION storage.extension(text) RETURNS text LANGUAGE SQL AS $$ SELECT split_part($1,'.',2) $$;
