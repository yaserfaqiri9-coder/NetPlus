BEGIN;
CREATE TABLE IF NOT EXISTS jahannet_native.registrations(id uuid PRIMARY KEY,name text NOT NULL,phone text NOT NULL,document bytea NOT NULL,province text NOT NULL,password_hash text,status text NOT NULL DEFAULT 'pending' CHECK(status IN ('pending','approved','rejected')),created_at timestamptz NOT NULL DEFAULT now(),reviewer uuid,reviewed_at timestamptz,customer uuid);
ALTER TABLE jahannet_native.registrations ADD COLUMN IF NOT EXISTS rejection_reason text;
CREATE UNIQUE INDEX IF NOT EXISTS registrations_open_or_approved_phone ON jahannet_native.registrations(phone) WHERE status IN ('pending','approved');
CREATE UNIQUE INDEX IF NOT EXISTS registrations_pending_phone ON jahannet_native.registrations(phone) WHERE status='pending';
REVOKE ALL ON jahannet_native.registrations FROM PUBLIC,anon,authenticated;
GRANT SELECT,INSERT,UPDATE ON jahannet_native.registrations TO jahannet_api;
COMMIT;
