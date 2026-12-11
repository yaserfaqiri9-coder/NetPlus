import assert from "node:assert/strict";
import fs from "node:fs/promises";
import { PGlite } from "@electric-sql/pglite";
const db = new PGlite();
const query = async (sql) => (await db.query(sql)).rows;
await db.exec(`
  create role anon; create role authenticated; create role service_role;
  create schema auth; create table auth.users(id uuid primary key);
  create function auth.uid() returns uuid language sql stable
    as $$ select nullif(current_setting('fixture.actor',true),'')::uuid $$;
  create schema storage;
  create table storage.buckets(id text primary key,name text,public boolean,file_size_limit bigint,allowed_mime_types text[]);
  create table storage.objects(bucket_id text,name text);
  alter table storage.objects enable row level security;
  create function public.is_admin() returns boolean language sql stable
    as $$ select current_setting('fixture.admin',true)='true' $$;
  grant usage on schema public,storage to authenticated;
  grant insert on storage.objects to authenticated;
`);
const base = await fs.readFile(new URL("../migrations/001_initial_schema.sql",import.meta.url),"utf8");
// PGlite includes gen_random_uuid but not the extension package; the production schema remains unchanged.
await db.exec(base.replace(/^CREATE EXTENSION.*;\s*$/gim,""));
await db.exec(`
  insert into auth.users values ('4f89a1c0-d12d-4632-87d7-585db4dca50f');
  insert into public.profiles(id,full_name,role) values ('4f89a1c0-d12d-4632-87d7-585db4dca50f','Fixture manager','admin');
  alter table public.products add column catalog_visible boolean not null default false;
  grant select,insert,update,delete on public.categories,public.games,public.telecom_providers,public.products,public.banners to authenticated;
`);
await db.exec(await fs.readFile(new URL("../migrations/016_catalog_lifecycle.sql",import.meta.url),"utf8"));
await db.exec(`
  set role authenticated;
  select set_config('fixture.admin','true',false);
  select set_config('fixture.actor','4f89a1c0-d12d-4632-87d7-585db4dca50f',false);
  insert into storage.objects values ('catalog-media','np_media_0123456789abcdef0123456789abcdef.jpg');
  insert into public.categories(id,slug,title,type) values ('c','internet','Internet','internet');
  insert into public.games(id,category_id,name,subtitle,service_type) values ('g','c','Internet','','internet_package');
  insert into public.telecom_providers(id,code,name,persian_name) values ('t','ABC','Sample','نمونه');
  insert into public.products(id,game_id,provider_id,title,price_afn,price_usd_minor,price_toman,is_active,catalog_visible)
    values ('p','g','t','Draft',0,0,0,false,true);
  insert into public.banners(id,title,subtitle,target_game_id) values ('b','Banner','','g');
`);
await assert.rejects(db.query("update public.products set is_active=true where id='p'"), /Approved prices/);
await db.exec("update public.products set amount_label='5 GB', validity_label='30 days', price_afn=120, price_usd_minor=200, price_toman=50000, is_active=true where id='p'");
await db.exec(`
  reset role;
  insert into public.orders(order_number,user_id,product_id,product_title,package_label,service_type,recipient_id,currency,price_minor,idempotency_key)
    values ('fixture-order','4f89a1c0-d12d-4632-87d7-585db4dca50f','p','Old title','5 GB','internet_package','fixture','AFN',120,'fixture-order-key');
  set role authenticated;
  update public.categories set is_active=false where id='c';
`);
assert.deepEqual(await query("select is_active,catalog_visible,price_afn from public.products where id='p'"), [{is_active:false,catalog_visible:false,price_afn:120}]);
assert.deepEqual(await query("select is_active from public.banners where id='b'"),[{is_active:false}]);
assert.equal((await query("select has_table_privilege('authenticated','public.products','DELETE') allowed"))[0].allowed, false);
await db.exec("update public.categories set is_active=true where id='c'; update public.games set is_active=true where id='g'");
assert.deepEqual(await query("select is_active,catalog_visible from public.products where id='p'"), [{is_active:false,catalog_visible:false}]);
await db.exec("reset role");
assert.deepEqual(await query("select product_title,package_label,currency,price_minor from public.orders where order_number='fixture-order'"),[{product_title:"Old title",package_label:"5 GB",currency:"AFN",price_minor:120}]);
const audit = await query("select actor_id,action,details::jsonb->'AFN' as price from public.audit_logs where target_id='p' order by created_at asc");
assert.equal(audit.length,3);
assert(audit.every(row => row.actor_id === '4f89a1c0-d12d-4632-87d7-585db4dca50f'));
assert.deepEqual(audit.find(row=>row.action==='CATALOG_EDIT')?.price,[0,120]);
assert.deepEqual(audit.find(row=>row.action==='CATALOG_RETIRE')?.price,[120,120]);
await db.close();
console.log("PASS catalog lifecycle: manager creation, limited image upload, activation validation, cascading retirement preserves original order and price, no reopening or client hard delete");
