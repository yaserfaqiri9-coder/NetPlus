import assert from "node:assert/strict";
import fs from "node:fs/promises";
import {PGlite} from "@electric-sql/pglite";

const db=new PGlite();
const q=(sql,args=[])=>db.query(sql,args);
const a="00000000-0000-4000-8000-000000000001";
const u="00000000-0000-4000-8000-000000000002";
const sx="00000000-0000-4000-8000-000000000003";
const sa="00000000-0000-4000-8000-000000000004";
await db.exec(`
create role anon; create role authenticated; create role service_role bypassrls;
create schema auth;
create function auth.role() returns text language sql stable as $$ select current_user::text $$;
create table auth.users(id uuid primary key,email text,phone text unique,phone_confirmed_at timestamptz,raw_user_meta_data jsonb,raw_app_meta_data jsonb);
create table auth.sessions(id uuid primary key,user_id uuid references auth.users(id),created_at timestamptz not null,not_after timestamptz);
create function auth.jwt() returns jsonb language sql stable as $$ select coalesce(nullif(current_setting('request.jwt.claims',true),''),'{}')::jsonb $$;
create function auth.uid() returns uuid language sql stable as $$ select (auth.jwt()->>'sub')::uuid $$;
create schema storage;
create table storage.objects(id uuid primary key,bucket_id text not null);
alter table storage.objects enable row level security;
create policy fixture_receipts on storage.objects for select to authenticated using (true);
grant usage on schema public,auth,storage to authenticated, service_role;
grant select on storage.objects to authenticated;
`);
for (const n of ["001_initial_schema.sql","002_rls_policies.sql","003_financial_rpc_functions.sql","005_account_assistance_and_phone_auth.sql","006_live_sessions_and_recovery_fence.sql","007_quote_bound_order_checkout.sql","008_admin_financial_reporting.sql"]) {
 const sql=await fs.readFile(new URL("../migrations/"+n,import.meta.url),"utf8");
 await db.exec(sql.replace(/CREATE EXTENSION IF NOT EXISTS pgcrypto;/ig,""));
}
await q(`insert into auth.users(id,email,raw_user_meta_data) values ($1,'admin@example.invalid','{}'),($2,'customer@example.invalid','{}')`,[a,u]);
await db.exec("alter table profiles disable trigger trg_guard_profile_update");
await q("update public.profiles set role='admin' where id=$1",[a]);
await db.exec("alter table profiles enable trigger trg_guard_profile_update");
await q("insert into auth.sessions(id,user_id,created_at) values ($1,$2,clock_timestamp()),($3,$4,clock_timestamp())",[sx,u,sa,a]);
const usd1="00000000-0000-4000-8000-000000000010";
const usd2="00000000-0000-4000-8000-000000000011";
const cancelled="00000000-0000-4000-8000-000000000012";
await db.exec(`
insert into public.categories(id,slug,title,type) values ('fixture','fixture','Fixture','games');
insert into public.games(id,category_id,name,subtitle,service_type) values ('fixture','fixture','Fixture','','game_topup');
insert into public.products(id,game_id,title,price_afn,price_usd_minor,price_toman) values ('fixture','fixture','Fixture',100,125,1000);
`);
const orders = [
  [usd1,"USD","125","completed"],[usd2,"USD","375","completed"],[cancelled,"USD","225","cancelled"],
  ["00000000-0000-4000-8000-000000000013","AFN","9223372036854775807","completed"],
  ["00000000-0000-4000-8000-000000000014","AFN","9223372036854775807","completed"],
];
for (const [order,currency,amount,status] of orders) {
 await q(`insert into public.orders(id,order_number,user_id,product_id,product_title,package_label,service_type,recipient_id,currency,price_minor,status,idempotency_key)
    values ($1,$2,$3,'fixture','Fixture','Fixture','game_topup','fictional',$4,$5,$6,$2)`,[order,order,u,currency,amount,status]);
}
await q(`insert into public.ledger_transactions(user_id,wallet_id,type,direction,currency,amount_minor,balance_before_minor,balance_after_minor,reference_id,created_by,idempotency_key,created_at)
  select $1,w.id,'manual_deposit','credit','USD',10,0,10,'synthetic',$2::text,'credit-'||n,timestamptz '2026-01-01 UTC'
  from public.wallets w cross join generate_series(1,51) n where w.user_id=$1`,[u,a]);
