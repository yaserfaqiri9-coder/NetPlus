-- Isolated fixture only. No changes to the native runtime.
BEGIN;
SELECT set_config('fixture.scope', :'staging_scope_ack', true);
SELECT set_config('fixture.digest', :'google_test_sha256', true);
DO $$ BEGIN
 IF current_database()='jahannet' OR current_setting('fixture.scope') IS DISTINCT FROM 'ARIANAGAME_STAGING_ONLY'
 OR current_setting('fixture.digest') !~ '^[a-f0-9]{64}$' THEN RAISE EXCEPTION 'fixture scope required'; END IF;
END $$;
CREATE TABLE arianagame_private.fixture_google(digest text PRIMARY KEY);
INSERT INTO arianagame_private.fixture_google VALUES(current_setting('fixture.digest'));
CREATE FUNCTION arianagame_private.check_fixture_google() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $$
DECLARE address text;
BEGIN
 IF TG_TABLE_NAME='users' THEN
   IF NEW.raw_app_meta_data->>'provider' IS DISTINCT FROM 'google' THEN RETURN NEW; END IF;
   address:=NEW.email;
 ELSE
   IF NEW.provider IS DISTINCT FROM 'google' THEN RETURN NEW; END IF;
   SELECT email INTO address FROM auth.users WHERE id=NEW.user_id;
   IF address IS DISTINCT FROM NEW.identity_data->>'email' THEN RAISE insufficient_privilege; END IF;
 END IF;
 IF NOT EXISTS(SELECT FROM arianagame_private.fixture_google WHERE digest=encode(sha256(convert_to(lower(address),'UTF8')),'hex'))
 THEN RAISE insufficient_privilege; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER fixture_google BEFORE INSERT ON auth.users FOR EACH ROW EXECUTE FUNCTION arianagame_private.check_fixture_google();
CREATE TRIGGER fixture_google BEFORE INSERT ON auth.identities FOR EACH ROW EXECUTE FUNCTION arianagame_private.check_fixture_google();
COMMIT;
