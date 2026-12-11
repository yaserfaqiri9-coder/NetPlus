import assert from "node:assert/strict";
import fs from "node:fs/promises";
import {PGlite} from "@electric-sql/pglite";

const ids=(
 "draft_pubg_uc,pkg_pubg_300,pkg_pubg_600,pkg_pubg_1500,draft_freefire_gems,pkg_ff_310,pkg_ff_1000,pkg_ff_weekly,"+
 "draft_cod_cp,pkg_cod_420,pkg_cod_880,pkg_cod_2400,draft_internet_package,pkg_net_awcc_5gb,pkg_net_roshan_2gb,"+
 "pkg_net_roshan_10gb,pkg_net_etisalat_3gb,pkg_net_etisalat_8gb,pkg_net_atoma_2gb,pkg_net_atoma_15gb,"+
 "pkg_net_salaam_2gb,pkg_net_salaam_8gb,draft_mobile_recharge,pkg_rec_100,pkg_rec_250,pkg_rec_500,"+
 "pkg_gc_google_10,pkg_gc_playstation_10,pkg_gc_xbox_10").split(",");
assert.equal(new Set(ids).size,29);
const db=new PGlite();
const q=(sql,args=[])=>db.query(sql,args);
await db.exec(`
 create role anon; create role authenticated; create role service_role;
 create schema auth;
 grant usage on schema auth,public to anon,authenticated;
 create function auth.role() returns text language sql stable as $$select current_user::text$$;
 create function public.is_admin() returns boolean language sql stable as $$
  select coalesce(current_setting('fixture.admin',true)='true',false) $$;
 create function public.arianagame_has_live_session() returns boolean language sql stable as $$
  select coalesce(current_setting('fixture.live',true)='true',false) $$;
 create table public.products(id text primary key, title text not null default '', is_active boolean not null default false, price_afn bigint not null default 0);
 grant select on public.products to anon,authenticated;
 grant insert,update,delete on public.products to authenticated;
 alter table public.products enable row level security;
 create policy products_select_auth on public.products for select using (auth.role()='authenticated' and (is_active or public.is_admin()));
 create policy products_admin_all on public.products for all using (public.is_admin()) with check (public.is_admin());
 create policy arianagame_live_session on public.products as restrictive for all to authenticated
 using ((select public.arianagame_has_live_session())) with check ((select public.arianagame_has_live_session()));
`);
await q("insert into public.products(id,is_active,price_afn) select x,x='pkg_pubg_300',99 from unnest($1::text[]) x",[ids]);
await q("insert into public.products(id,is_active) values('other-active',true),('other-hidden',false)");
const policy=async name=>(await q("select polpermissive,polcmd,polroles,polqual::text,polwithcheck::text from pg_policy where polname=$1",[name])).rows[0];
const oldManager=await policy("products_admin_all"), oldLive=await policy("arianagame_live_session");
const before=(await q("select id,is_active,price_afn from public.products order by id")).rows;
await db.exec(await fs.readFile(new URL("../migrations/014_catalog_preview_images.sql",import.meta.url),"utf8"));
assert.deepEqual(await policy("products_admin_all"),oldManager);
assert.deepEqual(await policy("arianagame_live_session"),oldLive);
assert.deepEqual((await q("select id,is_active,price_afn from public.products order by id")).rows,before);
assert.deepEqual((await q("select id from public.products where catalog_visible and image_key='np_'||id order by id")).rows.map(o=>o.id),ids.slice().sort());
assert.equal((await q("select count(*)::int n from public.products where id like 'other-%' and not catalog_visible and image_key=''")).rows[0].n,2);

const claims=async (live,admin)=>q("select set_config('fixture.live',$1,false),set_config('fixture.admin',$2,false)",[String(live),String(admin)]);
const visible=async()=>(await q("select id from public.products order by id")).rows.map(o=>o.id);
await db.exec("set role anon");
assert.deepEqual(await visible(),[]);
await db.exec("reset role; set role authenticated");
await claims(false,false);
assert.deepEqual(await visible(),[]);
await claims(true,false);
assert.deepEqual(await visible(),[...ids,"other-active"].sort());
assert.equal((await q("update public.products set is_active=true where id='draft_pubg_uc'")).affectedRows,0);
await assert.rejects(q("insert into public.products(id,catalog_visible) values('customer-attempt',true)"),{code:"42501"});

await claims(false,true);
assert.deepEqual(await visible(),[]);
await claims(true,true);
assert.equal((await visible()).length,31);
await q("insert into public.products(id,title,catalog_visible,image_key) values ('manager-created','Manager',true,'np_manager') on conflict(id) do update set title=excluded.title, catalog_visible=excluded.catalog_visible, image_key=excluded.image_key");
await q("insert into public.products(id,title,catalog_visible,image_key) values ('manager-created','Updated',true,'np_updated') on conflict(id) do update set title=excluded.title, catalog_visible=excluded.catalog_visible, image_key=excluded.image_key");
assert.deepEqual((await q("select title,is_active,catalog_visible,image_key from public.products where id='manager-created'")).rows,
  [{title:"Updated",is_active:false,catalog_visible:true,image_key:"np_updated"}]);
await assert.rejects(q("update public.products set image_key='../asset' where id='manager-created'"),{code:"23514"});
await db.close();
console.log("PASS catalog 014: exact 29 SKU metadata updates; sale flags/prices untouched; old active/new preview rules; live session and manager policies unchanged; typed admin upsert works, customer writes and unsafe keys denied.");
