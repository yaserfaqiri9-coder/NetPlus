BEGIN;
SET LOCAL lock_timeout='3s';
DO $$ BEGIN
 IF current_user <> 'jahannet_owner' OR current_setting('jahannet.push_migration',true) IS DISTINCT FROM 'reviewed'
 THEN RAISE EXCEPTION 'reviewed push migration required'; END IF;
END $$;
-- No trigger on a financial write. Only committed inbox events can become deliveries.
CREATE TABLE jahannet_native.push_devices (
 binding uuid PRIMARY KEY,
 session_id uuid NOT NULL UNIQUE REFERENCES jahannet_native.sessions(id) ON DELETE CASCADE,
 registration text NOT NULL UNIQUE CHECK (registration ~ '^[A-Za-z0-9_-]{22}$'),
 package_name text NOT NULL,
 since timestamptz NOT NULL DEFAULT clock_timestamp(),
 renewed timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE jahannet_native.push_queue (
 binding uuid NOT NULL REFERENCES jahannet_native.push_devices(binding) ON DELETE CASCADE,
 event_id uuid NOT NULL,
 order_id uuid,
 expires timestamptz NOT NULL,
 attempts smallint NOT NULL DEFAULT 0,
 retry_at timestamptz NOT NULL DEFAULT now(),
 state text NOT NULL DEFAULT 'pending' CHECK (state IN ('pending','sending','accepted','failed')),
 PRIMARY KEY (binding,event_id)
);
CREATE INDEX push_waiting ON jahannet_native.push_queue(retry_at) WHERE state IN ('pending','sending');
REVOKE ALL ON jahannet_native.push_devices,jahannet_native.push_queue FROM PUBLIC,anon,authenticated,service_role;
GRANT SELECT,INSERT,UPDATE,DELETE ON jahannet_native.push_devices,jahannet_native.push_queue TO jahannet_api;
CREATE FUNCTION jahannet_native.collect_push() RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path='' AS $$
 INSERT INTO jahannet_native.push_queue(binding,event_id,order_id,expires)
 SELECT d.binding,n.id,n.related_order_id,n.created_at+interval '1 day'
 FROM jahannet_native.push_devices d
 JOIN jahannet_native.sessions s ON s.id=d.session_id AND s.refresh_expires>now()
 JOIN public.notifications n ON n.user_id=s.user_id AND n.created_at>=d.since
 WHERE NOT n.is_read AND n.created_at>now()-interval '1 day'
 AND NOT EXISTS (SELECT 1 FROM jahannet_native.push_queue q WHERE q.binding=d.binding AND q.event_id=n.id)
 ORDER BY n.created_at LIMIT 200 ON CONFLICT DO NOTHING;
$$;
REVOKE ALL ON FUNCTION jahannet_native.collect_push() FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION jahannet_native.collect_push() TO jahannet_api;
COMMIT;