await q(`insert into public.ledger_transactions(user_id,wallet_id,type,direction,currency,amount_minor,balance_before_minor,balance_after_minor,reference_id,created_by,idempotency_key,created_at)
  select $1,w.id,'order_refund','credit','USD',225,0,225,'synthetic',$2::text,'refund',timestamptz '2026-01-01 UTC' from public.wallets w where w.user_id=$1`,[u,a]);

const claims=(sub,session_id,aal="aal1") => q("select set_config('request.jwt.claims',$1,false)",[JSON.stringify({sub,session_id,aal})]);
const summary=async code=>(await q("select * from public.admin_financial_summary() where currency=$1",[code])).rows[0];
const cost=(id,value,previous)=>q("select * from public.admin_set_fulfillment_cost($1,$2,$3)",[id,value,previous]);
assert.equal((await q("select has_function_privilege('anon','public.admin_financial_summary()','EXECUTE') as allowed")).rows[0].allowed,false);
assert.equal((await q("select has_table_privilege('authenticated','public.order_fulfillment_costs','SELECT') as allowed")).rows[0].allowed,false);
await db.exec("set role authenticated");
await claims(u,sx);
await assert.rejects(summary("USD"),/Not permitted/);
await assert.rejects(cost(usd1,"10",null),/Not permitted/);
await claims(a,sa);
await assert.rejects(summary("USD"),/Not permitted/);
await claims(a,sa,"aal2");
const counts=(await q("select * from public.admin_dashboard_counts()")).rows[0];
assert.deepEqual(counts,{open_orders:0,completed_orders:4,total_orders:5,pending_deposits:0,customers:1});
const usdBefore=await summary("USD");
assert.equal(usdBefore.completed_sales_minor,"500");
assert.equal(usdBefore.wallet_credits_minor,"510");
assert.equal(usdBefore.refunds_minor,"225");
assert.equal(usdBefore.gross_profit_minor,null);
assert.equal((await summary("AFN")).completed_sales_minor,"18446744073709551614");
assert.equal((await summary("TOMAN")).gross_profit_minor,null);
await assert.rejects(cost(cancelled,"25",null),/Only completed/);
await assert.rejects(cost(usd1,"-25",null),/Invalid cost/);
await cost(usd1,"0",null);
assert.equal((await summary("USD")).gross_profit_minor,null);
await cost(usd2,"600",null);
assert.equal((await summary("USD")).gross_profit_minor,"-100");
assert.equal((await q("select cost_minor from public.admin_fulfillment_cost($1)",[usd1])).rows[0].cost_minor,"0");
await cost(usd1,"50","0");
await cost(usd1,"50","0"); // replay does not add another audit row
await assert.rejects(cost(usd1,"25","0"),/reload the order/);
assert.equal((await summary("USD")).gross_profit_minor,"-150");
const audit=(await q("select * from public.admin_report_audit()")).rows;
assert.equal(audit.length,3);
assert.equal(audit.every(row=>row.action==="FULFILLMENT_COST_RECORDED"),true);
const page1=(await q("select * from public.admin_report_ledger()")).rows;
assert.equal(page1.length,51);
const page2=(await q("select * from public.admin_report_ledger($1,$2)",[page1[49].created_at,page1[49].id])).rows;
assert.equal(page2.length,2);
assert.equal(new Set([...page1.slice(0,50),...page2].map(x=>x.id)).size,52);
await db.exec("reset role");
await q("delete from auth.sessions where id=$1",[sa]);
await db.exec("set role authenticated");
await assert.rejects(summary("USD"),/Not permitted/);
await db.close();
console.log("PASS PostgreSQL reporting: AAL2/current-session gate, separate currencies and wallet flows, exact large totals, no profit without complete costs, zero/negative gross margin, cost audit/replay, and time/ID paging. Local synthetic data only.");
